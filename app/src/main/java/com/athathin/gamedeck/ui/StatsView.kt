package com.athathin.gamedeck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.athathin.gamedeck.MainViewModel
import com.athathin.gamedeck.data.formatPlaytime

/** The Stats tab: the phone and the PC together. This week, all time, streak, the last 14 days and the most played games. */
@Composable
fun StatsView(vm: MainViewModel) {
    val stats = vm.stats
    if (stats == null) {
        Text("Loading…", color = Deck.Muted, modifier = Modifier.padding(24.dp))
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        vm.problem?.let { Text(it, color = Deck.Bad, fontSize = 13.sp) }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("This week", formatPlaytime(stats.thisWeekSeconds), Modifier.weight(1f))
            Tile("All time", formatPlaytime(stats.totalSeconds), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("Games played", "${stats.gamesPlayed} of ${stats.games}", Modifier.weight(1f))
            Tile("Streak", if (stats.streakDays == 1) "1 day" else "${stats.streakDays} days", Modifier.weight(1f))
        }
        if (vm.pc != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile("On ${vm.pc?.name}", formatPlaytime(stats.pcSeconds), Modifier.weight(1f))
                Tile("On this phone", formatPlaytime(stats.phoneSeconds), Modifier.weight(1f))
            }
        }
        if (!vm.usageAccess) {
            Text("The phone's play time shows once usage access is allowed (Library tab).", color = Deck.Muted, fontSize = 13.sp)
        }

        Card {
            Text("Last 14 days", color = Deck.Muted, fontSize = 13.sp)
            val max = (stats.lastDays.maxOfOrNull { it.seconds } ?: 0).coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(96.dp).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom) {
                for (day in stats.lastDays) {
                    val share = (day.seconds.toFloat() / max).coerceIn(0.03f, 1f)
                    Box(Modifier.weight(1f).fillMaxHeight(share).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        .background(if (day.seconds > 0) Deck.Accent else Deck.Raised))
                }
            }
        }

        if (stats.mostPlayed.isNotEmpty()) {
            Card {
                Text("Most played", color = Deck.Muted, fontSize = 13.sp)
                stats.mostPlayed.forEachIndexed { i, game ->
                    if (i > 0) HorizontalDivider(color = Deck.Raised)
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(game.name, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Spacer(Modifier.padding(horizontal = 6.dp))
                        Text(formatPlaytime(game.seconds), color = Deck.Muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Deck.Panel).padding(16.dp)) {
        Text(label, color = Deck.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = Deck.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Deck.Panel).padding(16.dp)) { content() }
}
