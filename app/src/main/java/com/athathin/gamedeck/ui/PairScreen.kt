package com.athathin.gamedeck.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Not paired yet: scan the QR code shown by GameDeck on the PC (or paste its link). */
@Composable
fun PairScreen(
    busy: Boolean,
    error: String?,
    onScan: () -> Unit,
    onPaste: (String?) -> Unit,
    onCancel: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.SportsEsports, contentDescription = null, tint = Deck.Accent, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(16.dp))
        Text("Connect to your PC", fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
        Spacer(Modifier.height(12.dp))
        Text(
            "On the PC, open GameDeck › Settings › Remote, turn it on and click \"Pair the app\". Then scan the QR code it shows.",
            color = Deck.Muted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp),
        )
        Spacer(Modifier.height(28.dp))

        if (busy) {
            CircularProgressIndicator(color = Deck.Accent)
            Spacer(Modifier.height(12.dp))
            Text("Connecting…", color = Deck.Muted)
        } else {
            Button(onClick = onScan, modifier = Modifier.widthIn(min = 240.dp).height(52.dp)) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                Spacer(Modifier.size(10.dp))
                Text("Scan the QR code", fontSize = 16.sp)
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { onPaste(clipboard.getText()?.text) }) {
                Text("Paste a pairing link instead", color = Deck.Muted)
            }
            TextButton(onClick = onCancel) {
                Text("Not now", color = Deck.Muted)
            }
        }

        if (error != null) {
            Spacer(Modifier.height(16.dp))
            Text(error, color = Deck.Bad, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp))
        }

        Spacer(Modifier.height(32.dp))
        Text(
            "The connection is encrypted, and the app will only talk to the PC whose code you scanned.",
            color = Deck.Dim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp),
        )
    }
}
