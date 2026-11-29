package com.athathin.gamedeck.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.athathin.gamedeck.data.formatPlaytime
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The library: the phone's own games and (when paired) the PC's. Tabs, search, "now playing", and the covers. */
@Composable
fun LibraryScreen(vm: MainViewModel, onChooseGames: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val shown = vm.shownGames()
    val pcName = vm.pc?.name

    Column(Modifier.fillMaxSize()) {
        // top bar
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
                Text(if (pcName != null) "This phone and $pcName" else "This phone", fontSize = 13.sp, color = Deck.Muted)
            }
            IconButton(onClick = vm::refresh) { Icon(Icons.Filled.Refresh, "Refresh", tint = Deck.Muted) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Deck.Muted) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Choose the phone's games") }, onClick = { menu = false; onChooseGames() })
                    if (pcName != null)
                        DropdownMenuItem(text = { Text("Disconnect from $pcName") }, onClick = { menu = false; vm.disconnect() })
                    else
                        DropdownMenuItem(text = { Text("Connect to a PC") }, onClick = { menu = false; vm.startPairing() })
                }
            }
        }

        // tabs
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (tab in Tab.entries) Chip(tab.name, vm.tab == tab) { vm.showTab(tab) }
        }

        if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Deck.Accent, trackColor = Deck.Background)

        if (vm.tab == Tab.Stats) {
            StatsView(vm)
            return@Column
        }

        OutlinedTextField(
            value = vm.search,
            onValueChange = { vm.search = it },
            placeholder = { Text("Search your games") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Deck.Accent, unfocusedBorderColor = Deck.Raised,
                focusedContainerColor = Deck.Panel, unfocusedContainerColor = Deck.Panel,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        // where the games are (only worth asking once there are two places)
        if (pcName != null) {
            Row(Modifier.padding(start = 16.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (place in Where.entries) Chip(place.label, vm.where == place, small = true) { vm.where = place }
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
                item(span = { GridItemSpan(maxLineSpan) }) { ConnectPcCard(vm) }
            }

            vm.problem?.let { problem ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(problem, color = Deck.Bad, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
                }
            }

            if (shown.isEmpty() && !vm.loading) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        when {
                            vm.search.isNotBlank() -> "No game matches “${vm.search.trim()}”."
                            vm.tab == Tab.Recent -> "Nothing played yet."
                            vm.where == Where.Phone || pcName == null -> "No games found on this phone. Use ⋮ › Choose the phone's games."
                            else -> "No games."
                        },
                        color = Deck.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp),
                    )
                }
            }

            items(shown, key = { it.id }) { game ->
                GameTile(game, vm, subtitle = if (vm.tab == Tab.Recent) ago(game.lastPlayedUtc) else
                    if (game.playtimeSeconds > 0) formatPlaytime(game.playtimeSeconds) else game.source)
            }
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, small: Boolean = false, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text, fontSize = if (small) 12.sp else 14.sp) },
        shape = RoundedCornerShape(50),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = if (small) Deck.Raised else Deck.Accent, selectedLabelColor = Color.White,
            containerColor = Deck.Panel, labelColor = Deck.Muted,
        ),
        border = null,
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
        TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                   contentPadding = PaddingValues(0.dp)) { Text("Allow usage access", color = Deck.Accent) }
    }
}

@Composable
private fun ConnectPcCard(vm: MainViewModel) {
    Card {
        Text("Your PC's games here too", fontWeight = FontWeight.SemiBold, color = Deck.Text)
        Text("Connect to GameDeck on your PC to see its library and start its games from the phone.",
             color = Deck.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        TextButton(onClick = vm::startPairing, contentPadding = PaddingValues(0.dp)) { Text("Connect to a PC", color = Deck.Accent) }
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

    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Deck.AccentSoft)
            .border(1.dp, Deck.Accent, RoundedCornerShape(14.dp))
            .clickable { vm.pcGames.firstOrNull { it.id == now.id }?.let(vm::open) }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(Deck.Good))
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Playing ${now.name}", fontWeight = FontWeight.SemiBold, color = Deck.Text)
            Text("on ${vm.pc?.name ?: "the PC"}, $howLong", fontSize = 13.sp, color = Deck.Muted)
        }
    }
}

@Composable
fun GameTile(game: Game, vm: MainViewModel, subtitle: String) {
    Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable { vm.open(game) }) {
        Box {
            Cover(game, vm)
            // where it is: only worth showing when there are games in both places
            if (vm.pc != null) {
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
 * The cover, over a colored placeholder with the name. A PC game's comes from the PC; a phone game shows its app icon, and
 * the PC looks a real cover up for it while paired (it covers the icon once it has arrived).
 */
@Composable
fun Cover(game: Game, vm: MainViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val api = vm.api
    val images = vm.images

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

        val url = when {
            api == null -> null
            game.onPhone -> api.coverLookupUrl(game.name, game.packageName!!)
            else -> api.coverUrl(game.id)
        }
        if (url != null && images != null) {
            AsyncImage(model = url, imageLoader = images, contentDescription = game.name,
                       contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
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
