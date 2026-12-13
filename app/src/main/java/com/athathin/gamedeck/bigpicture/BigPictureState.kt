package com.athathin.gamedeck.bigpicture

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.athathin.gamedeck.BuildConfig
import com.athathin.gamedeck.MainViewModel
import com.athathin.gamedeck.updates.Updates
import com.athathin.gamedeck.Where
import com.athathin.gamedeck.data.AppSettings
import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.UsageAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

/** What is open over the row of games (one at a time, like on the PC). */
enum class Overlay { None, Details, Keyboard, Filters, Settings, Power, Leave, Ask }

/** What the on-screen keyboard writes: the search, or the "where did you leave off?" note. */
enum class KeyboardFor { Search, LeftOff }

enum class Sort(val label: String) { Name("Name"), MostPlayed("Most played"), LastPlayed("Last played") }

/** One line of the filters panel or the Power menu: a heading, a radio choice, or a plain action. */
data class ListRow(val text: String, val isHeader: Boolean = false, val isOn: (() -> Boolean)? = null, val activate: (() -> Unit)? = null)

/**
 * One line of a settings section, the PC's SettingRow: [isOn] shows a switch, [value] with [adjust] a "‹ choice ›", [steps]
 * a bar, [button] a button, [value] alone a plain value. A heading has only a title. Only rows that do something are selectable.
 */
data class SettingRow(
    val title: String,
    val subtitle: String? = null,
    val isHeader: Boolean = false,
    val isOn: (() -> Boolean)? = null,
    val value: (() -> String)? = null,
    val adjust: ((Int) -> Unit)? = null,
    val steps: (() -> Pair<Int, Int>)? = null,
    val button: String? = null,
    val activate: (() -> Unit)? = null,
) {
    val selectable get() = !isHeader && (activate != null || adjust != null)
}

data class SettingsSection(val name: String, val icon: ImageVector, val rows: () -> List<SettingRow>)

/** The on-screen keyboard's keys, the PC's (the symbols are for notes like "ch. 3 - boss"). */
val KeyLayout = listOf(
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-"),
    listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P", "="),
    listOf("A", "S", "D", "F", "G", "H", "J", "K", "L", ";", "'"),
    listOf("Z", "X", "C", "V", "B", "N", "M", ",", ".", "/", "\\"),
    listOf("Shift", "Caps", "Space", "⌫ Delete", "Clear", "Done"),
)

/**
 * Big Picture on the phone: the library full screen with large tiles, for a controller (touch works everywhere too). The
 * PC's Big Picture, with what a phone can do: the tabs, the row of games, a game's page with Play, search with an on-screen
 * keyboard, filters, settings, the Power menu, the sounds and the screen saver. Kept by the view model, so it survives the
 * phone turning and a game being played in between.
 */
class BigPictureState(private val app: Application, val vm: MainViewModel, private val scope: CoroutineScope) {
    val tabs = listOf("All games", "Recently played", "Stats")
    private val statsTab = 2

    var tab by mutableIntStateOf(0)
        private set
    /** The game selected in the row (kept by id, so a filter or a refresh doesn't move it to another game). */
    var selectedId by mutableStateOf<String?>(null)
        private set
    var topFocus by mutableStateOf(false)
        private set
    /** The icon selected at the top: 0 search, 1 filters, 2 settings, 3 power. */
    var topIndex by mutableIntStateOf(0)
        private set
    var overlay by mutableStateOf(Overlay.None)
        private set

    var where by mutableStateOf(Where.All)
        private set
    var sort by mutableStateOf(Sort.Name)
        private set
    var query by mutableStateOf("")
        private set

    val rowState = LazyListState()
    val statsScroll = ScrollState(0)
    val detailsScroll = ScrollState(0)

    // ---------- the controller in use ----------

    var kind by mutableStateOf(ControllerKind.None)
        private set
    /** True after a keyboard was used last: the hints then show its keys (touch leaves them as they are). */
    var keyboardInUse by mutableStateOf(false)
        private set
    var controllerName by mutableStateOf<String?>(null)
        private set
    var battery by mutableStateOf<Int?>(null)
        private set
    private var lastDeviceId = -1

    /** The buttons the hints name: the keyboard's, the controller's, or (no controller yet) the usual A / B ones. */
    val shownKind get() = when { keyboardInUse -> ControllerKind.None; kind == ControllerKind.None -> ControllerKind.Xbox; else -> kind }
    val labels get() = ButtonLabels.forKind(shownKind)

    /** A controller came or went (or its battery changed): the top bar shows the one in use, else the first one. */
    fun refreshControllers() {
        val all = Controllers.connected(app)
        val current = all.firstOrNull { lastDeviceId in it.ids } ?: all.firstOrNull()
        controllerName = current?.name
        battery = current?.batteryPercent
        kind = current?.kind ?: ControllerKind.None
    }

    // ---------- opening and closing ----------

    /** Set by the screen: Big Picture closes (back to the touch screens), or GameDeck closes. */
    var onLeave: () -> Unit = {}
    var onQuit: () -> Unit = {}

    val input = PadInput(scope) { button, fromController, deviceId -> press(button, fromController, deviceId) }

    fun opened() {
        overlay = Overlay.None
        topFocus = false
        refreshControllers()
        noteInput()
        NavSounds.play(NavSound.Enter)
    }

    private fun leave() {
        NavSounds.play(NavSound.Exit)
        input.reset()
        overlay = Overlay.None
        vm.close()
        onLeave()
    }

    // ---------- the games ----------

    fun games(): List<Game> {
        val here = when (where) {
            Where.All -> vm.allPcGames + vm.phoneGames
            Where.Pc -> vm.pcGames
            Where.Phone -> vm.phoneGames
        }
        val q = query.trim()
        val found = if (q.isEmpty()) here else here.filter { it.name.contains(q, ignoreCase = true) }
        if (tab == 1) return found.filter { lastPlayed(it) != null }.sortedByDescending { lastPlayed(it) }
        return when (sort) {
            Sort.Name -> found.sortedBy { it.name.lowercase() }
            Sort.MostPlayed -> found.sortedWith(compareByDescending<Game> { it.playtimeSeconds }.thenBy { it.name.lowercase() })
            Sort.LastPlayed -> found.sortedWith(compareByDescending<Game, Instant?>(nullsFirst<Instant>()) { lastPlayed(it) }.thenBy { it.name.lowercase() })
        }
    }

    /** What the list is narrowed down by, shown above it ("Search: “zel” · On this phone"); null when nothing is. */
    fun filterSummary(): String? = listOfNotNull(
        query.trim().takeIf { it.isNotEmpty() }?.let { "Search: “$it”" },
        when (where) { Where.All -> null; Where.Pc -> "On ${vm.pcName ?: "the PC"}"; Where.Phone -> "On this phone" },
        if (sort != Sort.Name && tab != 1) "Sorted by ${sort.label.lowercase()}" else null,
    ).takeIf { it.isNotEmpty() }?.joinToString("  ·  ")

    private fun lastPlayed(game: Game) = game.lastPlayedUtc?.let { runCatching { Instant.parse(it) }.getOrNull() }

    /** Where the selection is in [list] (the first game when the selected one isn't in it). */
    fun selectedIndex(list: List<Game>) = list.indexOfFirst { it.key == selectedId }.takeIf { it >= 0 } ?: 0

    val isGamesTab get() = tab != statsTab
    val isStatsTab get() = tab == statsTab

    // ---------- screen saver ----------

    var screenSaver by mutableStateOf(false)
        private set
    private var lastInput = SystemClock.elapsedRealtime()

    fun noteInput() { lastInput = SystemClock.elapsedRealtime() }

    /** Once a second: the screen saver starts after the minutes chosen without any input. */
    fun tick() {
        val minutes = AppSettings.screenSaverMinutes
        if (!screenSaver && minutes > 0 && SystemClock.elapsedRealtime() - lastInput >= minutes * 60_000L) screenSaver = true
    }

    /** A touch or a press: wakes the screen saver (true: it was on, and the input did nothing else). */
    fun wake(): Boolean {
        noteInput()
        if (!screenSaver) return false
        screenSaver = false
        return true
    }

    // ---------- input ----------

    /** A key from a keyboard while the on-screen keyboard is open: typed as it is (letters, digits, Backspace). */
    fun onKeyboardKey(event: KeyEvent): Boolean {
        if (overlay != Overlay.Keyboard || event.source and android.view.InputDevice.SOURCE_GAMEPAD == android.view.InputDevice.SOURCE_GAMEPAD) return false
        if (event.keyCode == KeyEvent.KEYCODE_DEL) {
            if (event.action == KeyEvent.ACTION_DOWN) { wake(); deleteChar() }
            return true
        }
        val char = event.unicodeChar
        if (char == 0 || Character.isISOControl(char)) return false
        if (event.action == KeyEvent.ACTION_DOWN) { wake(); keyboardInUse = true; type(String(Character.toChars(char))) }
        return true
    }

    /** A press of the controller, a keyboard key, or a hint touched on screen (fromController false). */
    fun press(button: Pad, fromController: Boolean = false, deviceId: Int = -1) {
        if (wake()) return   // a press during the screen saver only wakes the screen
        if (fromController) {
            if (deviceId != lastDeviceId) { lastDeviceId = deviceId; refreshControllers() }
            keyboardInUse = false
        } else if (deviceId != -1) {
            keyboardInUse = true
        }

        if (button != Pad.ScrollUp && button != Pad.ScrollDown && !againstTheEnd(button))
            NavSounds.play(when (button) {
                Pad.Confirm, Pad.Start, Pad.Y -> NavSound.Select
                Pad.RightTrigger -> if (overlay == Overlay.None && isGamesTab) NavSound.Select else NavSound.Move
                Pad.Back -> NavSound.Back
                else -> NavSound.Move
            })

        when (overlay) {
            Overlay.None -> handleMain(button)
            Overlay.Details -> handleDetails(button)
            Overlay.Keyboard -> handleKeyboard(button)
            Overlay.Filters -> handleList(button, filterRows(), ::filterIndex, { filterIndex = it }) { closeOverlay() }
            Overlay.Power -> handleList(button, powerRows(), ::powerIndex, { powerIndex = it }) { closeOverlay() }
            Overlay.Leave -> handleList(button, leaveRows(), ::leaveIndex, { leaveIndex = it }) { closeOverlay() }
            Overlay.Ask -> handleList(button, askRows, ::askIndex, { askIndex = it }) { closeOverlay() }
            Overlay.Settings -> handleSettings(button)
        }
    }

    /** True when the press would move past the end of the row of games: nothing moves, so no tick either. */
    private fun againstTheEnd(button: Pad): Boolean {
        if (overlay != Overlay.None || topFocus || !isGamesTab || button !in setOf(Pad.Left, Pad.Right)) return false
        val list = games()
        val i = selectedIndex(list)
        return list.isEmpty() || (button == Pad.Left && i <= 0) || (button == Pad.Right && i >= list.size - 1)
    }

    private fun handleMain(button: Pad) {
        if (topFocus) {
            when (button) {
                Pad.Left -> topIndex = (topIndex - 1).coerceAtLeast(0)
                Pad.Right -> topIndex = (topIndex + 1).coerceAtMost(3)
                Pad.Down, Pad.Back -> topFocus = false
                Pad.Confirm -> activateTop(topIndex)
                else -> handleMainButton(button)
            }
            return
        }
        handleMainButton(button)
    }

    private fun handleMainButton(button: Pad) {
        when (button) {
            Pad.Left -> move(-1)
            Pad.Right -> move(1)
            Pad.Up -> if (isStatsTab && statsScroll.value > 0) scrollBy(statsScroll, -1) else topFocus = true
            Pad.Down -> if (isStatsTab) scrollBy(statsScroll, 1)
            Pad.Confirm -> if (isGamesTab) openDetails()
            Pad.Back -> askToLeave()
            Pad.X -> if (isStatsTab) vm.refresh()
            Pad.Y -> openSearch()
            Pad.Select -> openFilters()
            Pad.Home -> openPower()
            Pad.Start -> {}   // (the PC's game menu: renaming, categories... are the PC's own, not the phone's)
            Pad.LeftShoulder -> switchTab(-1)
            Pad.RightShoulder -> switchTab(1)
            Pad.LeftTrigger, Pad.RightTrigger -> when {
                isStatsTab -> scrollPage(statsScroll, if (button == Pad.LeftTrigger) -1 else 1)
                button == Pad.RightTrigger -> pickRandom()
                else -> {}
            }
            Pad.ScrollUp, Pad.ScrollDown -> if (isStatsTab) glide(statsScroll, button)
        }
    }

    /** One of the icons at the top, by the controller or a touch. */
    fun activateTop(index: Int) {
        topIndex = index
        when (index) {
            0 -> openSearch()
            1 -> openFilters()
            2 -> openSettings()
            else -> openPower()
        }
    }

    fun move(step: Int) {
        val list = games()
        if (list.isEmpty()) return
        val next = (selectedIndex(list) + step).coerceIn(0, list.size - 1)
        selectedId = list[next].key
    }

    /** A tile touched: the first touch selects it, a touch on the selected one opens its page. */
    fun touchTile(game: Game) {
        if (wake()) return
        if (overlay != Overlay.None) return
        topFocus = false
        if (game.key == selectedId) { NavSounds.play(NavSound.Select); openDetails() }
        else { NavSounds.play(NavSound.Move); selectedId = game.key }
    }

    fun showTab(index: Int) {
        if (overlay != Overlay.None || index == tab) return
        tab = index
        topFocus = false
        selectedId = games().firstOrNull()?.key
        if (index == statsTab) { vm.refresh(); scope.launch { statsScroll.scrollTo(0) } }
    }

    private fun switchTab(step: Int) = showTab((tab + step + tabs.size) % tabs.size)

    private fun pickRandom() {
        val list = games()
        if (list.size < 2) return
        var pick: Game
        do pick = list.random() while (pick.key == selectedId)
        selectedId = pick.key
    }

    private fun askToLeave() { leaveIndex = 0; overlay = Overlay.Leave }

    fun closeOverlay() {
        if (overlay == Overlay.Details) vm.close()
        // a question goes back to where it was asked ("Remove this PC?": the settings)
        overlay = if (overlay == Overlay.Ask) askBackTo else Overlay.None
    }

    // ---------- a question (from the settings or the power panel): its title and its answers ----------

    var askTitle by mutableStateOf("")
        private set
    var askRows by mutableStateOf<List<ListRow>>(emptyList())
        private set
    var askIndex by mutableIntStateOf(0)

    /** Where a question goes back to when it closes: the settings it was asked from, or the games (from the power panel). */
    private var askBackTo by mutableStateOf(Overlay.Settings)
    /** The smaller line under the question ("Cancel on the PC stops it"), or null. */
    var askMessage by mutableStateOf<String?>(null)
        private set
    /** Whether the question was asked from the settings, so they stay behind it (else the games do). */
    val askOverSettings get() = askBackTo == Overlay.Settings

    /** Asks [title]; the selection starts on the last answer ("Cancel"), so a quick A press never removes anything. */
    private fun ask(title: String, rows: List<ListRow>, backTo: Overlay = Overlay.Settings, message: String? = null) {
        askTitle = title
        askMessage = message
        askRows = rows
        askIndex = rows.indexOfLast { it.activate != null }.coerceAtLeast(0)
        askBackTo = backTo
        overlay = Overlay.Ask
    }

    /** "Turn off ATHATHIN?" from the power panel: [action] or Cancel, then back to the games. */
    private fun confirmThen(title: String, message: String?, action: String, run: () -> Unit) = ask(title, listOf(
        ListRow(action, activate = { run(); closeOverlay() }),
        ListRow("Cancel", activate = ::closeOverlay),
    ), backTo = Overlay.None, message = message)

    // ---------- what only the activity can do (it sets these): Android's QR scanner and file pickers ----------

    var onScanQr: () -> Unit = {}
    var onExportBackup: () -> Unit = {}
    var onImportBackup: () -> Unit = {}
    var onChooseBackupFolder: () -> Unit = {}

    /** A pairing link copied on the PC ("Copy the pairing link") and sent to the phone: read from the clipboard. */
    private fun pastePairingLink() {
        val clipboard = app.getSystemService(android.content.ClipboardManager::class.java)
        vm.pairWith(clipboard?.primaryClip?.getItemAt(0)?.coerceToText(app)?.toString(), showScreen = false)
    }

    // ---------- scrolling (stats, a game's page) ----------

    /** The screen's own scope (set while it shows): animations need its frame clock, which the view model's scope lacks. */
    var uiScope: CoroutineScope? = null

    private fun scrollBy(state: ScrollState, direction: Int) { uiScope?.launch { state.animateScrollBy(direction * 160f) } }
    private fun scrollPage(state: ScrollState, direction: Int) { uiScope?.launch { state.animateScrollBy(direction * state.viewportSize * 0.8f) } }
    private fun glide(state: ScrollState, button: Pad) { uiScope?.launch { state.scrollBy(if (button == Pad.ScrollUp) -40f else 40f) } }

    // ---------- a game's page ----------

    var detailsGame by mutableStateOf<Game?>(null)
        private set
    /** The selected button on a game's page: one of the row under the name (true), or "← Library". */
    var detailsOnPlay by mutableStateOf(true)
        private set
    /** Which one of that row: Play (0), or "Stream with …" (1 and up). */
    var detailsButton by mutableIntStateOf(0)
        private set

    /** The streaming apps offered on the open game's page (a PC game's only). */
    val detailsStreams get() = if (detailsGame?.onPhone == false) vm.streamApps else emptyList()
    var pressingPlay by mutableStateOf(false)
        private set

    private fun openDetails() {
        val game = games().getOrNull(selectedIndex(games())) ?: return
        detailsGame = game
        detailsOnPlay = true
        detailsButton = 0
        vm.open(game)
        scope.launch { detailsScroll.scrollTo(0) }
        overlay = Overlay.Details
    }

    private fun handleDetails(button: Pad) {
        when (button) {
            Pad.Confirm -> if (detailsOnPlay) playOpenGame(detailsButton) else closeOverlay()
            Pad.Left, Pad.Right -> if (detailsOnPlay)
                detailsButton = (detailsButton + if (button == Pad.Left) -1 else 1).coerceIn(0, detailsStreams.size)
            Pad.Up -> if (detailsScroll.value > 0 && !detailsOnPlay) scrollBy(detailsScroll, -1) else selectDetailsButton(false)
            Pad.Down -> if (!detailsOnPlay) detailsOnPlay = true else scrollBy(detailsScroll, 1)
            Pad.LeftTrigger, Pad.RightTrigger -> scrollPage(detailsScroll, if (button == Pad.LeftTrigger) -1 else 1)
            Pad.ScrollUp, Pad.ScrollDown -> glide(detailsScroll, button)
            Pad.Back -> closeOverlay()
            else -> {}
        }
    }

    /** Play, or "← Library" (at the very top: the page scrolls back up to show it). */
    fun selectDetailsButton(play: Boolean) {
        detailsOnPlay = play
        if (!play) uiScope?.launch { detailsScroll.animateScrollTo(0) }
    }

    /** Shows Play pressed for a moment, plays the launch chord, then starts the game (on the phone, or on the PC). */
    fun playOpenGame(chosen: Int = 0) {
        val game = detailsGame ?: return
        if (pressingPlay) return
        detailsButton = chosen.coerceIn(0, detailsStreams.size)
        val stream = detailsStreams.getOrNull(detailsButton - 1)
        pressingPlay = true
        detailsOnPlay = true
        scope.launch {
            delay(180)
            if (AppSettings.navSounds) { NavSounds.play(NavSound.Launch); delay(NavSounds.LaunchMilliseconds) }
            pressingPlay = false
            if (overlay != Overlay.Details || detailsGame?.key != game.key) return@launch
            if (game.onPhone) {
                // back on the row of games, with this one selected, when the player comes back (like the PC)
                overlay = Overlay.None
                vm.play(game)
                if (vm.launchMessage != null) { overlay = Overlay.Details; vm.open(game) }   // (it couldn't be opened: say so on its page)
            } else {
                vm.play(game, stream)   // (on the PC: the page stays, with the answer)
            }
        }
    }

    // ---------- the on-screen keyboard ----------

    var keyboardFor by mutableStateOf(KeyboardFor.Search)
        private set
    var typed by mutableStateOf("")
        private set
    var keyRow by mutableIntStateOf(1)
        private set
    var keyCol by mutableIntStateOf(0)
        private set
    var shift by mutableStateOf(false)
        private set
    var caps by mutableStateOf(false)
        private set
    /** The game the "where did you leave off?" note is for. */
    var leftOffGame by mutableStateOf<Game?>(null)
        private set

    private fun openSearch() {
        keyboardFor = KeyboardFor.Search
        typed = query
        openKeyboard()
    }

    /** After a session of 10 minutes or more (asked by the view model): the note is written on the keyboard. */
    fun openLeftOff(game: Game) {
        leftOffGame = game
        keyboardFor = KeyboardFor.LeftOff
        typed = game.leftOff.orEmpty()
        openKeyboard()
    }

    private fun openKeyboard() {
        keyRow = 1; keyCol = 0; shift = false; caps = false
        topFocus = false
        overlay = Overlay.Keyboard
    }

    private val maxTyped get() = if (keyboardFor == KeyboardFor.Search) 60 else 200

    fun type(text: String) {
        if (typed.length + text.length > maxTyped) return
        typed += text
        if (keyboardFor == KeyboardFor.Search) searchFor(typed)
    }

    private fun deleteChar() {
        if (typed.isEmpty()) return
        typed = typed.dropLast(1)
        if (keyboardFor == KeyboardFor.Search) searchFor(typed)
    }

    private fun searchFor(text: String) {
        query = text
        selectedId = games().firstOrNull()?.key
    }

    private fun handleKeyboard(button: Pad) {
        val bottom = KeyLayout.size - 1
        when (button) {
            Pad.Left -> keyCol = (keyCol - 1 + KeyLayout[keyRow].size) % KeyLayout[keyRow].size
            Pad.Right -> keyCol = (keyCol + 1) % KeyLayout[keyRow].size
            Pad.Up -> if (keyRow > 0) moveRow(keyRow - 1)
            Pad.Down -> if (keyRow < bottom) moveRow(keyRow + 1)
            Pad.Confirm -> pressKey(KeyLayout[keyRow][keyCol])
            Pad.X -> deleteChar()
            Pad.Y -> type(" ")
            Pad.LeftShoulder -> shift = !shift
            Pad.RightShoulder -> caps = !caps
            Pad.Start -> finishKeyboard()
            Pad.Back -> cancelKeyboard()
            else -> {}
        }
    }

    /** Up / down between a row of 11 keys and the bottom row of 6 wide ones: the key underneath. */
    private fun moveRow(row: Int) {
        val from = KeyLayout[keyRow].size
        val to = KeyLayout[row].size
        keyCol = if (from == to) keyCol else ((keyCol * 2 + 1) * to / (from * 2)).coerceIn(0, to - 1)
        keyRow = row
    }

    /** A key of the on-screen keyboard (chosen with the controller, or touched). */
    fun pressKey(key: String) {
        when (key) {
            "Shift" -> shift = !shift
            "Caps" -> caps = !caps
            "Space" -> type(" ")
            "⌫ Delete" -> deleteChar()
            "Clear" -> { typed = ""; if (keyboardFor == KeyboardFor.Search) searchFor("") }
            "Done" -> finishKeyboard()
            else -> {
                val upper = shift != caps
                type(if (upper) key else key.lowercase())
                shift = false
            }
        }
    }

    fun touchKey(row: Int, col: Int) {
        if (wake()) return
        keyRow = row; keyCol = col
        NavSounds.play(if (KeyLayout[row][col] == "Done") NavSound.Select else NavSound.Move)
        pressKey(KeyLayout[row][col])
    }

    fun finishKeyboard() {
        if (keyboardFor == KeyboardFor.LeftOff) {
            val text = typed.trim()
            if (text.isEmpty()) return   // (Save needs a word: Back skips)
            vm.saveLeftOff(text)
            leftOffGame = null
        }
        overlay = Overlay.None
    }

    fun cancelKeyboard() {
        if (keyboardFor == KeyboardFor.LeftOff) { vm.skipLeftOff(); leftOffGame = null }
        overlay = Overlay.None   // (the search keeps what was typed)
    }

    // ---------- lists: filters, Power, "leave Big Picture?" ----------

    var filterIndex by mutableIntStateOf(0)
        private set
    var powerIndex by mutableIntStateOf(0)
        private set
    var leaveIndex by mutableIntStateOf(0)
        private set

    private fun openFilters() {
        topFocus = false
        filterIndex = filterRows().indexOfFirst { it.activate != null }.coerceAtLeast(0)
        overlay = Overlay.Filters
    }

    private fun openPower() {
        topFocus = false
        powerIndex = 0
        overlay = Overlay.Power
    }

    private fun showWhere(place: Where) {
        where = place
        selectedId = games().firstOrNull()?.key
    }

    fun filterRows(): List<ListRow> = buildList {
        // everything, one of your PCs (choosing another one switches to it, like the phone's chips), or this phone
        if (vm.savedPcs.isNotEmpty()) {
            add(ListRow("Where", isHeader = true))
            add(ListRow("All games", isOn = { where == Where.All }, activate = { showWhere(Where.All) }))
            for (saved in vm.savedPcs) add(ListRow("On ${vm.label(saved)}",
                isOn = { where == Where.Pc && vm.pc?.fingerprint == saved.fingerprint },
                activate = { vm.showPc(saved); showWhere(Where.Pc) }))
            add(ListRow("On this phone", isOn = { where == Where.Phone }, activate = { showWhere(Where.Phone) }))
        }
        add(ListRow("Sort by", isHeader = true))
        for (s in Sort.entries) add(ListRow(s.label, isOn = { sort == s }, activate = { sort = s; selectedId = games().firstOrNull()?.key }))
        if (query.isNotEmpty()) {
            add(ListRow("Search", isHeader = true))
            add(ListRow("Clear the search “$query”", activate = { searchFor(""); typed = ""; closeOverlay() }))
        }
    }

    fun powerRows(): List<ListRow> = buildList {
        // the connected PC: turn it on when it's off; otherwise close its game, sleep or shutdown (each asked first)
        vm.pc?.let { saved ->
            val name = vm.label(saved)
            if (saved.fingerprint in vm.awayPcs) {
                if (vm.canWake(saved) && vm.waking == null)
                    add(ListRow("Turn on $name", activate = { vm.wake(saved); closeOverlay() }))
            } else {
                val game = vm.nowPlaying.name ?: "the game"
                if (vm.nowPlaying.playing && !vm.closingGame)
                    add(ListRow("Close $game on $name", activate = {
                        confirmThen("Close $game?", "It may ask to save on $name first.", "Close") { vm.closeGame() }
                    }))
                if (vm.closeStuck)
                    add(ListRow("Close $game anyway", activate = {
                        confirmThen("Close $game anyway?", "Anything not saved is lost.", "Close anyway") { vm.closeGame(force = true) }
                    }))
                add(ListRow("Put $name to sleep", activate = {
                    confirmThen("Put $name to sleep?", vm.countdownNote(name), "Sleep") { vm.power("sleep") }
                }))
                add(ListRow("Turn off $name", activate = {
                    confirmThen("Turn off $name?", vm.countdownNote(name), "Turn off") { vm.power("shutdown") }
                }))
            }
        }
        add(ListRow("Exit Big Picture", activate = ::leave))
        add(ListRow("Exit GameDeck", activate = { NavSounds.play(NavSound.Exit); onQuit() }))
    }

    fun leaveRows(): List<ListRow> = listOf(
        ListRow("Leave Big Picture", activate = ::leave),
        ListRow("Stay", activate = ::closeOverlay),
    )

    /** Up / down through a list's rows (headings skipped), A chooses, Back (or Select for the filters) closes. */
    private fun handleList(button: Pad, rows: List<ListRow>, index: () -> Int, setIndex: (Int) -> Unit, close: () -> Unit) {
        when (button) {
            Pad.Up -> stepRow(rows, index(), -1)?.let(setIndex)
            Pad.Down -> stepRow(rows, index(), 1)?.let(setIndex)
            Pad.Confirm -> rows.getOrNull(index())?.activate?.invoke()
            Pad.Back, Pad.Home -> close()
            Pad.Select -> if (overlay == Overlay.Filters) close()
            else -> {}
        }
    }

    private fun stepRow(rows: List<ListRow>, from: Int, step: Int): Int? {
        var i = from + step
        while (i in rows.indices) { if (rows[i].activate != null) return i; i += step }
        return null
    }

    /** A row of a list touched: it is chosen. */
    fun touchRow(rows: List<ListRow>, index: Int) {
        if (wake()) return
        when (overlay) {
            Overlay.Filters -> filterIndex = index
            Overlay.Power -> powerIndex = index
            Overlay.Leave -> leaveIndex = index
            Overlay.Ask -> askIndex = index
            else -> {}
        }
        NavSounds.play(NavSound.Select)
        rows.getOrNull(index)?.activate?.invoke()
    }

    // ---------- settings ----------

    var settingsSection by mutableIntStateOf(0)
        private set
    /** True while the selection is in the section's rows (false: in the list of sections on the left). */
    var settingsInRows by mutableStateOf(false)
        private set
    var settingsRow by mutableIntStateOf(0)
        private set

    private fun openSettings() {
        topFocus = false
        vm.clearPairError()   // (an old pairing problem isn't news any more)
        settingsSection = 0
        settingsInRows = false
        overlay = Overlay.Settings
    }

    val sections: List<SettingsSection> by lazy { buildSections() }

    private fun handleSettings(button: Pad) {
        if (!settingsInRows) {
            when (button) {
                Pad.Up -> settingsSection = (settingsSection - 1).coerceAtLeast(0)
                Pad.Down -> settingsSection = (settingsSection + 1).coerceAtMost(sections.size - 1)
                Pad.Right, Pad.Confirm -> enterRows()
                Pad.Back -> closeOverlay()
                Pad.LeftShoulder -> settingsSection = (settingsSection - 1 + sections.size) % sections.size
                Pad.RightShoulder -> settingsSection = (settingsSection + 1) % sections.size
                else -> {}
            }
            return
        }
        val rows = sections[settingsSection].rows()
        val row = rows.getOrNull(settingsRow)
        when (button) {
            Pad.Up -> stepSetting(rows, -1)?.let { settingsRow = it }
            Pad.Down -> stepSetting(rows, 1)?.let { settingsRow = it }
            Pad.Left -> if (row?.adjust != null) row.adjust.invoke(-1) else settingsInRows = false
            Pad.Right -> row?.adjust?.invoke(1)
            Pad.Confirm -> row?.activate?.invoke()
            Pad.Back -> settingsInRows = false
            Pad.LeftShoulder -> { settingsSection = (settingsSection - 1 + sections.size) % sections.size; enterRows() }
            Pad.RightShoulder -> { settingsSection = (settingsSection + 1) % sections.size; enterRows() }
            else -> {}
        }
    }

    private fun enterRows() {
        val rows = sections[settingsSection].rows()
        val first = rows.indexOfFirst { it.selectable }
        if (first < 0) return
        settingsRow = first
        settingsInRows = true
    }

    private fun stepSetting(rows: List<SettingRow>, step: Int): Int? {
        var i = settingsRow + step
        while (i in rows.indices) { if (rows[i].selectable) return i; i += step }
        return null
    }

    fun touchSection(index: Int) {
        if (wake()) return
        NavSounds.play(NavSound.Move)
        settingsSection = index
        settingsInRows = false
    }

    /** A setting touched: its row is selected and it does what A does (a "‹ ›" arrow touched: that step). */
    fun touchSetting(index: Int, step: Int? = null) {
        if (wake()) return
        val row = sections[settingsSection].rows().getOrNull(index) ?: return
        if (!row.selectable) return
        settingsInRows = true
        settingsRow = index
        NavSounds.play(NavSound.Select)
        if (step != null && row.adjust != null) row.adjust.invoke(step) else row.activate?.invoke()
    }

    private fun <T> cycle(options: List<T>, current: T, step: Int, wrap: Boolean = true): T {
        val i = options.indexOf(current).coerceAtLeast(0) + step
        return if (wrap) options[(i + options.size) % options.size] else options[i.coerceIn(0, options.size - 1)]
    }

    private fun toggle(title: String, subtitle: String?, isOn: () -> Boolean, set: (Boolean) -> Unit) =
        SettingRow(title, subtitle, isOn = isOn, activate = { set(!isOn()) })

    private fun choice(title: String, subtitle: String?, value: () -> String, step: (Int) -> Unit) =
        SettingRow(title, subtitle, value = value, adjust = step, activate = { step(1) })

    private fun heading(title: String) = SettingRow(title, isHeader = true)

    private fun buildSections() = listOf(
        SettingsSection("General", Icons.Filled.Settings) {
            listOf(
                heading("Games"),
                toggle("Show a notification when a game starts", "A small \"Game on!\" when you start one of the phone's games",
                    { AppSettings.launchNotice }) { AppSettings.setLaunchNotice(it); if (it) vm.wantsNoticePermission = true },
                toggle("Ask where I left off when a game closes", "After 10 minutes or more. Shown on the game's page",
                    { AppSettings.askLeftOff }, AppSettings::setAskLeftOff),
                toggle("Show a weekly recap", "Once a week, a notification with the week before",
                    { AppSettings.weeklyRecap }) { AppSettings.setWeeklyRecap(it); if (it) vm.wantsNoticePermission = true },
                choice("Remind me to take a break", "A friendly reminder that you have been playing for quite a while",
                    { breakText(AppSettings.breakMinutes) }) {
                    val next = cycle(AppSettings.BreakChoices, AppSettings.breakMinutes, it)
                    AppSettings.setBreakMinutes(next)
                    if (next > 0) vm.wantsNoticePermission = true
                },
            )
        },
        SettingsSection("Library", Icons.AutoMirrored.Filled.LibraryBooks) {
            listOf(
                heading("Find games"),
                SettingRow("Scan for games", vm.scanMessage ?: "Looks through the phone's apps for games again", button = "Scan",
                    activate = vm::scanForGames),
                heading("Play time"),
                SettingRow("Usage access", if (vm.usageAccess) "Allowed: the phone's games show how long they were played"
                           else "Off: allow it to see how long the phone's games were played",
                    button = "Open", activate = { runCatching { UsageAccess.open(app) } }),
            ) + if (!vm.usageAccess && UsageAccess.mayBeRestricted) listOf(
                SettingRow("Android denied access?", UsageAccess.RestrictedHelp, button = "App info",
                    activate = { runCatching { UsageAccess.openAppInfo(app) } }),
            ) else emptyList()
        },
        SettingsSection("Appearance", Icons.Filled.Brush) {
            listOf(
                heading("Look"),
                choice("Theme", "The colors of GameDeck, here and on the touch screens", { AppSettings.theme.label }) {
                    AppSettings.setTheme(cycle(com.athathin.gamedeck.data.ThemeChoice.entries, AppSettings.theme, it))
                },
                choice("Size", "Bigger is easier to read from further away", {
                    AppSettings.Scales.firstOrNull { it.first == AppSettings.bpScale }?.second ?: "Normal"
                }) { step -> AppSettings.setBpScale(cycle(AppSettings.Scales.map { it.first }, AppSettings.bpScale, step)) },
                choice("Accent color", "The color of the selection rings, buttons and highlights", {
                    AppSettings.Accents.firstOrNull { it.second == AppSettings.accent }?.first ?: "Purple"
                }) { step -> AppSettings.setAccent(cycle(AppSettings.Accents.map { it.second }, AppSettings.accent, step)) },
                heading("When idle"),
                choice("Screen saver", "Fades to black with your covers moving around, against burn-in. Any button wakes it",
                    { if (AppSettings.screenSaverMinutes == 0) "Off" else "After ${AppSettings.screenSaverMinutes} minutes" }) {
                    AppSettings.setScreenSaverMinutes(cycle(AppSettings.ScreenSaverChoices, AppSettings.screenSaverMinutes, it))
                },
            )
        },
        SettingsSection("Sound", Icons.AutoMirrored.Filled.VolumeUp) {
            buildList {
                add(heading("Sounds"))
                add(toggle("Sounds", "Moving, selecting, going back, starting a game", { AppSettings.navSounds }, AppSettings::setNavSounds))
                if (AppSettings.navSounds) {
                    val volumes = AppSettings.SoundVolumes
                    add(SettingRow("Volume", null, value = { "${(AppSettings.soundVolume * 100).toInt()}%" },
                        steps = { volumes.indexOf(AppSettings.soundVolume).coerceAtLeast(0) to volumes.size },
                        adjust = { AppSettings.setSoundVolume(cycle(volumes, AppSettings.soundVolume, it, wrap = false)); NavSounds.play(NavSound.Move) },
                        activate = { AppSettings.setSoundVolume(cycle(volumes, AppSettings.soundVolume, 1)); NavSounds.play(NavSound.Move) }))
                }
            }
        },
        SettingsSection("Controller", Icons.Filled.SportsEsports) {
            buildList {
                add(heading("Buttons"))
                add(toggle("Confirm with B, go back with A", "The Nintendo arrangement, on any controller",
                    { AppSettings.swapConfirmBack }, AppSettings::setSwapConfirmBack))
                add(heading("Big Picture"))
                add(toggle("Open Big Picture when a controller connects", "Also when GameDeck opens with a controller connected",
                    { AppSettings.bpOnController }, AppSettings::setBpOnController))
                if (Build.VERSION.SDK_INT >= 31) {
                    add(heading("Battery"))
                    add(toggle("Warn when the battery is low", "A notification at 15% and at 5%, also during games",
                        { AppSettings.lowBattery }, AppSettings::setLowBattery))
                }
            }
        },
        SettingsSection("PCs", Icons.Filled.Computer) {
            buildList {
                add(heading("Your PCs"))
                for (saved in vm.savedPcs) {
                    val connected = saved.fingerprint == vm.pc?.fingerprint
                    add(SettingRow(vm.label(saved), if (connected) "Connected: its games are in the library" else "Paired, not connected",
                        button = if (connected) "Disconnect" else "Connect",
                        activate = { if (vm.pc?.fingerprint == saved.fingerprint) vm.disconnect() else vm.connectTo(saved) }))
                    add(SettingRow("Remove ${vm.label(saved)}", "Forgets it here, and GameDeck on the PC removes this phone", button = "Remove",
                        activate = {
                            ask("Remove ${vm.label(saved)}?", listOf(
                                ListRow("Remove", activate = { vm.removePc(saved); closeOverlay() }),
                                ListRow("Cancel", activate = ::closeOverlay),
                            ))
                        }))
                }
                if (vm.savedPcs.isEmpty()) add(SettingRow("No PC paired yet"))
                add(heading("Pair a new PC"))
                val pairing = when {
                    vm.pairing -> "Pairing… allow this phone on the PC"
                    else -> vm.pairError
                }
                add(SettingRow("Scan the PC's QR code", pairing ?: "On the PC: Settings › Remote › Pair the app", button = "Scan",
                    activate = { onScanQr() }))
                add(SettingRow("Paste a pairing link", "The link from the PC's \"Copy the pairing link\", sent to this phone",
                    button = "Paste", activate = ::pastePairingLink))
            }
        },
        SettingsSection("System", Icons.Filled.SettingsSuggest) {
            buildList {
                add(heading("Updates"))
                add(SettingRow("Version", null, value = { if (BuildConfig.SELF_UPDATE) BuildConfig.VERSION_NAME else "${BuildConfig.VERSION_NAME}  Beta" }))
                if (Updates.selfUpdate) {
                    add(toggle("Install updates automatically", "Once a day when GameDeck opens. Android may ask you to confirm.",
                        { Updates.auto }, Updates::changeAuto))
                    val offer = Updates.offer
                    val status = Updates.status.ifEmpty { null }
                    add(if (offer != null)
                            SettingRow("GameDeck ${offer.version} is ready", status, button = "Install", activate = { Updates.install(offer) })
                        else
                            SettingRow("Check for updates", status ?: "From github.com/athathin/GameDeck-Android",
                                button = if (Updates.busy) "Checking…" else "Check now", activate = { Updates.check() }))
                } else {
                    add(SettingRow("Updates", "The Beta doesn't update itself"))
                }
                add(toggle("Show the release notes after an update", "Shown once, when you're back from Big Picture",
                    { Updates.showNotes }, Updates::changeShowNotes))
                add(heading("Backup"))
                add(SettingRow("Export backup", vm.backupMessage ?: "Your settings, play sessions and notes in one file", button = "Export",
                    activate = { onExportBackup() }))
                add(SettingRow("Import backup", "From a file made with Export backup", button = "Import", activate = { onImportBackup() }))
                val folder = AppSettings.backupFolder
                add(SettingRow("Save a backup every day",
                    if (folder == null) "Off. In a folder you choose: Google Drive, Documents…"
                    else "On: ${vm.backupFolderName() ?: "the chosen folder"}. The last 7 days are kept",
                    button = if (folder == null) "Choose" else "Change", activate = { onChooseBackupFolder() }))
                if (folder != null)
                    add(SettingRow("Stop the daily backup", "The backups already saved stay", button = "Turn off",
                        activate = { AppSettings.setBackupFolder(null) }))
            }
        },
    )

    private fun openAndroid(action: String) {
        runCatching { app.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    companion object {
        fun breakText(minutes: Int) = when {
            minutes == 0 -> "Off"
            minutes % 60 == 0 -> if (minutes == 60) "Every hour" else "Every ${minutes / 60} hours"
            else -> "Every ${minutes / 60} h ${minutes % 60} min"
        }
    }
}
