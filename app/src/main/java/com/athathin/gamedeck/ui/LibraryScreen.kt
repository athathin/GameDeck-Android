package com.athathin.gamedeck.ui

import android.content.Intent
import android.provider.Settings
import com.athathin.gamedeck.Sort
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import com.athathin.gamedeck.data.SavedPc
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.athathin.gamedeck.MainViewModel
import com.athathin.gamedeck.R
import com.athathin.gamedeck.Tab
import com.athathin.gamedeck.Where
import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.UsageAccess
import com.athathin.gamedeck.data.formatPlaytime
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The library: the phone's own games and (when paired) the PC's. Tabs, search, "now playing", and the covers. */
@Composable
fun LibraryScreen(vm: MainViewModel, onChooseGames: () -> Unit, onBigPicture: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val shown = vm.shownGames()
    val pcName = vm.pcName

    Column(Modifier.fillMaxSize()) {
        // top bar
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
                Text(if (pcName != null) "This phone and $pcName" else "This phone", fontSize = 13.sp, color = Deck.Muted)
            }
            IconButton(onClick = onBigPicture) { Icon(Icons.Filled.SportsEsports, "Big Picture", tint = Deck.Muted) }
            IconButton(onClick = vm::refresh) { Icon(Icons.Filled.Refresh, "Refresh", tint = Deck.Muted) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Deck.Muted) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Choose the phone's games") }, onClick = { menu = false; onChooseGames() })
                    val connected = vm.pc
                    if (connected != null) {
                        val name = vm.label(connected)
                        if (connected.fingerprint !in vm.awayPcs) {
                            DropdownMenuItem(text = { Text("Put $name to sleep") }, onClick = {
                                menu = false
                                vm.ask("Put $name to sleep?", vm.countdownNote(name), "Sleep") { vm.power("sleep") }
                            })
                            DropdownMenuItem(text = { Text("Turn off $name") }, onClick = {
                                menu = false
                                vm.ask("Turn off $name?", "After a 60-second countdown (Cancel on the PC stops it), its programs are asked to " +
                                       "close normally and the PC turns off.", "Turn off") { vm.power("shutdown") }
                            })
                        }
                        DropdownMenuItem(text = { Text("Disconnect from $name") }, onClick = { menu = false; vm.disconnect() })
                        DropdownMenuItem(text = { Text("Remove $name", color = Deck.Bad) }, onClick = { menu = false; vm.removingPc = connected })
                    } else {
                        for (saved in vm.savedPcs)
                            DropdownMenuItem(text = { Text("Connect to ${vm.label(saved)}") }, onClick = { menu = false; vm.connectTo(saved) })
                    }
                    // the PCs that are off (and said where they can be woken)
                    for (saved in vm.savedPcs) if (vm.canTurnOn(saved))
                        DropdownMenuItem(text = { Text("Turn on ${vm.label(saved)}") }, onClick = { menu = false; vm.wake(saved) })
                    DropdownMenuItem(text = { Text("Pair a new PC") }, onClick = { menu = false; vm.startPairing() })
                }
            }
        }

        // tabs
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (tab in Tab.entries) {
                if (tab == Tab.Settings) Chip("", vm.tab == tab, icon = Icons.Filled.Settings, description = "Settings") { vm.showTab(tab) }
                else Chip(tab.name, vm.tab == tab) { vm.showTab(tab) }
            }
        }

        if (vm.loading && vm.tab != Tab.Settings) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Deck.Accent, trackColor = Deck.Background)

        when (vm.tab) {
            Tab.Stats -> { StatsView(vm); return@Column }
            Tab.Media -> { MediaView(vm); return@Column }
            Tab.Settings -> { SettingsView(vm, onChooseGames, onBigPicture); return@Column }
            else -> {}
        }

        SearchBox(vm.search, onChange = { vm.search = it })
        var sorting by remember { mutableStateOf(false) }
        if (sorting) FilterSheet(vm, onDismiss = { sorting = false })

        // where the games are: everything, one of your PCs (tapping another one switches to it), or this phone; only worth
        // asking once a PC is paired
        if (vm.savedPcs.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(Where.All.label, vm.where == Where.All, small = true) { vm.where = Where.All }
                for (saved in vm.savedPcs) {
                    val shown = vm.where == Where.Pc && vm.pc?.fingerprint == saved.fingerprint
                    Chip(vm.label(saved), shown, small = true) { vm.showPc(saved) }
                }
                Chip(Where.Phone.label, vm.where == Where.Phone, small = true) { vm.where = Where.Phone }
            }
        }

        // filters: favorites (the heart), and the statuses some game has (a PC game's); only when there is something to filter
        val statuses = vm.statusesInUse()
        if (vm.games.isNotEmpty() || vm.filtering) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Sort & filter", vm.sort != Sort.Name || vm.onlySource != null || vm.onlyGenre != null || vm.minRating > 0, small = true,
                     leading = Icons.Filled.Tune) { sorting = true }
                Chip("Favorites", vm.onlyFavorites, small = true, leading = Icons.Filled.Favorite) { vm.onlyFavorites = !vm.onlyFavorites }
                for (status in statuses)
                    Chip(status, vm.onlyStatus == status, small = true) { vm.onlyStatus = if (vm.onlyStatus == status) null else status }
            }
        }

        // above the grid, not in it: a grid keeps its place on the first game, so a banner arriving after the games would be
        // put above what is on screen, out of sight
        if (vm.nowPlaying.playing) {
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { NowPlayingBanner(vm) }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 104.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // a grid keeps its place on the first item on screen: this empty one, always first, keeps it at the top when the
            // PC's games arrive (sorted in above the phone's) or a card comes or goes
            item(key = "top", span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(0.dp)) }

            if (!vm.usageAccess) {
                item(span = { GridItemSpan(maxLineSpan) }) { UsageAccessCard() }
            }
            if (pcName == null && vm.where != Where.Phone) {
                item(span = { GridItemSpan(maxLineSpan) }) { ConnectPcCard(vm, onRemove = { vm.removingPc = it }) }
            }

            vm.problem?.let { problem ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(problem, color = Deck.Bad, textAlign = TextAlign.Center)
                        // it's off: turn it on from here (it said where, the last time it was on)
                        val away = vm.pc?.takeIf { vm.canTurnOn(it) && vm.waking == null }
                        if (away != null) TextButton(onClick = { vm.wake(away) }) { Text("Turn on ${vm.label(away)}", color = Deck.Accent) }
                    }
                }
            }
            // turning a PC on, and what just happened (closed, going to sleep...)
            listOfNotNull(vm.wakeMessage, vm.notice).forEach { line ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(line, color = Deck.Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
                }
            }

            if (shown.isEmpty() && !vm.loading) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        when {
                            vm.search.isNotBlank() -> "No game matches “${vm.search.trim()}”."
                            vm.filtering -> "No game matches these filters."
                            vm.tab == Tab.Recent -> "Nothing played yet."
                            vm.where == Where.Phone || pcName == null -> "No games found on this phone. Use ⋮ › Choose the phone's games."
                            else -> "No games."
                        },
                        color = Deck.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp),
                    )
                }
            }

            // (with several PCs, a PC game says which PC it is on: the same game can be on two)
            val manyPcs = vm.savedPcs.size > 1
            items(shown, key = { it.key }) { game ->
                val detail = if (vm.tab == Tab.Recent) ago(game.lastPlayedUtc) else
                    if (game.playtimeSeconds > 0) formatPlaytime(game.playtimeSeconds) else game.source
                val where = if (manyPcs && !game.onPhone) vm.pcOf(game)?.let(vm::label) else null
                GameTile(game, vm, subtitle = listOfNotNull(where, detail.takeIf { it.isNotEmpty() }).joinToString(" · "))
            }
        }
    }
}

/**
 * The search box: its fill, its border and its clipping are one and the same rounded shape (Material's outlined field draws
 * its fill and its outline separately, and their corners didn't quite meet).
 */
@Composable
private fun SearchBox(value: String, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)

    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = Deck.Text, fontSize = 16.sp),
        cursorBrush = SolidColor(Deck.Accent),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).onFocusChanged { focused = it.isFocused },
        decorationBox = { field ->
            Row(
                Modifier.fillMaxWidth().clip(shape).background(Deck.Panel)
                    .border(if (focused) 2.dp else 1.dp, if (focused) Deck.Accent else Deck.Raised, shape)
                    .padding(start = 14.dp, end = 4.dp).height(52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = Deck.Muted)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text("Search your games", color = Deck.Dim, fontSize = 16.sp)
                    field()
                }
                if (value.isNotEmpty()) {
                    IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Close, "Clear", tint = Deck.Muted) }
                }
            }
        },
    )
}

@Composable
internal fun Chip(text: String, selected: Boolean, small: Boolean = false, icon: ImageVector? = null, description: String? = null,
                 leading: ImageVector? = null, onClick: () -> Unit) {
    val selectedText = if (small) Deck.Text else Color.White
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            if (icon != null) Icon(icon, description, modifier = Modifier.size(20.dp), tint = if (selected) selectedText else Deck.Muted)
            else Text(text, fontSize = if (small) 12.sp else 14.sp)
        },
        leadingIcon = leading?.let { { Icon(it, null, modifier = Modifier.size(16.dp), tint = if (selected) Deck.Accent else Deck.Muted) } },
        shape = RoundedCornerShape(50),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = if (small) Deck.Raised else Deck.Accent, selectedLabelColor = selectedText,
            containerColor = Deck.Panel, labelColor = Deck.Muted,
        ),
        border = null,
    )
}

/** "Remove ATHATHIN?": from the menu, the "Your PC's games" card or Settings › PCs. */
@Composable
fun RemovePcDialog(vm: MainViewModel) {
    val target = vm.removingPc ?: return
    AlertDialog(
        onDismissRequest = { vm.removingPc = null },
        title = { Text("Remove ${vm.label(target)}?") },
        text = {
            Text("This phone forgets ${vm.label(target)}, and GameDeck on ${vm.label(target)} removes this phone. " +
                 "To see its games again, you'll pair with a new QR code.\n\n" +
                 "To only stop for now, use Disconnect: the PC stays saved.")
        },
        confirmButton = { TextButton(onClick = { vm.removePc(target); vm.removingPc = null }) { Text("Remove", color = Deck.Bad) } },
        dismissButton = { TextButton(onClick = { vm.removingPc = null }) { Text("Cancel", color = Deck.Muted) } },
        containerColor = Deck.Panel, titleContentColor = Deck.Text, textContentColor = Deck.Muted,
    )
}

/** Play time needs Android's usage statistics, which only the user can allow (Settings › Usage access). */
@Composable
private fun UsageAccessCard() {
    val context = LocalContext.current
    Card {
        Text("See how long you play", fontWeight = FontWeight.SemiBold, color = Deck.Text)
        Text("Allow usage access for GameDeck, and the play time of the phone's games shows here, like on the PC. " +
             "It stays on this phone.", color = Deck.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        TextButton(onClick = { UsageAccess.open(context) },
                   contentPadding = PaddingValues(0.dp)) { Text("Allow usage access", color = Deck.Accent) }
        if (UsageAccess.mayBeRestricted) {
            Text(UsageAccess.RestrictedHelp, color = Deck.Muted, fontSize = 12.sp)
            TextButton(onClick = { UsageAccess.openAppInfo(context) },
                       contentPadding = PaddingValues(0.dp)) { Text("Open App info", color = Deck.Accent) }
        }
    }
}

/** No PC connected: the saved ones (Connect, or remove), or pairing a new one. */
@Composable
private fun ConnectPcCard(vm: MainViewModel, onRemove: (SavedPc) -> Unit) {
    Card {
        Text("Your PC's games here too", fontWeight = FontWeight.SemiBold, color = Deck.Text)
        Text(
            if (vm.savedPcs.isEmpty()) "Connect to GameDeck on your PC to see its library and start its games from the phone."
            else "Connect to a PC you paired before, or pair a new one.",
            color = Deck.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp),
        )
        for (saved in vm.savedPcs) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Computer, null, tint = Deck.Muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(vm.label(saved), color = Deck.Text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = { vm.connectTo(saved) }) { Text("Connect", color = Deck.Accent) }
                TextButton(onClick = { onRemove(saved) }) { Text("Remove", color = Deck.Muted) }
            }
        }
        TextButton(onClick = vm::startPairing, contentPadding = PaddingValues(0.dp)) {
            Text(if (vm.savedPcs.isEmpty()) "Connect to a PC" else "Pair a new PC", color = Deck.Accent)
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Deck.Panel).padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
        content()
    }
}

@Composable
private fun NowPlayingBanner(vm: MainViewModel) {
    val now = vm.nowPlaying
    val since = now.sinceUtc?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val seconds = since?.let { Duration.between(it, Instant.now()).seconds } ?: 0
    val howLong = if (seconds < 60) "just started" else "for ${formatPlaytime(seconds)}"

    val pcName = vm.pcName ?: "the PC"
    val game = now.name ?: "the game"

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Deck.AccentSoft)
            .border(1.dp, Deck.Accent, RoundedCornerShape(14.dp))
            .clickable { vm.pcGames.firstOrNull { it.id == now.id }?.let(vm::open) }
            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Deck.Good))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Playing $game", fontWeight = FontWeight.SemiBold, color = Deck.Text)
                Text("on $pcName, $howLong", fontSize = 13.sp, color = Deck.Muted)
            }
            // close it from the couch: asked the normal way first (it may want to save)
            if (vm.closingGame) Text("Closing…", fontSize = 13.sp, color = Deck.Muted, modifier = Modifier.padding(end = 10.dp))
            else TextButton(onClick = {
                vm.ask("Close $game?", "It's asked to close the normal way on $pcName, like with its window's X: it may ask to save first.",
                       "Close") { vm.closeGame() }
            }) { Text("Close", color = Deck.Accent) }
        }
        if (vm.closeStuck) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 22.dp)) {
                Text("Still running: it may be asking to save on $pcName.", fontSize = 13.sp, color = Deck.Muted, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    vm.ask("Close $game anyway?", "Its programs on $pcName are ended: anything not saved is lost.", "Close anyway") {
                        vm.closeGame(force = true)
                    }
                }) { Text("Close anyway", color = Deck.Bad) }
            }
        }
    }
}

/** The question before closing a game, sleep or shutdown ("Turn off ATHATHIN?"). */
@Composable
fun ConfirmDialog(vm: MainViewModel) {
    val question = vm.confirm ?: return
    AlertDialog(
        onDismissRequest = { vm.confirm = null },
        title = { Text(question.title) },
        text = { Text(question.text) },
        confirmButton = { TextButton(onClick = { vm.confirm = null; question.run() }) { Text(question.action, color = Deck.Bad) } },
        dismissButton = { TextButton(onClick = { vm.confirm = null }) { Text("Cancel", color = Deck.Muted) } },
        containerColor = Deck.Panel, titleContentColor = Deck.Text, textContentColor = Deck.Muted,
    )
}

@Composable
fun GameTile(game: Game, vm: MainViewModel, subtitle: String) {
    Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable { vm.open(game) }) {
        Box {
            Cover(game, vm)
            // where it is: only worth showing when there are games in both places
            if (vm.savedPcs.isNotEmpty()) {
                Icon(
                    if (game.onPhone) Icons.Filled.PhoneAndroid else Icons.Filled.Computer,
                    contentDescription = if (game.onPhone) "On this phone" else "On the PC",
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape)
                        .background(Color(0x99000000)).padding(4.dp).size(14.dp),
                )
            }
        }
        Text(game.name, fontSize = 13.sp, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
             modifier = Modifier.padding(top = 6.dp))
        Text(subtitle, fontSize = 12.sp, color = Deck.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The cover, over a colored placeholder with the name (and a phone game's app icon). Covers are kept on the phone once found
 * (CoverStore), so they show with or without a PC; one not found yet is looked for when the tile appears.
 */
@Composable
fun Cover(game: Game, vm: MainViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // (a PC game's cover comes from its own PC; a phone game's from the connected PC, which looks it up)
    val api = if (game.onPhone) vm.api else vm.apiFor(game)
    var file by remember(game.key) { mutableStateOf(vm.covers.cached(game)) }
    LaunchedEffect(game.key, api) {
        if (file == null) file = vm.covers.fetch(game, api)
    }

    Box(
        modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(placeholder(game.name)),
        contentAlignment = Alignment.BottomStart,
    ) {
        if (game.onPhone) {
            val icon = remember(game.packageName) {
                runCatching { context.packageManager.getApplicationIcon(game.packageName!!) }.getOrNull()
            }
            if (icon != null) {
                AsyncImage(model = icon, contentDescription = null,
                           modifier = Modifier.align(Alignment.Center).padding(bottom = 24.dp).fillMaxWidth(0.55f).aspectRatio(1f))
            }
        }
        Text(game.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 2,
             overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))

        file?.let {
            AsyncImage(model = it, contentDescription = game.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** The same colors as the PC's placeholder tiles (the hue comes from the name). */
private fun placeholder(name: String): Brush {
    var hash = 17
    for (c in name) hash = hash * 31 + c.code
    val hue = Math.floorMod(hash, 360).toFloat()
    return Brush.linearGradient(listOf(Color.hsv(hue, 0.45f, 0.45f), Color.hsv((hue + 30) % 360, 0.55f, 0.22f)))
}

private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy")

/** "just now", "25 min ago", "3 h ago", or the date. */
fun ago(iso: String?): String {
    val time = iso?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return ""
    val minutes = Duration.between(time, Instant.now()).toMinutes()
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 1440 -> "${minutes / 60} h ago"
        else -> dateFormat.format(time.atZone(ZoneId.systemDefault()))
    }
}
