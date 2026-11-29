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
import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.GameDeckApi
import com.athathin.gamedeck.data.GameDetails
import com.athathin.gamedeck.data.NotPairedException
import com.athathin.gamedeck.data.NowPlaying
import com.athathin.gamedeck.data.PairingLink
import com.athathin.gamedeck.data.PcException
import com.athathin.gamedeck.data.PcStore
import com.athathin.gamedeck.data.SavedPc
import com.athathin.gamedeck.data.Stats
import com.athathin.gamedeck.data.UnreachableException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class Tab { Library, Recent, Stats }

/** Everything the screens show, and what they can ask for. Survives turning the phone. */
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = PcStore(app)

    var pc by mutableStateOf(store.load())
        private set
    var api by mutableStateOf(pc?.let(::apiFor))
        private set
    var images by mutableStateOf(api?.let { imagesFor(it) })
        private set

    // pairing
    var pairing by mutableStateOf(false)
        private set
    var pairError by mutableStateOf<String?>(null)
        private set

    // the library
    var games by mutableStateOf<List<Game>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    var tab by mutableStateOf(Tab.Library)
    var search by mutableStateOf("")
    var stats by mutableStateOf<Stats?>(null)
        private set
    var nowPlaying by mutableStateOf(NowPlaying())
        private set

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
        if (pc != null) refresh()
    }

    private fun apiFor(saved: SavedPc) = GameDeckApi(saved) { hosts ->
        store.save(saved.copy(hosts = hosts))   // the address that answered is tried first next time
    }

    private fun imagesFor(api: GameDeckApi) = ImageLoader.Builder(getApplication())
        .okHttpClient(api.http)
        .crossfade(true)
        .build()

    // ---------- pairing ----------

    /** A pairing link from the QR scanner, the clipboard, or a link the phone opened. */
    fun pairWith(text: String?) {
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
        games = emptyList()
        stats = null
        refresh()
    }

    /** Forgets the PC (and tells it, when it can be reached). */
    fun disconnect() {
        val old = api
        viewModelScope.launch { runCatching { old?.unpair() } }
        forget()
    }

    private fun forget() {
        store.clear()
        polling?.cancel()
        pc = null
        api = null
        images = null
        games = emptyList()
        stats = null
        openGame = null
        details = null
        nowPlaying = NowPlaying()
    }

    /** What the PC lists this phone as: the name the user gave the phone, else its model. */
    private fun deviceName(): String {
        val app = getApplication<Application>()
        val named = runCatching { Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
        return named?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "Android phone"
    }

    // ---------- the library ----------

    fun refresh() {
        val api = api ?: return
        loading = true
        viewModelScope.launch {
            try {
                games = api.library()
                problem = null
                if (tab == Tab.Stats) stats = api.stats()
                nowPlaying = api.nowPlaying()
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
        if (next == Tab.Stats) loadStats()
    }

    private fun loadStats() {
        val api = api ?: return
        viewModelScope.launch {
            try {
                stats = api.stats()
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    /** "Now playing" every 15 seconds while the app is open. */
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
                forget()
                pairError = "GameDeck on the PC no longer knows this phone. Pair it again."
            }
            is PcException -> problem = e.message
            is UnreachableException -> problem = "Can't reach ${pc?.name ?: "the PC"}. Is it on, with GameDeck running and Remote turned on?"
            else -> problem = "Can't reach ${pc?.name ?: "the PC"} right now."
        }
    }

    fun shownGames(): List<Game> {
        val query = search.trim()
        val found = if (query.isEmpty()) games else games.filter { it.name.contains(query, ignoreCase = true) }
        return when (tab) {
            Tab.Recent -> found.filter { it.lastPlayedUtc != null }.sortedByDescending { it.lastPlayedUtc }
            else -> found
        }
    }

    // ---------- a game's page ----------

    fun open(game: Game) {
        openGame = game
        details = null
        launchMessage = null
        val api = api ?: return
        viewModelScope.launch {
            try {
                details = api.game(game.id)
            } catch (e: Exception) {
                if (e is NotPairedException) handle(e)
            }
        }
    }

    fun close() {
        openGame = null
        details = null
    }

    fun play(game: Game) {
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
