package com.athathin.gamedeck.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.athathin.gamedeck.MainViewModel
import com.athathin.gamedeck.data.PhoneApp

/**
 * "Choose the phone's games": every app on the phone, the ones GameDeck counts as games ticked. GameDeck finds most games on
 * its own (Android's mark, or a game engine inside); here the user adds the ones it missed and removes the ones that aren't.
 */
@Composable
fun ChooseGamesScreen(vm: MainViewModel, onBack: () -> Unit) {
    var apps by remember { mutableStateOf<List<PhoneApp>?>(null) }
    LaunchedEffect(Unit) { apps = vm.phoneApps().sortedWith(compareByDescending<PhoneApp> { it.isGame }.thenBy { it.name.lowercase() }) }
    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Deck.Text) }
            Column {
                Text("The phone's games", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
                Text("Tick the apps that are games", fontSize = 13.sp, color = Deck.Muted)
            }
        }

        val list = apps
        if (list == null) {
            Text("Reading the apps…", color = Deck.Muted, modifier = Modifier.padding(24.dp))
            return@Column
        }

        LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.packageName }) { app ->
                var checked by remember(app.packageName) { mutableStateOf(app.isGame) }
                val icon = remember(app.packageName) { runCatching { context.packageManager.getApplicationIcon(app.packageName) }.getOrNull() }

                Row(
                    Modifier.fillMaxWidth().clickable {
                        checked = !checked
                        vm.setPhoneGame(app.packageName, checked)
                    }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(model = icon, contentDescription = null, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(app.name, color = Deck.Text, modifier = Modifier.weight(1f))
                    Checkbox(checked = checked, onCheckedChange = null,
                             colors = CheckboxDefaults.colors(checkedColor = Deck.Accent, uncheckedColor = Deck.Muted))
                }
            }
        }
    }
}
