package com.athathin.gamedeck.ui

import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.athathin.gamedeck.MainViewModel
import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.formatPlaytime

/** A game's page, from the bottom: cover, facts, and Play (which starts it on the PC). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GameSheet(game: Game, vm: MainViewModel) {
    val details = vm.details
    val shown = details?.game ?: game

    // live while the page is on screen: changes made on the PC show by themselves (a PC that doesn't answer is asked less)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(game.key) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var answered = true
            while (true) {
                delay(if (answered) 3_000 else 15_000)
                answered = vm.refreshOpenGame()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = vm::close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Deck.Panel,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row {
                Cover(shown, vm, Modifier.width(104.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(shown.name, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val editable = !shown.onPhone && details != null
                        // a favorite shows at once, with the heart (the PC's too)
                        if (shown.favorite) Row(Modifier.clip(RoundedCornerShape(50)).background(Deck.Raised).padding(horizontal = 10.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Favorite, null, tint = Deck.Accent, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Favorite", fontSize = 12.sp, color = Deck.Muted)
                        }
                        val chips = listOfNotNull(
                            shown.source.ifBlank { null },
                            shown.status.takeUnless { editable },
                            if (shown.rating > 0 && !editable) "★".repeat(shown.rating) else null,
                        ) + shown.genres.take(3)
                        for (chip in chips) {
                            Text(chip, fontSize = 12.sp, color = Deck.Muted,
                                 modifier = Modifier.clip(RoundedCornerShape(50)).background(Deck.Raised).padding(horizontal = 10.dp, vertical = 3.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            // a game of a PC that is off: "Turn on … and play" (it is woken, then the game starts)
            val itsPc = vm.pcOf(shown)
            val pcLabel = itsPc?.let(vm::label) ?: "PC"
            Button(onClick = { vm.play(shown) }, enabled = !vm.launching && vm.waking == null, shape = RoundedCornerShape(12.dp),
                   modifier = Modifier.fillMaxWidth().height(54.dp)) {
                Icon(Icons.Filled.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(when {
                    shown.onPhone -> "Play"
                    vm.waking == itsPc?.fingerprint -> "Turning on $pcLabel…"
                    vm.canTurnOn(itsPc) ->"Turn on $pcLabel and play"
                    else -> "Play on $pcLabel"
                }, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            if (!shown.onPhone) for (app in vm.streamApps) {
                OutlinedButton(onClick = { vm.play(shown, app) }, enabled = !vm.launching && vm.waking == null,
                               shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp)) {
                    Text("Stream with ${app.label}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            (vm.wakeMessage?.takeIf { !shown.onPhone } ?: vm.launchMessage)?.let {
                Text(it, color = Deck.Muted, modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                     textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }

            if (!shown.onPhone) details?.let { GameEditor(it, vm) }
            else TextButton(onClick = { vm.togglePhoneFavorite(shown) }, modifier = Modifier.padding(top = 4.dp)) {
                Icon(if (shown.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null,
                     tint = if (shown.favorite) Deck.Accent else Deck.Muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (shown.favorite) "In favorites" else "Add to favorites", color = Deck.Text)
            }

            Spacer(Modifier.height(18.dp))
            val facts = buildList {
                add("Playtime" to formatPlaytime(shown.playtimeSeconds))
                add("Last played" to (shown.lastPlayedUtc?.let(::ago) ?: "Never"))
                shown.achievements?.let { add("Achievements" to it) }
                details?.released?.let { add("Released" to it) }
                details?.developers?.takeIf { it.isNotEmpty() }?.let { add("Developer" to it.joinToString(", ")) }
                details?.history?.takeIf { it.sessions > 0 }?.let {
                    add("Sessions" to it.sessions.toString())
                    add("Longest session" to formatPlaytime(it.longestSeconds))
                }
            }
            for (pair in facts.chunked(2)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    for ((label, value) in pair) {
                        Column(Modifier.weight(1f)) {
                            Text(label, fontSize = 13.sp, color = Deck.Muted)
                            Text(value, color = Deck.Text, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            if (shown.onPhone && details?.recentSessions?.isNotEmpty() == true) {
                Text("Recent sessions", fontSize = 13.sp, color = Deck.Muted, modifier = Modifier.padding(top = 6.dp))
                for (line in details.recentSessions) {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(line.`when`, color = Deck.Text, modifier = Modifier.weight(1f))
                        Text(line.duration, color = Deck.Muted)
                    }
                }
            }

            GameShots(game, vm)

            shown.leftOff?.let { Text("Left off: $it", color = Deck.Muted, modifier = Modifier.padding(top = 6.dp)) }
            details?.description?.let { Text(it, color = Deck.Muted, modifier = Modifier.padding(top = 12.dp)) }
            Spacer(Modifier.height(24.dp))
        }
    }
}
