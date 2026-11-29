package com.athathin.gamedeck

import android.app.Application
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import com.athathin.gamedeck.data.CombinedStats
import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.GameDeckApi
import com.athathin.gamedeck.data.GameDetails
import com.athathin.gamedeck.data.History
import com.athathin.gamedeck.data.NotPairedException
import com.athathin.gamedeck.data.NowPlaying
import com.athathin.gamedeck.data.PairingLink
import com.athathin.gamedeck.data.PcException
import com.athathin.gamedeck.data.PcStore
import com.athathin.gamedeck.data.PhoneApp
import com.athathin.gamedeck.data.PhoneLibrary
import com.athathin.gamedeck.data.SavedPc
import com.athathin.gamedeck.data.SessionLine
import com.athathin.gamedeck.data.Stats
import com.athathin.gamedeck.data.UnreachableException
import com.athathin.gamedeck.data.formatPlaytime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class Tab { Library, Recent, Stats }

/** Which games the library shows: all of them, the PC's, or the phone's own. */
enum class Where(val label: String) { All("All"), Pc("PC"), Phone("Phone") }

/** Everything the screens show, and what they can ask for. Survives turning the phone. */
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = PcStore(app)
    val phone = PhoneLibrary(app)

    var pc by mutableStateOf(store.load())
        private set
    var api by mutableStateOf(pc?.let(::apiFor))
        private set
    var images by mutableStateOf(api?.let { imagesFor(it) })
        private set

    // pairing (the pairing screen is shown on top of the library while [showPairing])
    var showPairing by mutableStateOf(false)
        private set
    var pairing by mutableStateOf(false)
        private set
    var pairError by mutableStateOf<String?>(null)
        private set

    // the library
    var pcGames by mutableStateOf<List<Game>>(emptyList())
        private set
    var phoneGames by mutableStateOf<List<Game>>(emptyList())
        private set
    var usageAccess by mutableStateOf(phone.hasUsageAccess())
        private set
    var loading by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    var tab by mutableStateOf(Tab.Library)
    var where by mutableStateOf(Where.All)
    var search by mutableStateOf("")
    var stats by mutableStateOf<CombinedStats?>(null)
        private set
    var nowPlaying by mutableStateOf(NowPlaying())
        private set
    private var pcStats: Stats? = null

    // a game's page
    var openGame by mutableStateOf<Game?>(null)
        private set
    var details by mutableStateOf<GameDetails?>(null)
        private set
    var launchMessage by mutableStateOf<String?>(null)
        private set
    var launching by mutableStateOf(false)
        private set

    private var polling: Job? = null

    init {
        refreshPc()   // (the phone's games are read by onResume, which runs right after the start too)
    }

    val games: List<Game> get() = (pcGames + phoneGames).sortedBy { it.name.lowercase() }

    private fun apiFor(saved: SavedPc) = GameDeckApi(saved) { hosts ->
        store.save(saved.copy(hosts = hosts))   // the address that answered is tried first next time
    }

    private fun imagesFor(api: GameDeckApi) = ImageLoader.Builder(getApplication())
        .okHttpClient(api.http)
        .crossfade(true)
        .build()

    // ---------- pairing ----------

    fun startPairing() {
        pairError = null
        showPairing = true
    }

    fun cancelPairing() {
        showPairing = false
        pairError = null
    }

    /** A pairing link from the QR scanner, the clipboard, or a link the phone opened. */
    fun pairWith(text: String?) {
        showPairing = true
        val link = PairingLink.parse(text)
        if (link == null) {
            pairError = "That isn't a GameDeck pairing code. On the PC, open Settings › Remote › Pair the app."
            return
        }
        if (pairing) return

        pairing = true
        pairError = null
        viewModelScope.launch {
            try {
                val saved = GameDeckApi.pair(link, deviceName())
                store.save(saved)
                connect(saved)
                showPairing = false
            } catch (e: PcException) {
                pairError = e.message
            } catch (e: Exception) {
                pairError = "Couldn't reach ${link.pc}. Is the phone on the same Wi-Fi as the PC, with GameDeck running?"
            } finally {
                pairing = false
            }
        }
    }

    /**
     * The scanner of Google Play services couldn't open: on a phone it is downloaded the first time it is needed (it can take a
     * moment), and phones without Play services don't have it at all.
     */
    fun scannerUnavailable() {
        pairError = "The QR scanner isn't ready (Google Play services downloads it the first time). Try again in a minute, " +
                    "or on the PC click \"Copy the pairing link\", send it to this phone and use \"Paste a pairing link\"."
    }

    private fun connect(saved: SavedPc) {
        pc = saved
        api = apiFor(saved).also { images = imagesFor(it) }
        pcGames = emptyList()
        refresh()
    }

    /** Forgets the PC (and tells it, when it can be reached). The phone's own games stay. */
    fun disconnect() {
        val old = api
        viewModelScope.launch { runCatching { old?.unpair() } }
        forgetPc()
    }

    private fun forgetPc() {
        store.clear()
        polling?.cancel()
        pc = null
        api = null
        images = null
        pcGames = emptyList()
        pcStats = null
        problem = null
        nowPlaying = NowPlaying()
        if (openGame?.onPhone == false) close()
        buildStats()
    }

    /** What the PC lists this phone as: the name the user gave the phone, else its model. */
    private fun deviceName(): String {
        val app = getApplication<Application>()
        val named = runCatching { Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
        return named?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "Android phone"
    }

    // ---------- the library ----------

    /** Back to the app (from a game, or from Android's usage access screen): the play time and the access may have changed. */
    fun onResume() = refreshPhone()

    fun refresh() {
        refreshPhone()
        refreshPc()
    }

    private fun refreshPhone() {
        viewModelScope.launch {
            phoneGames = withContext(Dispatchers.IO) { runCatching { phone.games() }.getOrDefault(emptyList()) }
            usageAccess = phone.hasUsageAccess()
            buildStats()
        }
    }

    private fun refreshPc() {
        val api = api ?: return
        loading = true
        viewModelScope.launch {
            try {
                pcGames = api.library()
                problem = null
                nowPlaying = api.nowPlaying()
                pcStats = runCatching { api.stats() }.getOrNull()
                buildStats()
                startPolling()
            } catch (e: Exception) {
                handle(e)
            } finally {
                loading = false
            }
        }
    }

    fun showTab(next: Tab) {
        tab = next
        if (next == Tab.Stats) refresh()
    }

    private fun buildStats() {
        viewModelScope.launch {
            val phoneDays = withContext(Dispatchers.IO) { runCatching { phone.secondsPerDay(phoneGames.mapNotNull { it.packageName }.toSet()) }.getOrDefault(emptyMap()) }
            stats = CombinedStats.build(pcStats, phoneGames, phoneDays)
        }
    }

    /** "Now playing" on the PC every 15 seconds while the app is open. */
    private fun startPolling() {
        if (polling?.isActive == true) return
        polling = viewModelScope.launch {
            while (isActive) {
                delay(15_000)
                val api = api ?: break
                runCatching { nowPlaying = api.nowPlaying() }
            }
        }
    }

    private fun handle(e: Exception) {
        when (e) {
            is NotPairedException -> {
                forgetPc()
                problem = "GameDeck on the PC no longer knows this phone. Connect it again to see the PC's games."
            }
            is PcException -> problem = e.message
            is UnreachableException -> problem = "Can't reach ${pc?.name ?: "the PC"}. Is it on, with GameDeck running and Remote turned on?"
            else -> problem = "Can't reach ${pc?.name ?: "the PC"} right now."
        }
    }

    fun shownGames(): List<Game> {
        val query = search.trim()
        val here = when (where) {
            Where.All -> games
            Where.Pc -> pcGames.sortedBy { it.name.lowercase() }
            Where.Phone -> phoneGames.sortedBy { it.name.lowercase() }
        }
        val found = if (query.isEmpty()) here else here.filter { it.name.contains(query, ignoreCase = true) }
        return when (tab) {
            Tab.Recent -> found.mapNotNull { g -> g.lastPlayedUtc?.let { runCatching { Instant.parse(it) }.getOrNull() }?.let { g to it } }
                .sortedByDescending { it.second }.map { it.first }
            else -> found
        }
    }

    // ---------- choosing the phone's games ----------

    /** Every app on the phone, games first ticked: for "Choose the phone's games". */
    suspend fun phoneApps(): List<PhoneApp> = withContext(Dispatchers.IO) { phone.launchableApps() }

    fun setPhoneGame(packageName: String, isGame: Boolean) {
        phone.setGame(packageName, isGame)
        refreshPhone()
    }

    // ---------- a game's page ----------

    fun open(game: Game) {
        openGame = game
        details = null
        launchMessage = null

        if (game.onPhone) {
            viewModelScope.launch { details = withContext(Dispatchers.IO) { phoneDetails(game) } }
            return
        }

        val api = api ?: return
        viewModelScope.launch {
            try {
                details = api.game(game.id)
            } catch (e: Exception) {
                if (e is NotPairedException) handle(e)
            }
        }
    }

    /** A phone game's page: its sessions from the log (the store details come later, from the PC). */
    private fun phoneDetails(game: Game): GameDetails {
        val mine = phone.sessions().filter { it.packageName == game.packageName }
        val format = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm").withZone(ZoneId.systemDefault())
        return GameDetails(
            game = game,
            history = if (mine.isEmpty()) null else History(
                sessions = mine.size,
                averageSeconds = mine.sumOf { it.seconds } / mine.size,
                longestSeconds = mine.maxOf { it.seconds },
                daysPlayed = mine.map { Instant.ofEpochMilli(it.startMillis).atZone(ZoneId.systemDefault()).toLocalDate() }.distinct().size,
            ),
            recentSessions = mine.takeLast(5).reversed().map { SessionLine(format.format(Instant.ofEpochMilli(it.startMillis)), formatPlaytime(it.seconds)) },
        )
    }

    fun close() {
        openGame = null
        details = null
    }

    fun play(game: Game) {
        if (game.onPhone) {
            launchMessage = if (phone.launch(game.packageName!!)) null else "${game.name} couldn't be opened. Is it still installed?"
            if (launchMessage == null) close()
            return
        }

        val api = api ?: return
        if (launching) return
        launching = true
        launchMessage = "Starting on ${pc?.name ?: "the PC"}…"
        viewModelScope.launch {
            launchMessage = try {
                when (api.launch(game.id)) {
                    "started" -> "Started on the PC. Have fun!"
                    "running" -> "It's already running on the PC."
                    "busy" -> "Another game is running on the PC."
                    "cancelled" -> "It didn't start (cancelled on the PC)."
                    else -> "It didn't start."
                }
            } catch (e: PcException) {
                e.message
            } catch (e: Exception) {
                if (e is NotPairedException) handle(e)
                "Couldn't reach the PC."
            } finally {
                launching = false
            }
            delay(4_000)
            runCatching { nowPlaying = api.nowPlaying() }
        }
    }
}
