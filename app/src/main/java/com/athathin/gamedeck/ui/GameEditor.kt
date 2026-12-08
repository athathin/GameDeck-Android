package com.athathin.gamedeck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.athathin.gamedeck.MainViewModel
import com.athathin.gamedeck.data.GameDetails
import com.athathin.gamedeck.data.GameEdit

/** The PC's statuses, as it names them. */
private val STATUSES = listOf("No status", "Playing", "Completed", "Up next", "Dropped")

/**
 * Favorite, stars, status and notes on a PC game's page: changed here, saved in GameDeck on its PC. Only shown once the PC
 * has answered with the game's page.
 */
@Composable
fun GameEditor(details: GameDetails, vm: MainViewModel) {
    val game = details.game
    var statusMenu by remember { mutableStateOf(false) }
    var writing by remember(game.key) { mutableStateOf<String?>(null) }

    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { vm.edit(game, GameEdit(favorite = !game.favorite)) }) {
            Icon(if (game.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                 if (game.favorite) "Remove from favorites" else "Add to favorites",
                 tint = if (game.favorite) Deck.Accent else Deck.Muted)
        }
        for (star in 1..5) {
            val on = star <= game.rating
            // (the rating tapped again: no rating)
            Icon(if (on) Icons.Filled.Star else Icons.Filled.StarBorder, "$star stars", tint = if (on) Deck.Accent else Deck.Muted,
                 modifier = Modifier.clickable { vm.edit(game, GameEdit(rating = if (game.rating == star) 0 else star)) }
                     .padding(2.dp).size(26.dp))
        }
        Spacer(Modifier.weight(1f))
        Box {
            TextButton(onClick = { statusMenu = true }) { Text("${game.status ?: STATUSES[0]}  ▾", maxLines = 1) }
            DropdownMenu(expanded = statusMenu, onDismissRequest = { statusMenu = false }) {
                for (status in STATUSES)
                    DropdownMenuItem(text = { Text(status) }, onClick = { statusMenu = false; vm.edit(game, GameEdit(status = status)) })
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(Deck.Raised)
               .clickable { writing = details.notes.orEmpty() }.padding(12.dp)) {
        Text("Notes", fontSize = 12.sp, color = Deck.Muted)
        Text(details.notes?.takeIf { it.isNotBlank() } ?: "Tap to write a note", fontSize = 14.sp,
             color = if (details.notes.isNullOrBlank()) Deck.Muted else Deck.Text)
    }
    vm.editMessage?.let { Text(it, color = Deck.Bad, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }

    writing?.let { text ->
        AlertDialog(
            onDismissRequest = { writing = null },
            title = { Text(game.name) },
            text = {
                OutlinedTextField(text, { writing = it.take(GameEdit.MAX_NOTES) }, minLines = 4, maxLines = 10,
                                  modifier = Modifier.fillMaxWidth())
            },
            confirmButton = { TextButton(onClick = { writing = null; vm.edit(game, GameEdit(notes = text)) }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { writing = null }) { Text("Cancel") } },
        )
    }
}
