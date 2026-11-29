package com.athathin.gamedeck.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.athathin.gamedeck.BuildConfig
import com.athathin.gamedeck.MainViewModel

/** "A new GameDeck is ready": offered once a day when the app opens and GitHub has a newer version (Install / Later). */
@Composable
fun UpdateDialog(vm: MainViewModel) {
    val release = vm.updateOffer ?: return

    AlertDialog(
        onDismissRequest = vm::laterUpdate,
        title = { Text("GameDeck ${release.version} is ready") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text("You have ${BuildConfig.VERSION_NAME}. Android asks you to confirm the update; your settings and paired PCs stay.")
                if (release.notes.isNotBlank())
                    Text(release.notes, color = Deck.Text, modifier = Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = { TextButton(onClick = { vm.installUpdate(release) }) { Text("Install", color = Deck.Accent) } },
        dismissButton = { TextButton(onClick = vm::laterUpdate) { Text("Later", color = Deck.Muted) } },
        containerColor = Deck.Panel, titleContentColor = Deck.Text, textContentColor = Deck.Muted,
    )
}
