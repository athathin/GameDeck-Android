package com.athathin.gamedeck.bigpicture

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.athathin.gamedeck.data.AppSettings
import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.formatPlaytime
import com.athathin.gamedeck.ui.Cover
import com.athathin.gamedeck.ui.Deck
import com.athathin.gamedeck.ui.ago
import kotlinx.coroutines.delay
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.random.Random

private val clockFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

/**
 * Big Picture's screen: the PC's layout on a phone held sideways. The tabs and the icons at the top, the row of large tiles
 * in the middle with the selected game's name under it, and what each button does at the bottom (each hint can be touched).
 * The panels open over it; the screen saver over everything.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BigPictureScreen(state: BigPictureState) {
    val vm = state.vm
    val ui = rememberCoroutineScope()
    DisposableEffect(ui) {
        state.uiScope = ui
        onDispose { if (state.uiScope === ui) state.uiScope = null }
    }
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            now = LocalTime.now()
            state.tick()
        }
    }
    LaunchedEffect(Unit) {
        while (true) { delay(30_000); state.refreshControllers() }   // (the battery)
    }

    // after a session of 10 minutes or more: "where did you leave off?" on the on-screen keyboard
    LaunchedEffect(vm.askLeftOffFor, state.overlay) {
        val game = vm.askLeftOffFor ?: return@LaunchedEffect
        if (state.overlay == Overlay.None) state.openLeftOff(game)
    }

    // the phone's back gesture is the Back button (a controller's B is caught before it)
    BackHandler { state.press(Pad.Back) }

    // Big Picture draws its own selection: Compose's focus never enters (it would ring the first button it finds)
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.clearFocus(force = true) }

    val base = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(base.density * AppSettings.bpScale, base.fontScale)) {
        Box(Modifier.fillMaxSize().focusProperties { enter = { FocusRequester.Cancel } }.focusGroup().background(Deck.Background)) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 24.dp, vertical = 10.dp)) {
                TopBar(state, now)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (state.isStatsTab) StatsPage(state) else GamesRow(state)
                }
                BottomBar(state)
            }

            when (state.overlay) {
                Overlay.Details -> DetailsPage(state)
                Overlay.Keyboard -> KeyboardPanel(state)
                Overlay.Filters -> SidePanel(state, "Filters", state.filterRows(), state.filterIndex)
                Overlay.Power -> CenterList(state, "Power", state.powerRows(), state.powerIndex)
                Overlay.Leave -> CenterList(state, "Leave Big Picture?", state.leaveRows(), state.leaveIndex)
                Overlay.Settings -> SettingsPage(state)
                Overlay.Ask -> {   // a question ("Remove this PC?"), over the settings when asked from them, else over the games
                    if (state.askOverSettings) SettingsPage(state)
                    CenterList(state, state.askTitle, state.askRows, state.askIndex, state.askMessage)
                }
                Overlay.None -> {}
            }

            if (state.screenSaver) ScreenSaver(state)
        }
    }
}

// ---------- the top: tabs, icons, clock ----------

@Composable
private fun TopBar(state: BigPictureState, now: LocalTime) {
    val l = state.labels
    BoxWithConstraints(Modifier.fillMaxWidth().height(52.dp)) {
        // a phone held sideways at a bigger size has little room: tighter, and without the LB / RB chips (the buttons still work)
        val compact = maxWidth < 720.dp
        val tiny = maxWidth < 600.dp
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (!tiny) Chip(l.left, onClick = { state.press(Pad.LeftShoulder) })
            for ((i, name) in state.tabs.withIndex()) {
                val selected = i == state.tab
                Column(Modifier.padding(start = if (tiny && i == 0) 0.dp else if (compact) 12.dp else 18.dp).width(IntrinsicSize.Max)
                           .clip(RoundedCornerShape(6.dp)).clickable { if (!state.wake()) { NavSounds.play(NavSound.Move); state.showTab(i) } }) {
                    Text(name, fontSize = if (compact) 16.sp else 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                         color = if (selected) Deck.Text else Deck.Muted, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
                    Box(Modifier.height(3.dp).fillMaxWidth().background(if (selected) Deck.Accent else Color.Transparent))
                }
            }
            if (!tiny) {
                Spacer(Modifier.width(if (compact) 12.dp else 18.dp))
                Chip(l.right, onClick = { state.press(Pad.RightShoulder) })
            }

            Box(Modifier.weight(1f).padding(start = 8.dp), contentAlignment = Alignment.CenterEnd) { NowPlaying(state) }

            val icons = listOf(Icons.Filled.Search to "Search", Icons.Filled.FilterList to "Filters",
                               Icons.Filled.Settings to "Settings", Icons.Filled.PowerSettingsNew to "Power")
            for ((i, pair) in icons.withIndex()) {
                val selected = state.topFocus && state.topIndex == i && state.overlay == Overlay.None
                Box(
                    Modifier.padding(start = if (compact) 6.dp else 8.dp).size(if (compact) 36.dp else 40.dp).clip(CircleShape)
                        .background(if (selected) Deck.Accent else Deck.Raised)
                        .clickable { if (!state.wake()) { NavSounds.play(NavSound.Select); state.activateTop(i) } },
                    contentAlignment = Alignment.Center,
                ) { Icon(pair.first, pair.second, tint = if (selected) Color.White else Deck.Text, modifier = Modifier.size(if (compact) 20.dp else 22.dp)) }
            }
            Text(now.format(clockFormat), fontSize = if (compact) 17.sp else 22.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text,
                 maxLines = 1, modifier = Modifier.padding(start = if (compact) 10.dp else 16.dp))
        }
    }
}
/** A game started on the PC from GameDeck is running: shown at the top, like the PC's Now Playing banner. */
@Composable
private fun NowPlaying(state: BigPictureState) {
    val playing = state.vm.nowPlaying
    if (!playing.playing) return
    Row(Modifier.widthIn(max = 220.dp).clip(RoundedCornerShape(8.dp)).background(Deck.AccentSoft)
            .padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Deck.Good))
        Text("Playing ${playing.name} on ${state.vm.pcName ?: "the PC"}", fontSize = 13.sp, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
             modifier = Modifier.padding(start = 8.dp))
    }
}

// ---------- the middle: the row of games ----------

@Composable
private fun GamesRow(state: BigPictureState) {
    val vm = state.vm
    val games = state.games()
    val index = state.selectedIndex(games)
    val selected = games.getOrNull(index)
    val summary = state.filterSummary()

    if (summary != null) {
        Text(summary, fontSize = 13.sp, color = Deck.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
             modifier = Modifier.padding(top = 2.dp))
    }

    if (games.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(
            when {
                state.query.isNotBlank() -> "No game matches “${state.query.trim()}”."
                state.tab == 1 -> "Nothing played yet."
                vm.loading -> "Loading…"
                else -> "No games here yet."
            },
            fontSize = 20.sp, color = Deck.Muted, textAlign = TextAlign.Center,
        ) }
        return
    }

    LaunchedEffect(index, games.size, state.tab) { state.rowState.animateScrollToItem(index) }

    BoxWithConstraints(Modifier.fillMaxSize().padding(top = if (summary != null) 20.dp else 0.dp)) {
        val tileHeight = (maxHeight - if (summary != null) 96.dp else 76.dp).coerceIn(120.dp, 420.dp)
        val tileWidth = tileHeight * 2 / 3
        val side = ((maxWidth - tileWidth) / 2).coerceAtLeast(0.dp)
        Column(Modifier.fillMaxSize()) {
            LazyRow(
                state = state.rowState,
                contentPadding = PaddingValues(horizontal = side),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().height(tileHeight + 16.dp),
                userScrollEnabled = true,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(games, key = { _, g -> g.key }) { i, game ->   // (the same game on two PCs: two tiles)
                    Tile(state, game, i == index && !state.topFocus, tileWidth)
                }
            }
            if (selected != null) {
                Text(selected.name, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text, maxLines = 1,
                     overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                Text(subtitle(state, selected), fontSize = 14.sp, color = Deck.Muted, maxLines = 1, textAlign = TextAlign.Center,
                     modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private fun subtitle(state: BigPictureState, game: Game): String = listOfNotNull(
    if (game.onPhone) "On this phone" else "On ${state.vm.pcName ?: "the PC"}",
    if (game.playtimeSeconds > 0) formatPlaytime(game.playtimeSeconds) else "Not played",
    game.lastPlayedUtc?.let { "Played ${ago(it)}" },
).joinToString("  ·  ")

@Composable
private fun Tile(state: BigPictureState, game: Game, selected: Boolean, width: Dp) {
    val scale by animateFloatAsState(if (selected) 1f else 0.9f, tween(150), label = "tile")
    Box(
        Modifier.width(width).scale(scale).clip(RoundedCornerShape(12.dp))
            .border(if (selected) 3.dp else 0.dp, if (selected) Deck.Accent else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { state.touchTile(game) }
            .padding(if (selected) 3.dp else 0.dp),
    ) {
        Cover(game, state.vm, Modifier.width(width))
        if (state.vm.pc != null) {
            Icon(if (game.onPhone) Icons.Filled.PhoneAndroid else Icons.Filled.Computer,
                 if (game.onPhone) "On this phone" else "On the PC", tint = Color.White,
                 modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Color(0x99000000)).padding(4.dp).size(14.dp))
        }
    }
}

// ---------- the Stats tab ----------

@Composable
private fun StatsPage(state: BigPictureState) {
    val stats = state.vm.stats
    Column(Modifier.fillMaxSize().verticalScroll(state.statsScroll).padding(top = 12.dp, bottom = 12.dp)) {
        if (stats == null) {
            Text("Loading…", color = Deck.Muted, fontSize = 18.sp)
            return
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatBox("Total play time", formatPlaytime(stats.totalSeconds), Modifier.weight(1f))
            StatBox("This week", formatPlaytime(stats.thisWeekSeconds), Modifier.weight(1f))
            StatBox("Day streak", "${stats.streakDays} ${if (stats.streakDays == 1) "day" else "days"}", Modifier.weight(1f))
            StatBox("Games played", "${stats.gamesPlayed} of ${stats.games}", Modifier.weight(1f))
        }
        Panel(Modifier.padding(top = 12.dp)) {
            Text("The last 14 days", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
            val most = stats.lastDays.maxOfOrNull { it.seconds }?.coerceAtLeast(1) ?: 1
            Row(Modifier.fillMaxWidth().height(110.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom) {
                for (day in stats.lastDays) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        val part = day.seconds.toFloat() / most
                        Box(Modifier.fillMaxWidth().height((70 * part).dp.coerceAtLeast(2.dp)).clip(RoundedCornerShape(3.dp))
                                .background(if (day.seconds > 0) Deck.Accent else Deck.Raised))
                        Text(day.date.takeLast(2).trimStart('0'), fontSize = 11.sp, color = Deck.Dim, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        Panel(Modifier.padding(top = 12.dp)) {
            Text("Most played", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
            if (stats.mostPlayed.isEmpty()) Text("Nothing played yet.", color = Deck.Muted, modifier = Modifier.padding(top = 6.dp))
            for ((i, top) in stats.mostPlayed.withIndex()) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("${i + 1}.  ${top.name}", color = Deck.Text, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1,
                         overflow = TextOverflow.Ellipsis)
                    Text(formatPlaytime(top.seconds), color = Deck.Muted, fontSize = 16.sp)
                }
            }
        }
        if (stats.phoneSeconds > 0 && stats.pcSeconds > 0) {
            Text("On this phone ${formatPlaytime(stats.phoneSeconds)}, on the PC ${formatPlaytime(stats.pcSeconds)}.",
                 color = Deck.Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier) {
    Panel(modifier) {
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, fontSize = 13.sp, color = Deck.Muted)
    }
}

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Deck.Panel).padding(16.dp)) { content() }
}

// ---------- the bottom: what the buttons do ----------

@Composable
private fun BottomBar(state: BigPictureState) {
    val l = state.labels
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        Hint(state, HomeIcon(state), "POWER", Pad.Home)
        Text(
            state.controllerName?.let { name -> name + (state.battery?.let { "  ·  $it%" } ?: "") }
                ?: "No controller: touch works too",
            fontSize = 13.sp, color = if ((state.battery ?: 100) <= 15) Deck.Bad else Deck.Muted, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp).weight(1f),
        )
        when {
            state.isStatsTab && !state.topFocus -> {
                Hint(state, { Round(l.x) }, "REFRESH", Pad.X)
                Hint(state, { Chip("${l.leftTrigger} / ${l.rightTrigger}") }, "SCROLL", null)
            }
            else -> {
                if (!state.topFocus) {
                    Hint(state, { Round(l.y) }, "SEARCH", Pad.Y)
                    Hint(state, { Chip(l.select) }, "FILTERS", Pad.Select)
                }
                Hint(state, { Round(l.confirm) }, "SELECT", Pad.Confirm)
            }
        }
        Hint(state, { Round(l.back) }, "BACK", Pad.Back)
    }
}

/** The Home button of the controller in use: Xbox, PS, or a house. */
private fun HomeIcon(state: BigPictureState): @Composable () -> Unit = {
    when (state.shownKind) {
        ControllerKind.None -> Chip(state.labels.home)
        ControllerKind.PlayStation -> Chip("PS")
        else -> Box(Modifier.size(30.dp).clip(CircleShape).background(Deck.Raised), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Home, null, tint = Deck.Text, modifier = Modifier.size(18.dp))
        }
    }
}

/** One hint: the button, then what it does. Touching it does what the button does (none: only shown). */
@Composable
private fun Hint(state: BigPictureState, icon: @Composable () -> Unit, text: String, button: Pad?, light: Boolean = false) {
    Row(
        Modifier.padding(start = 14.dp).clip(RoundedCornerShape(16.dp))
            .then(if (button != null) Modifier.clickable { state.press(button) } else Modifier)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Text(text, fontSize = 14.sp, fontWeight = if (light) FontWeight.Normal else FontWeight.Bold,
             color = if (light) Deck.Muted else Deck.Text, modifier = Modifier.padding(start = 8.dp))
    }
}

/** A small rounded label like a button cap: "LB", "View", "Enter"... */
@Composable
private fun Chip(text: String, onClick: (() -> Unit)? = null) {
    Box(
        Modifier.clip(RoundedCornerShape(12.dp)).background(Deck.Raised)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text) }
}

/** A round face button ("A", "✕"...). */
@Composable
private fun Round(text: String) {
    if (text.length > 2) return Chip(text)   // (the keyboard's keys: Enter, Esc)
    Box(Modifier.size(28.dp).clip(CircleShape).background(Deck.Raised), contentAlignment = Alignment.Center) {
        ButtonGlyph(text, Deck.Text, fontSize = 14.sp, markSize = 13.dp)
    }
}

@Composable
private fun HintRow(state: BigPictureState, modifier: Modifier = Modifier, hints: List<Triple<String, String, Pad?>>) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        for ((label, text, button) in hints) {
            val face = button in setOf(Pad.Confirm, Pad.Back, Pad.X, Pad.Y)
            Hint(state, { if (face) Round(label) else Chip(label) }, text, button, light = true)
        }
    }
}

// ---------- a game's page ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsPage(state: BigPictureState) {
    val vm = state.vm
    val game = state.detailsGame ?: return
    val details = vm.details?.takeIf { it.game.key == game.key }
    val l = state.labels
    val cover = remember(game.key) { vm.covers.cached(game) }

    Box(Modifier.fillMaxSize().background(Deck.Background).clickable(remember { MutableInteractionSource() }, null) { state.wake() }) {
        cover?.let {
            AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().alpha(0.14f))
        }
        Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(start = 32.dp, end = 32.dp, top = 20.dp, bottom = 52.dp)) {
            BoxWithConstraints(Modifier.fillMaxHeight()) {
                Cover(game, vm, Modifier.width((maxHeight * 2 / 3).coerceAtMost(260.dp)).clip(RoundedCornerShape(12.dp)))
            }
            Column(Modifier.padding(start = 28.dp).weight(1f).verticalScroll(state.detailsScroll)) {
                PageButton("← Library", selected = !state.detailsOnPlay, small = true) {
                    if (!state.wake()) { NavSounds.play(NavSound.Back); state.selectDetailsButton(false); state.closeOverlay() }
                }
                Text(game.name, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text, modifier = Modifier.padding(top = 12.dp))
                Text(subtitle(state, game), fontSize = 15.sp, color = Deck.Muted, modifier = Modifier.padding(top = 4.dp))

                FlowRow(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // (Now Playing is the connected PC's: the same game on another PC isn't the one playing)
                    val resume = !game.onPhone && vm.nowPlaying.playing && vm.nowPlaying.id == game.id && game.pc == vm.pc?.fingerprint
                    val itsPc = vm.pcOf(game)
                    val pcLabel = itsPc?.let(vm::label) ?: "the PC"
                    val label = when {
                        resume -> "Playing"
                        game.onPhone -> "Play"
                        vm.waking != null && vm.waking == itsPc?.fingerprint -> "Turning on $pcLabel…"
                        vm.canTurnOn(itsPc) ->"Turn on $pcLabel and play"
                        else -> "Play on $pcLabel"
                    }
                    val buttons = listOf(label) + state.detailsStreams.map { "Stream with ${it.label}" }
                    buttons.forEachIndexed { i, text ->
                        val chosen = state.detailsOnPlay && state.detailsButton == i
                        PageButton(text, selected = chosen, pressed = chosen && state.pressingPlay,
                                   icon = if (i == 0) Icons.Filled.PlayArrow else null) {
                            if (!state.wake()) { NavSounds.play(NavSound.Select); state.playOpenGame(i) }
                        }
                    }
                }
                (vm.wakeMessage?.takeIf { !game.onPhone } ?: vm.launchMessage)?.let {
                    Text(it, color = Deck.Muted, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp))
                }

                game.leftOff?.takeIf { it.isNotBlank() }?.let {
                    Panel(Modifier.padding(top = 16.dp)) {
                        Text("Where you left off", fontSize = 13.sp, color = Deck.Muted)
                        Text(it, fontSize = 17.sp, color = Deck.Text, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                details?.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, fontSize = 15.sp, color = Deck.Text, modifier = Modifier.padding(top = 16.dp))
                }
                val facts = listOfNotNull(
                    details?.developers?.takeIf { it.isNotEmpty() }?.let { "By ${it.joinToString()}" },
                    details?.released?.let { "Released $it" },
                    game.genres.takeIf { it.isNotEmpty() }?.joinToString(),
                )
                if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), fontSize = 14.sp, color = Deck.Muted, modifier = Modifier.padding(top = 10.dp))

                details?.history?.let { h ->
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatBox("Sessions", "${h.sessions}", Modifier.weight(1f))
                        StatBox("Average", formatPlaytime(h.averageSeconds), Modifier.weight(1f))
                        StatBox("Longest", formatPlaytime(h.longestSeconds), Modifier.weight(1f))
                        StatBox("Days played", "${h.daysPlayed}", Modifier.weight(1f))
                    }
                }
                if (!details?.recentSessions.isNullOrEmpty()) {
                    Text("Recent sessions", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text, modifier = Modifier.padding(top = 16.dp))
                    for (s in details!!.recentSessions) {
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            Text(s.`when`, color = Deck.Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(s.duration, color = Deck.Text, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
        HintRow(state, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), listOf(
            Triple(l.confirm, if (!state.detailsOnPlay) "Library" else if (state.detailsButton > 0) "Stream" else "Play", Pad.Confirm),
            Triple("${l.leftTrigger} / ${l.rightTrigger}", "Scroll", null),
            Triple(l.back, "Back", Pad.Back),
        ))
    }
}

@Composable
private fun PageButton(text: String, selected: Boolean, small: Boolean = false, pressed: Boolean = false, icon: ImageVector? = null,
                       onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.scale(if (pressed) 0.94f else 1f).clip(shape)
            .background(if (selected) Deck.Accent else Deck.Raised)
            .border(if (selected) 2.dp else 0.dp, if (selected) Deck.Text.copy(alpha = 0.6f) else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = if (small) 14.dp else 28.dp, vertical = if (small) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, null, tint = if (selected) Color.White else Deck.Text, modifier = Modifier.size(22.dp).padding(end = 4.dp)) }
        Text(text, fontSize = if (small) 14.sp else 18.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.White else Deck.Text)
    }
}

// ---------- the on-screen keyboard ----------

@Composable
private fun KeyboardPanel(state: BigPictureState) {
    val l = state.labels
    val search = state.keyboardFor == KeyboardFor.Search
    Scrim(onClick = { state.cancelKeyboard() }) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val keyHeight = ((maxHeight - 215.dp) / KeyLayout.size).coerceIn(20.dp, 44.dp)
            Column(
                Modifier.widthIn(max = 680.dp).fillMaxWidth(0.92f).clip(RoundedCornerShape(14.dp)).background(Deck.Panel)
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(if (search) "Search" else "Where did you leave off?", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
                if (!search) Text("In ${state.leftOffGame?.name}. A word or two is enough; it shows on the game's page.",
                                  fontSize = 13.sp, color = Deck.Muted)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).background(Deck.Background)
                        .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (state.typed.isEmpty()) (if (search) "Type to search your games" else "e.g. chapter 3, before the boss") else state.typed + "▏",
                        fontSize = 20.sp, color = if (state.typed.isEmpty()) Deck.Dim else Deck.Text, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (search) {
                        val count = state.games().size
                        Text("$count ${if (count == 1) "game" else "games"}", fontSize = 14.sp, color = Deck.Muted)
                    }
                }
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((r, row) in KeyLayout.withIndex()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for ((c, key) in row.withIndex()) {
                                val selected = r == state.keyRow && c == state.keyCol
                                val on = (key == "Shift" && state.shift) || (key == "Caps" && state.caps)
                                val shown = when {
                                    key.length == 1 && key[0].isLetter() -> if (state.shift != state.caps) key else key.lowercase()
                                    key == "Done" && !search -> "Save"
                                    else -> key
                                }
                                val button = when (key) { "Shift" -> l.left; "Caps" -> l.right; "Space" -> l.y; "⌫ Delete" -> l.x; "Done" -> l.start; else -> null }
                                Row(
                                    Modifier.weight(1f).height(keyHeight).clip(RoundedCornerShape(6.dp))
                                        .background(when { selected -> Deck.Accent; on -> Deck.AccentSoft; else -> Deck.Raised })
                                        .clickable { state.touchKey(r, c) },
                                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(shown, fontSize = if (key.length == 1) (if (keyHeight < 30.dp) 14.sp else 18.sp) else (if (keyHeight < 30.dp) 12.sp else 14.sp), fontWeight = FontWeight.SemiBold,
                                         color = if (selected) Color.White else Deck.Text, maxLines = 1)
                                    if (button != null && state.shownKind != ControllerKind.None) {
                                        ButtonGlyph(button, if (selected) Color.White else Deck.Muted, fontSize = 11.sp, markSize = 9.dp,
                                                    weight = FontWeight.Normal, modifier = Modifier.padding(start = 6.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                HintRow(state, Modifier.padding(top = 10.dp), listOf(
                    Triple(l.confirm, "Type", Pad.Confirm),
                    Triple(l.back, if (search) "Close" else "Skip", Pad.Back),
                ))
            }
        }
    }
}

// ---------- the panels with rows: filters (right), Power and "leave?" (centre) ----------

@Composable
private fun Scrim(onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xB0000000))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)) { content() }
}

@Composable
private fun SidePanel(state: BigPictureState, title: String, rows: List<ListRow>, selected: Int) {
    val l = state.labels
    Scrim(onClick = { state.closeOverlay() }) {
        Column(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(340.dp).background(Deck.Panel)
                .clickable(remember { MutableInteractionSource() }, null) {}
                .windowInsetsPadding(WindowInsets.displayCutout).padding(vertical = 16.dp),
        ) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text, modifier = Modifier.padding(horizontal = 24.dp))
            Rows(state, rows, selected, Modifier.weight(1f).padding(top = 8.dp))
            HintRow(state, Modifier.padding(horizontal = 12.dp), listOf(
                Triple(l.confirm, "Choose", Pad.Confirm), Triple(l.back, "Close", Pad.Back),
            ))
        }
    }
}

@Composable
private fun CenterList(state: BigPictureState, title: String, rows: List<ListRow>, selected: Int, message: String? = null) {
    val l = state.labels
    Scrim(onClick = { state.closeOverlay() }) {
        Column(
            Modifier.align(Alignment.Center).width(380.dp).clip(RoundedCornerShape(14.dp)).background(Deck.Panel)
                .clickable(remember { MutableInteractionSource() }, null) {}.padding(vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text, textAlign = TextAlign.Center,
                 modifier = Modifier.padding(horizontal = 28.dp))
            message?.let {
                Text(it, fontSize = 15.sp, color = Deck.Muted, textAlign = TextAlign.Center,
                     modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 6.dp))
            }
            Rows(state, rows, selected, Modifier.padding(top = 8.dp))
            HintRow(state, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), listOf(
                Triple(l.confirm, "Choose", Pad.Confirm), Triple(l.back, "Cancel", Pad.Back),
            ))
        }
    }
}

@Composable
private fun Rows(state: BigPictureState, rows: List<ListRow>, selected: Int, modifier: Modifier) {
    val list = rememberLazyListState()
    LaunchedEffect(selected) { if (rows.isNotEmpty()) list.animateScrollToItem((selected - 2).coerceAtLeast(0)) }
    LazyColumn(modifier.fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = 16.dp)) {
        itemsIndexed(rows) { i, row ->
            if (row.isHeader) {
                Text(row.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Deck.Muted,
                     modifier = Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp))
                return@itemsIndexed
            }
            val chosen = i == selected
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (chosen) Deck.Accent else Color.Transparent)
                    .clickable { state.touchRow(rows, i) }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.isOn?.let { isOn ->
                    val on = isOn()
                    Box(Modifier.size(18.dp).clip(CircleShape).border(2.dp, if (chosen) Color.White else Deck.Muted, CircleShape).padding(4.dp)
                            .clip(CircleShape).background(if (on) (if (chosen) Color.White else Deck.Accent) else Color.Transparent))
                    Spacer(Modifier.width(12.dp))
                }
                Text(row.text, fontSize = 17.sp, color = if (chosen) Color.White else Deck.Text)
            }
        }
    }
}

// ---------- settings ----------

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)   // (BringIntoViewRequester)
@Composable
private fun SettingsPage(state: BigPictureState) {
    val l = state.labels
    val section = state.sections[state.settingsSection]
    val rows = section.rows()
    BoxWithConstraints(Modifier.fillMaxSize().background(Deck.Background).clickable(remember { MutableInteractionSource() }, null) {}
            .windowInsetsPadding(WindowInsets.displayCutout).padding(start = 24.dp, end = 24.dp, top = 14.dp)) {
        // at a bigger size the phone has little room: a slimmer list of sections, and each setting's control under its words
        val compact = maxWidth < 720.dp
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f)) {
                Column(Modifier.width(if (compact) 170.dp else 210.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { state.press(Pad.Back) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Deck.Text, modifier = Modifier.padding(6.dp))
                        Text("Settings", fontSize = if (compact) 20.sp else 24.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
                    }
                    Spacer(Modifier.height(8.dp))
                    for ((i, s) in state.sections.withIndex()) {
                        val chosen = i == state.settingsSection
                        val focused = chosen && !state.settingsInRows
                        // the chosen section scrolls into view (the list is longer than a phone held sideways is high)
                        val reveal = remember { BringIntoViewRequester() }
                        LaunchedEffect(chosen) { if (chosen) reveal.bringIntoView() }
                        Row(
                            Modifier.bringIntoViewRequester(reveal).fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp))
                                .background(when { focused -> Deck.Accent; chosen -> Deck.Raised; else -> Color.Transparent })
                                .clickable { state.touchSection(i) }.padding(horizontal = 12.dp, vertical = if (compact) 7.dp else 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(s.icon, null, tint = if (focused) Color.White else Deck.Accent, modifier = Modifier.size(20.dp))
                            Text(s.name, fontSize = 16.sp, color = if (focused) Color.White else Deck.Text, maxLines = 1,
                                 modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
                Column(Modifier.padding(start = if (compact) 16.dp else 24.dp).weight(1f)) {
                    Text(section.name, fontSize = if (compact) 20.sp else 26.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
                    val list = rememberLazyListState()
                    LaunchedEffect(state.settingsRow, state.settingsSection, state.settingsInRows) {
                        if (state.settingsInRows) list.animateScrollToItem((state.settingsRow - 1).coerceAtLeast(0))
                        else list.scrollToItem(0)
                    }
                    LazyColumn(Modifier.weight(1f).padding(top = 4.dp), state = list) {
                        itemsIndexed(rows) { i, row -> SettingLine(state, row, i, state.settingsInRows && i == state.settingsRow, stacked = compact) }
                    }
                }
            }
            val selectedRow = rows.getOrNull(state.settingsRow)?.takeIf { state.settingsInRows }
            HintRow(state, Modifier.align(Alignment.End).padding(vertical = 8.dp), buildList {
                add(Triple(l.confirm, if (state.settingsInRows) "Change" else "Open", Pad.Confirm))
                if (selectedRow?.adjust != null) add(Triple("◀ ▶", "Choose", null))
                add(Triple("${l.left} / ${l.right}", "Section", null))
                add(Triple(l.back, "Back", Pad.Back))
            })
        }
    }
}

/** One setting: its words, and on the right (or under them, [stacked]) its switch, choice, bar or button. */
@Composable
private fun SettingLine(state: BigPictureState, row: SettingRow, index: Int, selected: Boolean, stacked: Boolean) {
    if (row.isHeader) {
        Text(row.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Deck.Muted, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
        return
    }
    val shape = RoundedCornerShape(10.dp)
    val card = Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(shape)
        .background(if (selected) Deck.AccentSoft else Deck.Panel)
        .border(if (selected) 2.dp else 0.dp, if (selected) Deck.Accent else Color.Transparent, shape)
        .then(if (row.selectable) Modifier.clickable { state.touchSetting(index) } else Modifier)
        .padding(horizontal = 16.dp, vertical = if (stacked) 9.dp else 11.dp)
    val words: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            Text(row.title, fontSize = 16.sp, color = Deck.Text)
            row.subtitle?.let { Text(it, fontSize = 13.sp, color = Deck.Muted) }
        }
    }
    val control: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                row.isOn != null -> Switch(row.isOn())
                row.steps != null -> {
                    val (at, count) = row.steps.invoke()
                    Arrow("‹") { state.touchSetting(index, -1) }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (i in 0 until count) Box(Modifier.size(width = 22.dp, height = 8.dp).clip(RoundedCornerShape(4.dp))
                                                          .background(if (i <= at) Deck.Accent else Deck.Raised))
                    }
                    Text(row.value?.invoke().orEmpty(), fontSize = 14.sp, color = Deck.Text, modifier = Modifier.padding(start = 8.dp).width(44.dp))
                    Arrow("›") { state.touchSetting(index, 1) }
                }
                row.value != null && row.adjust != null -> {
                    Arrow("‹") { state.touchSetting(index, -1) }
                    Text(row.value.invoke(), fontSize = 15.sp, color = Deck.Text, textAlign = TextAlign.Center, modifier = Modifier.width(140.dp))
                    Arrow("›") { state.touchSetting(index, 1) }
                }
                row.button != null -> Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (selected) Deck.Accent else Deck.Raised)
                                              .padding(horizontal = 16.dp, vertical = 7.dp)) {
                    Text(row.button, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.White else Deck.Text)
                }
                row.value != null -> Text(row.value.invoke(), fontSize = 15.sp, color = Deck.Muted)
            }
        }
    }
    val hasControl = row.isOn != null || row.steps != null || row.value != null || row.button != null
    if (stacked && hasControl && row.isOn == null) {
        Column(card) {
            words(Modifier)
            Box(Modifier.padding(top = 6.dp)) { control() }
        }
    } else {
        Row(card, verticalAlignment = Alignment.CenterVertically) {
            words(Modifier.weight(1f))
            if (hasControl) { Spacer(Modifier.width(12.dp)); control() }
        }
    }
}
@Composable
private fun Arrow(text: String, onClick: () -> Unit) {
    Box(Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 22.sp, color = Deck.Text)
    }
}

/** An on / off switch: the knob on the right and the accent color when on (the PC's). */
@Composable
private fun Switch(on: Boolean) {
    Box(Modifier.size(width = 48.dp, height = 26.dp).clip(CircleShape).background(if (on) Deck.Accent else Deck.Dim).padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(Color.White))
    }
}

// ---------- the screen saver ----------

/**
 * Against burn-in: black, with one of the covers and the clock fading in at another place every 12 seconds, so nothing stays
 * in one spot (the PC's). Any button or touch wakes the screen.
 */
@Composable
private fun ScreenSaver(state: BigPictureState) {
    val covers = remember { (state.vm.allPcGames + state.vm.phoneGames).mapNotNull { state.vm.covers.cached(it) } }
    var cover by remember { mutableStateOf<File?>(covers.randomOrNull()) }
    var spot by remember { mutableStateOf(Random.nextFloat() to Random.nextFloat()) }
    var shown by remember { mutableStateOf(false) }
    var clock by remember { mutableStateOf(LocalTime.now()) }
    val fade by animateFloatAsState(if (shown) 1f else 0f, tween(1500), label = "saver")
    val screen = remember { Animatable(0f) }
    LaunchedEffect(Unit) { screen.animateTo(1f, tween(2000)) }

    LaunchedEffect(Unit) {
        while (true) {
            shown = true
            delay(10_500)
            shown = false
            delay(1_500)
            cover = covers.randomOrNull()
            spot = Random.nextFloat() to Random.nextFloat()
            clock = LocalTime.now()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().alpha(screen.value).background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, null) { state.wake() }) {
        val itemWidth = 140.dp
        val itemHeight = 250.dp
        val x = (maxWidth - itemWidth).coerceAtLeast(0.dp) * spot.first
        val y = (maxHeight - itemHeight).coerceAtLeast(0.dp) * spot.second
        val px = with(LocalDensity.current) { IntOffset(x.roundToPx(), y.roundToPx()) }
        Column(Modifier.offset { px }.width(itemWidth).alpha(fade), horizontalAlignment = Alignment.CenterHorizontally) {
            cover?.let {
                AsyncImage(it, null, contentScale = ContentScale.Crop,
                           modifier = Modifier.width(itemWidth).height(210.dp).clip(RoundedCornerShape(10.dp)))
            }
            Text(clock.format(clockFormat), fontSize = 24.sp, color = Color(0xFFB0B0B8), modifier = Modifier.padding(top = 8.dp))
        }
    }
}
