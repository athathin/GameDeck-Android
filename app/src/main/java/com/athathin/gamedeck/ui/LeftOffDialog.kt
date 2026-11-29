package com.athathin.gamedeck.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.athathin.gamedeck.MainViewModel

/** "Where did you leave off?" after a session of 10 minutes or more of a phone game started from GameDeck (always skippable). */
@Composable
fun LeftOffDialog(vm: MainViewModel) {
    val game = vm.askLeftOffFor ?: return
    var text by rememberSaveable(game.id) { mutableStateOf(game.leftOff.orEmpty()) }

    AlertDialog(
        onDismissRequest = vm::skipLeftOff,
        title = { Text("Where did you leave off?") },
        text = {
            Column {
                Text("In ${game.name}. A word or two is enough; it shows on the game's page next time.")
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(200) }, singleLine = true,
                    placeholder = { Text("e.g. chapter 3, before the boss") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Deck.Accent, cursorColor = Deck.Accent),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.saveLeftOff(text) }, enabled = text.isNotBlank()) {
                Text("Save", color = if (text.isNotBlank()) Deck.Accent else Deck.Dim)   // (greyed out until something is written)
            }
        },
        dismissButton = { TextButton(onClick = vm::skipLeftOff) { Text("Skip", color = Deck.Muted) } },
        containerColor = Deck.Panel, titleContentColor = Deck.Text, textContentColor = Deck.Muted,
    )
}
