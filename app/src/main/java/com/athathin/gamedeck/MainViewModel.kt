package com.athathin.gamedeck

import android.app.Application
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.athathin.gamedeck.bigpicture.BigPictureState
import com.athathin.gamedeck.data.AppSettings
import com.athathin.gamedeck.data.Background
import com.athathin.gamedeck.data.CombinedStats
import com.athathin.gamedeck.data.CoverStore
import com.athathin.gamedeck.data.LeftOffStore
import com.athathin.gamedeck.data.Notices
import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.GameDeckApi
import com.athathin.gamedeck.data.GameDetails
import com.athathin.gamedeck.data.GameEdit
import com.athathin.gamedeck.data.History
import com.athathin.gamedeck.data.NotPairedException
import com.athathin.gamedeck.data.NowPlaying
import com.athathin.gamedeck.data.PairingLink
import com.athathin.gamedeck.data.PcException
import com.athathin.gamedeck.data.PcLibraryCache
import com.athathin.gamedeck.data.PcStore
import com.athathin.gamedeck.data.WakeOnLan
import com.athathin.gamedeck.data.PhoneApp
import com.athathin.gamedeck.data.PhoneFavorites
import com.athathin.gamedeck.data.PhoneLibrary
import com.athathin.gamedeck.data.PhoneScreenshots
import com.athathin.gamedeck.data.Shot
import com.athathin.gamedeck.data.Release
import com.athathin.gamedeck.data.SyncSession
import com.athathin.gamedeck.data.Updater
import com.athathin.gamedeck.data.SavedPc
import com.athathin.gamedeck.data.Screenshot
import com.athathin.gamedeck.data.ScreenshotStore
import com.athathin.gamedeck.data.pcLabels
import com.athathin.gamedeck.data.SessionLine
import com.athathin.gamedeck.data.Shortcuts
import com.athathin.gamedeck.data.Stats
import com.athathin.gamedeck.data.StreamApp
import com.athathin.gamedeck.data.UnreachableException
import com.athathin.gamedeck.data.WidgetData
import com.athathin.gamedeck.data.formatPlaytime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class Tab { Library, Recent, Stats, Media, Settings }

/** How far the self-update got. [text] is the line Settings shows. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val progress: Float) : UpdateState
    data class NeedsPermission(val release: Release) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String) : UpdateState

    val text: String? get() = when (this) {
        Idle -> null
        Checking -> "Checking…"
        UpToDate -> "You have the newest GameDeck."
        is Available -> "GameDeck ${release.version} is available."
        is Downloading -> "Downloading… ${(progress * 100).toInt()}%"
        is NeedsPermission -> "Allow GameDeck to install apps (the screen that just opened), then come back: the update carries on."
        is Installing -> "Android is installing GameDeck ${release.version}. Open GameDeck again once it's done."
        is Failed -> message
    }
}

/** Which games the library shows: all of them (every PC's and the phone's), the connected PC's, or the phone's own. */
/** How the library is ordered (the Recent tab is always by last played). */
enum class Sort(val label: String) { Name("Name"), LastPlayed("Last played"), MostPlayed("Most played"), Added("Recently added"), Rating("Rating") }

enum class Where(val label: String) { All("All"), Pc("PC"), Phone("Phone") }

/** A question before doing something ("Turn off ATHATHIN?"): its [action] button runs [run]. */
data class Confirm(val title: String, val text: String, val action: String, val run: () -> Unit)

/** Everything the screens show, and what they can ask for. Survives turning the phone. */
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = PcStore(app)
    val phone = PhoneLibrary(app)
    val covers = CoverStore(app)
    private val leftOff = LeftOffStore(app)
    private val phoneFavorites = PhoneFavorites(app)

    /** The phone game whose "where did you leave off?" question is showing (after a session of 10 minutes or more). */
    var askLeftOffFor by mutableStateOf<Game?>(null)
        private set

    /** Set when a notice is about to be needed and Android hasn't been asked yet: the screen asks for the permission. */
    var wantsNoticePermission by mutableStateOf(false)

    /** The PC whose "Remove device?" question is showing. */
    var removingPc by mutableStateOf<SavedPc?>(null)

    /** The section open in the Settings tab (null: the list of sections). */
    var settingsSection by mutableStateOf<String?>(null)

    /** The result line under "Scan for games". */
    var scanMessage by mutableStateOf<String?>(null)
        private set

    /** One connection per paired PC (each keeps the address that answered last). */
    private val apis = mutableMapOf<String, GameDeckApi>()
    private val libraryCache = PcLibraryCache(app)

    /**
     * The PC connected now (null: none): its Now Playing and stats show, and it is the one the "PC" chip shows. Every paired
     * PC's games are in the library either way.
     */
    var pc by mutableStateOf(store.active())
        private set
    var api by mutableStateOf(pc?.let(::apiOf))
        private set

    /** Every PC this phone is paired with, connected or not. */
    var savedPcs by mutableStateOf(store.all())
        private set

    /** The name a PC is shown with on this phone: the user's own, or the PC's ("ATHATHIN 2" when two share a name). */
    fun label(saved: SavedPc): String = pcLabels(savedPcs)[saved.fingerprint] ?: saved.shownName

    /** The connected PC's name on this phone (null: no PC connected). */
    val pcName: String? get() = pc?.let(::label)

    /** Gives a PC its own name on this phone (blank: back to the PC's own name). */
    fun renamePc(saved: SavedPc, nickname: String) {
        store.rename(saved.fingerprint, nickname)
        savedPcs = store.all()
        if (pc?.fingerprint == saved.fingerprint) pc = store.active()
        publishShortcuts()
    }

    /** The library's "where" chip of a PC: its games, connecting to it first when another one (or none) is connected. */
    fun showPc(saved: SavedPc) {
        if (pc?.fingerprint != saved.fingerprint) connectTo(saved)
        where = Where.Pc
    }

    // pairing (the pairing screen is shown on top of the library while [showPairing])
    var showPairing by mutableStateOf(false)
        private set
    var pairing by mutableStateOf(false)
        private set
    var pairError by mutableStateOf<String?>(null)
        private set

    // the library
    /** Each paired PC's games, by its fingerprint: as loaded from it, or as last loaded while it is off or away. */
    var pcLibraries by mutableStateOf(savedPcs.associate { it.fingerprint to libraryCache.load(it.fingerprint) })
        private set

    /** The PCs that didn't answer the last time they were asked (their games are the ones last loaded). */
    var awayPcs by mutableStateOf<Set<String>>(emptySet())
        private set

    /** The connected PC's games. */
    val pcGames: List<Game> get() = pc?.let { pcLibraries[it.fingerprint] }.orEmpty()

    /** Every paired PC's games, the PCs in the order they were paired. */
    val allPcGames: List<Game> get() = savedPcs.flatMap { pcLibraries[it.fingerprint].orEmpty() }

    /** The paired PC a game is on (null: one of the phone's games, or a PC no longer paired). */
    fun pcOf(game: Game): SavedPc? = game.pc?.let { fp -> savedPcs.firstOrNull { it.fingerprint == fp } }

    /** The connection to the PC a game is on. */
    fun apiFor(game: Game): GameDeckApi? = pcOf(game)?.let(::apiOf)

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
    /** The library shows only favorites (the phone's and the PCs'). */
    var onlyFavorites by mutableStateOf(false)
    /** The library shows only the games with this status (a PC game's: "Playing", "Up next"...); null: any. */
    var onlyStatus by mutableStateOf<String?>(null)
    /** At least this many stars (0: any). */
    var minRating by mutableStateOf(0)
    /** Only the games of this launcher ("Steam", "This phone"...) / of this genre; null: any. */
    var onlySource by mutableStateOf<String?>(null)
    var onlyGenre by mutableStateOf<String?>(null)
    var sort by mutableStateOf(Sort.Name)
    var stats by mutableStateOf<CombinedStats?>(null)
        private set
    var nowPlaying by mutableStateOf(NowPlaying())
        private set
    private var pcStats: Stats? = null

    // ---------- screenshots: the Media tab (the connected PC's and the phone games') and a game's page ----------

    val screenshotFiles = ScreenshotStore(app)
    /** The connected PC's (null: not loaded yet). */
    var screenshots by mutableStateOf<List<Shot>?>(null)
        private set
    /** The phone games' (null: not loaded yet). */
    var phoneShots by mutableStateOf<List<Shot>?>(null)
        private set
    var screenshotProblem by mutableStateOf<String?>(null)
        private set
    /** The Media tab shows the phone's (without a connected PC it always does). */
    var screenshotsOfPhone by mutableStateOf(false)
    /** The game the Media tab is narrowed to (null: all). */
    var screenshotGame by mutableStateOf<String?>(null)
    /** Whether GameDeck may see the phone's pictures. */
    var photoAccess by mutableStateOf(PhoneScreenshots.hasAccess(app))
        private set
    /** A game's own screenshots, for its page ([gameShotsOf]: which game's they are). */
    var gameShots by mutableStateOf<List<Shot>?>(null)
        private set
    var gameShotsOf by mutableStateOf<String?>(null)
        private set
    private var screenshotJob: Job? = null

    fun loadPhoneScreenshots() {
        viewModelScope.launch { phoneShots = findPhoneShots() }
    }

    fun loadPcScreenshots() {
        screenshotJob?.cancel()
        screenshotProblem = null
        val api = api ?: run { screenshots = null; return }
        val name = pcName ?: "the PC"
        screenshotJob = viewModelScope.launch {
            try {
                screenshots = api.screenshots().map(::shotOf)
            } catch (e: CancellationException) {
                throw e
            } catch (e: NotPairedException) {
                handle(e)
            } catch (e: PcException) {
                screenshotProblem = if (e.message == "Not found.") "Update GameDeck on $name to see its screenshots here." else e.message
            } catch (e: Exception) {
                screenshotProblem = "Can't reach $name."
            }
        }
    }

    private fun shotOf(s: Screenshot) = Shot(s.id, s.game,
        runCatching { Instant.parse(s.takenUtc).toEpochMilli() }.getOrDefault(0), pcId = s.id)

    private suspend fun findPhoneShots(): List<Shot> {
        val names = phoneGames.mapNotNull { g -> g.packageName?.let { it to g.name } }.toMap()
        return withContext(Dispatchers.IO) {
            runCatching { PhoneScreenshots.find(getApplication(), phone.sessions(), names) }.getOrDefault(emptyList())
        }
    }

    /** The answer to the request for the pictures. */
    fun photoAccessAnswered() {
        photoAccess = PhoneScreenshots.hasAccess(getApplication())
        openGame?.let(::loadGameShots)
    }

    /** The screenshots on a game's page: the phone's own, or the ones its PC has under the game's name. */
    private fun loadGameShots(game: Game) {
        if (gameShotsOf != game.key) gameShots = null
        gameShotsOf = game.key
        viewModelScope.launch {
            val found = if (game.onPhone) findPhoneShots().filter { it.packageName == game.packageName }
                        else runCatching { apiFor(game)?.screenshots() }.getOrNull().orEmpty()   // (off or older: none)
                            .filter { it.game.equals(game.name, ignoreCase = true) }.map(::shotOf)
            if (gameShotsOf == game.key) gameShots = found
        }
    }

    // a game's page
    var openGame by mutableStateOf<Game?>(null)
        private set
    var details by mutableStateOf<GameDetails?>(null)
        private set
    var launchMessage by mutableStateOf<String?>(null)
        private set
    var launching by mutableStateOf(false)
        private set
    /** Why the last change to the open game wasn't saved. */
    var editMessage by mutableStateOf<String?>(null)
        private set
    private val editing = Mutex()   // (changes reach the PC in the order they were made)

    /** The streaming apps installed on this phone: a PC game's page offers "Stream with …" for each. */
    var streamApps by mutableStateOf(StreamApp.installed(app))
        private set

    private var polling: Job? = null

    /** The PCs whose library is being loaded right now (one load per PC at a time). */
    private val loadingPcs = mutableSetOf<String>()

    /** The PCs whose wake-up addresses were asked for in this run (once is enough: they rarely change). */
    private val wakeAsked = mutableSetOf<String>()

    // ---------- turning a PC on, closing its game, sleep and shutdown ----------

    /** The PC being turned on (its fingerprint), and how it is going (also kept after it failed, to say why). */
    var waking by mutableStateOf<String?>(null)
        private set
    var wakeMessage by mutableStateOf<String?>(null)
        private set

    /** True while the running game on the PC was asked to close; [closeStuck]: it is still running after waiting. */
    var closingGame by mutableStateOf(false)
        private set
    var closeStuck by mutableStateOf(false)
        private set

    /** A short line about what just happened ("ATHATHIN goes to sleep in 60 seconds…"); goes away by itself. */
    var notice by mutableStateOf<String?>(null)
        private set
    private var noticeJob: Job? = null

    /** The question waiting for Yes / No ("Turn off ATHATHIN?"), for the screens to show. */
    var confirm by mutableStateOf<Confirm?>(null)

    // ---------- Big Picture (the controller mode) ----------

    /** True while Big Picture fills the screen instead of the touch screens. */
    var bigPictureOpen by mutableStateOf(false)
        private set

    val bigPicture = BigPictureState(app, this, viewModelScope)

    fun openBigPicture() {
        if (bigPictureOpen) return
        close()
        bigPictureOpen = true
        bigPicture.opened()
    }

    fun closeBigPicture() {
        bigPictureOpen = false
    }

    init {
        // (the phone's games are read by onResume, which runs right after the start too)
        refreshPc()
        refreshOtherPcs()
        publishShortcuts()
    }

    // ---------- updating GameDeck itself (the GameDeck edition only) ----------

    private val updater = Updater(app)

    /** Where the update is: the line Settings shows under "Check for updates". */
    var update by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    /** The newer version the "A new GameDeck is ready" question is showing (null: no question). */
    var updateOffer by mutableStateOf<Release?>(null)
        private set

    /** The checked download waiting for the "Install unknown apps" permission (installed when the user comes back). */
    private var waitingInstall: java.io.File? = null

    init {
        // once a day when the app opens: a newer GameDeck on GitHub is offered (after the properties above exist)
        val today = java.time.LocalDate.now().toString()
        if (BuildConfig.SELF_UPDATE && AppSettings.autoUpdate && AppSettings.lastUpdateCheck != today) {
            AppSettings.lastUpdateCheck = today
            checkForUpdates(manual = false)
        }
    }

    /** Looks on GitHub. [manual]: from "Check for updates" (the result is shown); otherwise only a newer version is offered. */
    fun checkForUpdates(manual: Boolean) {
        if (!BuildConfig.SELF_UPDATE || update is UpdateState.Checking || update is UpdateState.Downloading) return
        update = UpdateState.Checking
        viewModelScope.launch {
            update = try {
                val newer = updater.newer()
                if (newer == null) UpdateState.UpToDate
                else {
                    if (!manual) updateOffer = newer
                    UpdateState.Available(newer)
                }
            } catch (e: Exception) {
                if (manual) UpdateState.Failed("Couldn't check: ${e.message ?: "GitHub can't be reached"}") else UpdateState.Idle
            }
        }
    }

    fun laterUpdate() { updateOffer = null }

    /** Downloads the newer version, checks it, and hands it to Android's installer (which asks to confirm). */
    fun installUpdate(release: Release) {
        updateOffer = null
        if (update is UpdateState.Downloading) return
        Updater.lastFailure = null
        update = UpdateState.Downloading(0f)
        viewModelScope.launch {
            update = try {
                val file = updater.download(release) { p -> viewModelScope.launch(Dispatchers.Main) { if (update is UpdateState.Downloading) update = UpdateState.Downloading(p) } }
                handOver(file, release)
            } catch (e: Exception) {
                UpdateState.Failed(e.message ?: "The download failed")
            }
        }
    }

    private fun handOver(file: java.io.File, release: Release): UpdateState =
        if (updater.install(file)) { waitingInstall = null; UpdateState.Installing(release) }
        else { waitingInstall = file; UpdateState.NeedsPermission(release) }

    /** Back from Android's "Install unknown apps" screen (or its installer): carry on, or show what went wrong. */
    private fun resumeUpdate() {
        val state = update
        val file = waitingInstall
        if (state is UpdateState.NeedsPermission && file != null && getApplication<Application>().packageManager.canRequestPackageInstalls())
            update = handOver(file, state.release)
        else if (state is UpdateState.Installing && Updater.lastFailure != null)
            update = UpdateState.Failed(Updater.lastFailure!!)
    }

    val games: List<Game> get() = (allPcGames + phoneGames).sortedBy { it.name.lowercase() }

    private fun apiOf(saved: SavedPc): GameDeckApi = apis.getOrPut(saved.fingerprint) {
        GameDeckApi(saved) { hosts -> store.setHosts(saved.fingerprint, hosts) }   // the address that answered is tried first next time
    }

    // ---------- pairing ----------

    fun startPairing() {
        pairError = null
        showPairing = true
    }

    fun clearPairError() { if (!pairing) pairError = null }

    fun cancelPairing() {
        showPairing = false
        pairError = null
    }

    /**
     * A pairing link from the QR scanner, the clipboard, or a link the phone opened. [showScreen] false: from Big Picture's
     * settings, which show how it goes themselves (the pairing screen stays closed).
     */
    fun pairWith(text: String?, showScreen: Boolean = true) {
        if (showScreen) showPairing = true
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
                store.saveAndConnect(saved)
                apis.remove(saved.fingerprint)   // (paired again: a new key)
                covers.forgetMisses()   // (this PC may find covers the others didn't)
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
        polling?.cancel()
        pc = saved
        api = apiOf(saved)
        savedPcs = store.all()
        problem = null
        nowPlaying = NowPlaying()
        screenshots = null   // (the other PC's)
        refresh()
    }

    /** Connects to a PC paired before (no QR code needed). */
    fun connectTo(saved: SavedPc) {
        store.connect(saved.fingerprint)
        connect(saved)
    }

    /** Stops using the PC: its games leave the library, but it stays saved, ready to connect again. */
    fun disconnect() {
        store.disconnect()
        dropPc()
    }

    /**
     * Forgets a PC: the phone removes it, and GameDeck on the PC removes the phone (when it can be reached; otherwise the PC
     * keeps listing the phone until it is removed there, in Settings › Remote). Seeing its games again needs a new QR code.
     */
    fun removePc(saved: SavedPc) {
        val api = apiOf(saved)
        viewModelScope.launch { runCatching { api.unpair() } }
        forget(saved.fingerprint)
        if (saved.fingerprint == pc?.fingerprint) dropPc()
    }

    /** The PC is no longer paired: its key, its games and what was sent to it go. */
    private fun forget(fingerprint: String) {
        store.remove(fingerprint)
        synced.edit().remove(fingerprint).apply()   // (paired again, it gets every session again)
        apis.remove(fingerprint)
        libraryCache.forget(fingerprint)
        pcLibraries = pcLibraries - fingerprint
        awayPcs = awayPcs - fingerprint
        savedPcs = store.all()
        publishShortcuts()
    }

    private fun dropPc() {
        polling?.cancel()
        pc = null
        api = null
        savedPcs = store.all()
        pcStats = null
        problem = null
        nowPlaying = NowPlaying()
        screenshotJob?.cancel()
        screenshots = null
        if (where == Where.Pc) where = Where.All   // (no PC's games left to show)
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
    fun onResume() {
        refreshPhone()
        resumeUpdate()
        photoAccess = PhoneScreenshots.hasAccess(getApplication())   // (switched in App info)
        streamApps = StreamApp.installed(getApplication())   // (one may just have been installed or removed)
    }

    fun refresh() {
        refreshPhone()
        refreshPc()
        refreshOtherPcs()
        if (tab == Tab.Media) {
            loadPcScreenshots()
            loadPhoneScreenshots()
        }
    }

    private fun refreshPhone() {
        viewModelScope.launch {
            phoneGames = withContext(Dispatchers.IO) { runCatching { phone.games() }.getOrDefault(emptyList()) }
            usageAccess = phone.hasUsageAccess()
            buildStats()
            checkLeftOff()
            sendSessions()   // (sessions just read: the PC gets them too)
        }
    }

    /**
     * Back from a phone game started from GameDeck: once its session is over (the sessions were just read), and it lasted
     * 10 minutes or more, ask where the player left off (Settings › General).
     */
    private fun checkLeftOff() {
        val (pkg, startedAt) = leftOff.lastStarted() ?: return
        val session = phone.sessions().lastOrNull { it.packageName == pkg && it.startMillis >= startedAt - 60_000 }
        if (session == null) {
            // not played (yet): give up after a day, otherwise wait for the session to show up
            if (System.currentTimeMillis() - startedAt > 24 * 3600_000L) leftOff.clearStarted()
            return
        }
        leftOff.clearStarted()
        if (AppSettings.askLeftOff && session.seconds >= LeftOffStore.ASK_AFTER_SECONDS)
            askLeftOffFor = phoneGames.firstOrNull { it.packageName == pkg }
    }

    fun saveLeftOff(text: String) {
        val game = askLeftOffFor ?: return
        askLeftOffFor = null
        leftOff.set(game.packageName!!, text)
        refreshPhone()
    }

    fun skipLeftOff() {
        askLeftOffFor = null
    }

    /** Settings › Library › Scan for games: every app checked again (also for a game engine), then the count. */
    fun scanForGames() {
        scanMessage = "Scanning…"
        viewModelScope.launch {
            phoneGames = withContext(Dispatchers.IO) {
                phone.forgetEngineChecks()
                runCatching { phone.games() }.getOrDefault(emptyList())
            }
            scanMessage = "Scan finished: ${phoneGames.size} ${if (phoneGames.size == 1) "game" else "games"} on this phone."
            buildStats()
        }
    }

    /** After a backup was imported: everything read again. */
    fun reloadAfterImport() = refresh()

    // ---------- backups (Settings › System, here and in Big Picture) ----------

    /** The result of the last export / import, shown under the buttons. */
    var backupMessage by mutableStateOf<String?>(null)
        private set

    fun exportBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { com.athathin.gamedeck.data.Backup.export(getApplication(), uri) }
            backupMessage = if (ok) "Backup saved." else "The backup couldn't be saved there."
        }
    }

    fun importBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { com.athathin.gamedeck.data.Backup.import(getApplication(), uri) }
            backupMessage = if (count == null) "That isn't a backup of GameDeck for Android." else "Backup imported ($count play sessions)."
            if (count != null) reloadAfterImport()
        }
    }

    /** The folder for the daily backup was chosen: kept (Android remembers the permission) and the first backup saved at once. */
    fun chooseBackupFolder(uri: android.net.Uri) {
        val app = getApplication<Application>()
        runCatching {
            app.contentResolver.takePersistableUriPermission(uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        AppSettings.setBackupFolder(uri.toString())
        viewModelScope.launch { withContext(Dispatchers.IO) { com.athathin.gamedeck.data.Backup.saveDaily(app, uri) } }
    }

    fun backupFolderName(): String? = AppSettings.backupFolder?.let {
        com.athathin.gamedeck.data.Backup.folderName(getApplication(), android.net.Uri.parse(it))
    }

    private fun refreshPc() {
        val saved = pc ?: return
        val api = api ?: return
        if (!loadingPcs.add(saved.fingerprint)) return
        loading = true
        viewModelScope.launch {
            try {
                loaded(saved, api.library())
                problem = null
                nowPlaying = api.nowPlaying()
                pcStats = runCatching { api.stats() }.getOrNull()
                buildStats()
                startPolling()
                sendSessions()
            } catch (e: Exception) {
                awayPcs = awayPcs + saved.fingerprint
                handle(e)
            } finally {
                loadingPcs.remove(saved.fingerprint)
                loading = false
            }
        }
    }

    /** The other paired PCs' libraries, in the background (one that is off keeps the games it had last time). */
    private fun refreshOtherPcs() {
        for (saved in savedPcs) {
            if (saved.fingerprint == pc?.fingerprint || !loadingPcs.add(saved.fingerprint)) continue
            viewModelScope.launch {
                try {
                    loaded(saved, apiOf(saved).library())
                } catch (e: Exception) {
                    awayPcs = awayPcs + saved.fingerprint
                } finally {
                    loadingPcs.remove(saved.fingerprint)
                }
            }
        }
    }

    /** A PC's library arrived: shown (each game knows its PC), kept on the phone, and the PC asked where it can be woken. */
    private fun loaded(saved: SavedPc, games: List<Game>) {
        val tagged = games.map { it.copy(pc = saved.fingerprint) }
        pcLibraries = pcLibraries + (saved.fingerprint to tagged)
        awayPcs = awayPcs - saved.fingerprint
        viewModelScope.launch {
            withContext(Dispatchers.IO) { libraryCache.save(saved.fingerprint, tagged) }
            redrawWidgets()   // (they read the library just saved)
        }
        if (wakeAsked.add(saved.fingerprint)) learnWake(saved)
        publishShortcuts()
    }

    // ---------- the home screen widgets and the app icon's shortcuts ----------

    private var widgetJob: Job? = null

    /** Redraws the widgets once for a burst of changes (every PC's library arrives right after the other). */
    private fun redrawWidgets() {
        widgetJob?.cancel()
        widgetJob = viewModelScope.launch {
            delay(500)
            withContext(Dispatchers.IO) { Widgets.draw(getApplication()) }
        }
    }

    private var shortcutsJob: Job? = null
    private var publishedShortcuts: List<Any?>? = null

    /** The long-press menu of the app's icon: the PC games played last, with their covers. */
    private fun publishShortcuts() {
        shortcutsJob?.cancel()
        shortcutsJob = viewModelScope.launch {
            val entries = Shortcuts.recent(allPcGames).map { game ->
                val saved = pcOf(game)
                val cover = covers.cached(game)
                    ?: saved?.takeIf { it.fingerprint !in awayPcs }?.let { covers.fetch(game, apiOf(it)) }
                val where = if (saved != null && savedPcs.size > 1) " · ${label(saved)}" else ""
                Shortcuts.Entry(game, game.name + where, cover)
            }
            // (most reloads change nothing here: the icons are only made again when something did)
            val now = entries.map { listOf(it.game.key, it.game.name, it.longLabel, it.cover?.path, it.cover?.lastModified()) }
            if (now != publishedShortcuts) {
                withContext(Dispatchers.IO) { Shortcuts.publish(getApplication(), entries) }
                publishedShortcuts = now
            }
            redrawWidgets()   // (a cover just fetched, a PC renamed or removed)
        }
    }

    /** A shortcut was tapped: its game's page opens and the game starts on its PC (turned on first when it is off). */
    fun playShortcut(fingerprint: String, id: String) {
        closeBigPicture()
        cancelPairing()
        val saved = savedPcs.firstOrNull { it.fingerprint == fingerprint }
        val game = pcLibraries[fingerprint]?.firstOrNull { it.id == id }
        if (saved == null || game == null) {
            showNotice("That game isn't in your library any more.")
            return
        }
        open(game)
        launchMessage = "Starting on ${label(saved)}…"
        viewModelScope.launch {
            // (just opened, the app doesn't know yet whether the PC is on)
            if (canWake(saved) && runCatching { apiOf(saved).nowPlaying() }.exceptionOrNull() is UnreachableException)
                awayPcs = awayPcs + fingerprint
            play(game)
        }
    }

    private fun learnWake(saved: SavedPc) {
        viewModelScope.launch {
            val targets = runCatching { apiOf(saved).wakeTargets() }.getOrNull() ?: return@launch   // (an older GameDeck: unknown)
            if (targets.isNotEmpty() && targets != saved.wake) {
                store.setWake(saved.fingerprint, targets)
                savedPcs = store.all()
                if (pc?.fingerprint == saved.fingerprint) pc = store.active()
            }
        }
    }

    /** It can be turned on from here: it said where while it was on. */
    fun canWake(saved: SavedPc?): Boolean = saved != null && saved.wake.isNotEmpty()

    /** It is off or away (didn't answer last time) and can be turned on from here. */
    fun canTurnOn(saved: SavedPc?): Boolean = saved != null && saved.fingerprint in awayPcs && canWake(saved)

    /**
     * Turns the PC on (Wake-on-LAN), then waits for GameDeck there to answer (up to 2½ minutes: Windows starting, then GameDeck),
     * and loads its library. [then] runs once it answers (Play on a game of a PC that was off).
     */
    fun wake(saved: SavedPc, then: (() -> Unit)? = null) {
        if (waking != null) return
        val name = label(saved)
        waking = saved.fingerprint
        wakeMessage = "Turning on $name…"
        viewModelScope.launch {
            val api = apiOf(saved)
            val started = System.currentTimeMillis()
            var awake = false
            var sends = 0
            while (!awake && System.currentTimeMillis() - started < 150_000) {
                // the packet again every 30 seconds (a single packet can get lost)
                if ((System.currentTimeMillis() - started) / 30_000 >= sends) {
                    if (!withContext(Dispatchers.IO) { WakeOnLan.send(saved.wake) } && sends == 0) {
                        wakeMessage = "Couldn't send the wake-up signal. Is the phone on the same Wi-Fi as $name?"
                        waking = null
                        return@launch
                    }
                    sends++
                }
                delay(4_000)
                awake = runCatching { api.nowPlaying() }.isSuccess
                if (!awake) wakeMessage = "Turning on $name… waiting for GameDeck to start (${(System.currentTimeMillis() - started) / 1000} s)"
            }
            waking = null
            if (!awake) {
                wakeMessage = "$name didn't answer. Its network card must allow Wake-on-LAN (\"Wake on Magic Packet\"), " +
                              "and GameDeck must start with Windows (Settings › General on the PC)."
                return@launch
            }
            wakeMessage = null
            awayPcs = awayPcs - saved.fingerprint
            if (pc?.fingerprint == saved.fingerprint) refreshPc() else runCatching { loaded(saved, api.library()) }
            showNotice("$name is on.")
            then?.invoke()
        }
    }

    fun clearWakeMessage() { if (waking == null) wakeMessage = null }

    /** Asks the game running on the connected PC to close ([force]: ends it); then watches Now Playing until it has. */
    fun closeGame(force: Boolean = false) {
        val api = api ?: return
        val name = pcName ?: "the PC"
        closingGame = true
        closeStuck = false
        onPc(name, finally = { closingGame = false }) {
            if (api.closeGame(force) == "none") {
                showNotice("No game is running on $name.")
                nowPlaying = NowPlaying()
                return@onPc
            }
            repeat(15) {   // (up to 45 seconds: it may be saving)
                delay(3_000)
                runCatching { nowPlaying = api.nowPlaying() }
                if (!nowPlaying.playing) {
                    showNotice("Closed.")
                    return@onPc
                }
            }
            closeStuck = true
        }
    }

    /** Sleep ("sleep") or shutdown ("shutdown") of the connected PC, after its countdown (cancellable at the PC). */
    fun power(action: String) {
        val api = api ?: return
        val name = pcName ?: "the PC"
        onPc(name) {
            val seconds = api.power(action).seconds.takeIf { it > 0 } ?: 60
            val what = if (action == "sleep") "goes to sleep" else "turns off"
            showNotice("$name $what in $seconds seconds (Cancel on the PC stops it).")
        }
    }

    /**
     * Something asked of the PC [name] (closing its game, sleep...): what went wrong is said in a notice. A GameDeck too old
     * for it answers "Not found": then it says to update it, rather than a puzzling "Not found."
     */
    private fun onPc(name: String, finally: () -> Unit = {}, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: NotPairedException) {
                handle(e)
            } catch (e: PcException) {
                showNotice(if (e.message == "Not found.") "Update GameDeck on $name to do this from the phone." else e.message ?: "It didn't work.")
            } catch (e: Exception) {
                showNotice("Couldn't reach $name.")
            } finally {
                finally()
            }
        }
    }

    /** The question's small print before sleep or shutdown (the same on the touch screens and in Big Picture). */
    fun countdownNote(name: String) = "$name counts down for 60 seconds first: Cancel on the PC stops it."

    private fun showNotice(text: String) {
        notice = text
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch { delay(8_000); notice = null }
    }

    /** Asks before something that can't be undone from here (closing the game, sleep, shutdown). */
    fun ask(title: String, text: String, action: String, run: () -> Unit) {
        confirm = Confirm(title, text, action, run)
    }

    fun showTab(next: Tab) {
        tab = next
        if (next == Tab.Stats) refresh()
    }

    // ---------- the phone's play, sent to the PC (its stats count it; it never sends it back to this phone) ----------

    /** Per PC (its certificate's fingerprint): the start of the newest session it has been sent. */
    private val synced = app.getSharedPreferences("sync", android.content.Context.MODE_PRIVATE)

    private var sending = false

    /**
     * Sends the phone's sessions the connected PC doesn't have yet, a few dozen at a time. A batch that fails is sent again next
     * time (the PC skips what it already has); a PC paired anew gets every session again.
     */
    private fun sendSessions() {
        val api = api ?: return
        val pc = pc ?: return
        if (sending) return
        sending = true
        viewModelScope.launch {
            try {
                val names = phoneGames.associate { it.packageName to it.name }
                val sentUpTo = synced.getLong(pc.fingerprint, 0)
                // (only the games in the phone's library, like its own stats: an app taken out of it isn't play)
                val pending = withContext(Dispatchers.IO) { phone.sessions() }
                    .filter { it.startMillis > sentUpTo && it.packageName in names }
                for (batch in pending.chunked(60)) {
                    api.sendSessions(batch.map {
                        SyncSession(it.packageName, names.getValue(it.packageName),
                                    Instant.ofEpochMilli(it.startMillis).toString(), it.seconds)
                    })
                    synced.edit().putLong(pc.fingerprint, batch.last().startMillis).apply()
                }
            } catch (_: Exception) {
                // (the PC is away or older: tried again at the next refresh)
            } finally {
                sending = false
            }
        }
    }

    private fun buildStats() {
        viewModelScope.launch {
            val phoneDays = withContext(Dispatchers.IO) { runCatching { phone.secondsPerDay(phoneGames.mapNotNull { it.packageName }.toSet()) }.getOrDefault(emptyMap()) }
            stats = CombinedStats.build(pcStats, phoneGames, phoneDays)
            // (a PC that doesn't answer: what it said last stays)
            withContext(Dispatchers.IO) { WidgetData.save(getApplication(), phoneDays, pcStats, noPc = savedPcs.isEmpty()) }
            redrawWidgets()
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
                val name = pcName ?: "The PC"
                pc?.let { forget(it.fingerprint) }   // its key no longer works: nothing to keep
                dropPc()
                problem = "$name no longer knows this phone (it was removed there). Pair it again to see its games."
            }
            is PcException -> problem = e.message
            is UnreachableException -> problem = "Can't reach ${pcName ?: "the PC"}. Is it on, with GameDeck running and Remote turned on?"
            else -> problem = "Can't reach ${pcName ?: "the PC"} right now."
        }
    }

    /** The statuses the games in the library have, for the filter chips (in the order GameDeck lists them). */
    fun statusesInUse(): List<String> {
        val used = inScope().mapNotNull { it.status }.toSet()
        return listOf("Playing", "Up next", "Completed", "Dropped").filter { it in used }
    }

    /** Whether any filter is on. */
    val filtering: Boolean get() = onlyFavorites || effectiveStatus() != null || minRating > 0 || effectiveSource() != null || effectiveGenre() != null

    fun shownGames(): List<Game> {
        val query = search.trim()
        val status = effectiveStatus()
        val source = effectiveSource()
        val genre = effectiveGenre()
        val found = inScope().filter {
            (query.isEmpty() || it.name.contains(query, ignoreCase = true)) &&
                (!onlyFavorites || it.favorite) && (status == null || it.status == status) && it.rating >= minRating &&
                (source == null || it.source == source) && (genre == null || genre in it.genres)
        }
        return when (tab) {
            Tab.Recent -> found.mapNotNull { g -> g.lastPlayedUtc?.let { runCatching { Instant.parse(it) }.getOrNull() }?.let { g to it } }
                .sortedByDescending { it.second }.map { it.first }
            else -> when (sort) {   // (the lists are by name already, and the sorts keep that order among equals)
                Sort.Name -> found
                Sort.LastPlayed -> found.sortedByDescending { it.lastPlayedUtc.millis() }
                Sort.MostPlayed -> found.sortedByDescending { it.playtimeSeconds }
                Sort.Added -> found.sortedByDescending { it.addedUtc.millis() }
                Sort.Rating -> found.sortedByDescending { it.rating }
            }
        }
    }

    private fun String?.millis(): Long = this?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0

    /** The games of the chosen "where" (all, a PC, this phone), by name: what the filters' options are taken from. */
    private fun inScope(): List<Game> = when (where) {
        Where.All -> games
        Where.Pc -> pcGames.sortedBy { it.name.lowercase() }
        Where.Phone -> phoneGames.sortedBy { it.name.lowercase() }
    }

    // (a filter chosen under "All" that the games under "Phone" can't have isn't applied there, instead of showing nothing)
    private fun effectiveStatus() = onlyStatus?.takeIf { it in statusesInUse() }
    private fun effectiveSource() = onlySource?.takeIf { it in sourcesInUse() }
    private fun effectiveGenre() = onlyGenre?.takeIf { it in genresInUse() }

    fun sourcesInUse(): List<String> = inScope().map { it.source }.filter { it.isNotBlank() }.distinct().sorted()

    fun genresInUse(): List<String> = inScope().flatMap { it.genres }.distinct().sortedBy { it.lowercase() }

    /** How many things are set in "Sort & filter" (and apply here), for its chip. */
    fun activeFilters(): Int = listOf(onlyFavorites, effectiveStatus() != null, minRating > 0, effectiveSource() != null,
                                      effectiveGenre() != null, sort != Sort.Name).count { it }

    fun resetFilters() {
        onlyFavorites = false
        onlyStatus = null
        minRating = 0
        onlySource = null
        onlyGenre = null
        sort = Sort.Name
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
        editMessage = null
        loadGameShots(game)

        if (game.onPhone) {
            viewModelScope.launch { details = withContext(Dispatchers.IO) { phoneDetails(game) } }
            return
        }

        val api = apiFor(game) ?: return
        viewModelScope.launch {
            try {
                // (the PC doesn't say which PC it is: its game keeps the phone's note of it, for Play)
                details = api.game(game.id).let { it.copy(game = it.game.copy(pc = game.pc)) }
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

    /** The heart of a phone game's page: it becomes a favorite, or stops being one (kept on the phone). */
    fun togglePhoneFavorite(game: Game) {
        val pkg = game.packageName ?: return
        val now = phoneFavorites.toggle(pkg)
        fun Game.marked() = if (packageName == pkg) copy(favorite = now) else this
        phoneGames = phoneGames.map { it.marked() }
        openGame = openGame?.marked()
        details = details?.let { it.copy(game = it.game.marked()) }
    }

    /** Favorite, rating, status or notes changed on a PC game's page: saved on its PC, then shown. */
    fun edit(game: Game, change: GameEdit) {
        val saved = pcOf(game) ?: return
        val name = label(saved)
        editMessage = null
        viewModelScope.launch {
            editing.withLock {
                try {
                    val answer = apiOf(saved).edit(game.id, change)
                    val updated = answer.game.copy(pc = saved.fingerprint)
                    if (openGame?.key == updated.key) details = answer.copy(game = updated)
                    // (the library, its copy on the phone, the shortcuts and widgets follow)
                    pcLibraries[saved.fingerprint]?.let { games -> loaded(saved, games.map { if (it.id == updated.id) updated else it }) }
                } catch (e: NotPairedException) {
                    handle(e)
                } catch (e: PcException) {
                    editMessage = if (e.message == "Not allowed.") "Update GameDeck on $name to change games from the phone." else e.message
                } catch (e: Exception) {
                    editMessage = "Not saved: couldn't reach $name."
                }
            }
        }
    }

    /**
     * The open PC game's page asked for again, so what changed on the PC (notes, stars, playtime...) shows while it is open.
     * False when the PC didn't answer.
     */
    suspend fun refreshOpenGame(): Boolean {
        val game = openGame?.takeIf { !it.onPhone } ?: return true
        val saved = pcOf(game) ?: return true
        // (after the changes on their way to the PC, so an older answer never undoes one)
        return editing.withLock {
            try {
                val answer = apiOf(saved).game(game.id).let { it.copy(game = it.game.copy(pc = saved.fingerprint)) }
                if (openGame?.key == game.key && answer != details) {
                    details = answer
                    val games = pcLibraries[saved.fingerprint].orEmpty()
                    if (games.any { it.id == answer.game.id && it != answer.game })
                        loaded(saved, games.map { if (it.id == answer.game.id) answer.game else it })
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is NotPairedException) handle(e)
                false
            }
        }
    }

    fun close() {
        openGame = null
        details = null
    }

    /** Starts a game, on the phone or on its PC. [stream]: a PC game's picture too, in that app once the game started. */
    fun play(game: Game, stream: StreamApp? = null) {
        if (game.onPhone) {
            val pkg = game.packageName!!
            if (!phone.launch(pkg)) {
                launchMessage = "${game.name} couldn't be opened. Is it still installed?"
                return
            }
            close()
            val app = getApplication<Application>()
            leftOff.started(pkg)                                   // "where did you leave off?" when back
            Background.gameStarted(app, pkg, game.name)            // the break reminder (when it is on)
            if (AppSettings.launchNotice)
                Notices.show(app, Notices.Kind.GameOn, Notices.ID_GAME_ON, "Game on!", game.name, timeoutMs = 6_000)
            if (!Notices.allowed(app) && (AppSettings.launchNotice || AppSettings.breakMinutes > 0)) wantsNoticePermission = true
            return
        }

        val saved = pcOf(game) ?: return
        val name = label(saved)

        // its PC is off (it didn't answer last time): turn it on first, then start the game
        if (canTurnOn(saved)) {
            launchMessage = null
            wake(saved) { play(game, stream) }
            return
        }

        if (launching) return
        launching = true
        launchMessage = "Starting on $name…"
        // (the game's PC becomes the connected one: its Now Playing shows the game)
        if (pc?.fingerprint != saved.fingerprint) connectTo(saved)
        val api = apiOf(saved)
        viewModelScope.launch {
            var result: String? = null
            launchMessage = try {
                when (api.launch(game.id).also { result = it }) {
                    "started" -> "Started on $name. Have fun!"
                    "running" -> "It's already running on $name."
                    "busy" -> "Another game is running on $name."
                    "cancelled" -> "It didn't start (cancelled on $name)."
                    else -> "It didn't start."
                }
            } catch (e: PcException) {
                e.message
            } catch (e: Exception) {
                if (e is NotPairedException) handle(e)
                awayPcs = awayPcs + saved.fingerprint
                if (canWake(saved)) "Can't reach $name. Turn it on?" else "Couldn't reach $name."
            } finally {
                launching = false
            }
            if ((result == "started" || result == "running") && stream != null && !stream.open(getApplication()))
                launchMessage = "Started on $name, but ${stream.label} couldn't be opened."
            delay(4_000)
            runCatching { nowPlaying = api.nowPlaying() }
            runCatching { loaded(saved, api.library()) }   // (just played: the icon's shortcuts follow)
        }
    }
}
