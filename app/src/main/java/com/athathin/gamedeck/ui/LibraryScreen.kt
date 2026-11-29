package com.athathin.gamedeck.ui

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
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import androidx.compose.ui.res.stringResource
import com.athathin.gamedeck.MainViewModel
import com.athathin.gamedeck.R
import com.athathin.gamedeck.Tab
import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.formatPlaytime
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The library from the PC: tabs, search, "now playing", and the covers. */
@Composable
fun LibraryScreen(vm: MainViewModel) {
    var menu by remember { mutableStateOf(false) }
    val shown = vm.shownGames()

    Column(Modifier.fillMaxSize()) {
        // top bar
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
                Text("on ${vm.pc?.name ?: "your PC"}", fontSize = 13.sp, color = Deck.Muted)
            }
            IconButton(onClick = vm::refresh) { Icon(Icons.Filled.Refresh, "Refresh", tint = Deck.Muted) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Deck.Muted) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Disconnect from ${vm.pc?.name ?: "the PC"}") }, onClick = { menu = false; vm.disconnect() })
                }
            }
        }

        // tabs
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (tab in Tab.entries) {
                FilterChip(
                    selected = vm.tab == tab,
                    onClick = { vm.showTab(tab) },
                    label = { Text(tab.name) },
                    shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Deck.Accent, selectedLabelColor = Color.White,
                        containerColor = Deck.Panel, labelColor = Deck.Muted,
                    ),
                    border = null,
                )
            }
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
            vm.problem?.let { problem ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(problem, color = Deck.Bad, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
                }
            }

            if (shown.isEmpty() && !vm.loading && vm.problem == null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        when {
                            vm.search.isNotBlank() -> "No game matches “${vm.search.trim()}”."
                            vm.tab == Tab.Recent -> "Nothing played yet."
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
private fun NowPlayingBanner(vm: MainViewModel) {
    val now = vm.nowPlaying
    val since = now.sinceUtc?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val seconds = since?.let { Duration.between(it, Instant.now()).seconds } ?: 0
    val howLong = if (seconds < 60) "just started" else "for ${formatPlaytime(seconds)}"

    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Deck.AccentSoft)
            .border(1.dp, Deck.Accent, RoundedCornerShape(14.dp))
            .clickable { vm.games.firstOrNull { it.id == now.id }?.let(vm::open) }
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
        Cover(game, vm.api?.coverUrl(game.id), vm.images)
        Text(game.name, fontSize = 13.sp, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
             modifier = Modifier.padding(top = 6.dp))
        Text(subtitle, fontSize = 12.sp, color = Deck.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The cover from the PC, over a colored placeholder with the name (shown while it loads, or when there is none). */
@Composable
fun Cover(game: Game, url: String?, images: ImageLoader?, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(placeholder(game.name)),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(game.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.padding(8.dp))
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
