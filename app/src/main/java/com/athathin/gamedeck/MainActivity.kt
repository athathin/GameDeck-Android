package com.athathin.gamedeck

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.athathin.gamedeck.ui.ChooseGamesScreen
import com.athathin.gamedeck.ui.Deck
import com.athathin.gamedeck.ui.GameDeckTheme
import com.athathin.gamedeck.ui.GameSheet
import com.athathin.gamedeck.ui.LibraryScreen
import com.athathin.gamedeck.ui.PairScreen
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleLink(intent)

        setContent {
            GameDeckTheme {
                var choosing by rememberSaveable { mutableStateOf(false) }

                Box(Modifier.fillMaxSize().background(Deck.Background).safeDrawingPadding()) {
                    when {
                        vm.showPairing -> {
                            BackHandler(onBack = vm::cancelPairing)
                            PairScreen(busy = vm.pairing, error = vm.pairError, onScan = ::scan, onPaste = vm::pairWith,
                                       onCancel = vm::cancelPairing)
                        }
                        choosing -> {
                            BackHandler { choosing = false }
                            ChooseGamesScreen(vm, onBack = { choosing = false })
                        }
                        else -> {
                            LibraryScreen(vm, onChooseGames = { choosing = true })
                            vm.openGame?.let { game ->
                                BackHandler(onBack = vm::close)
                                GameSheet(game, vm)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()   // back from a game, or from Android's usage access screen
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** Opened from a pairing link (gamedeck://pair?...), e.g. a QR code read by the phone's camera app. */
    private fun handleLink(intent: Intent?) {
        val link = intent?.data?.takeIf { it.scheme == "gamedeck" } ?: return
        vm.pairWith(link.toString())
    }

    /** Google Play services' QR scanner: no camera permission needed, the scanning happens in its own screen. */
    private fun scan() {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(this, options).startScan()
            .addOnSuccessListener { code -> vm.pairWith(code.rawValue) }
            .addOnFailureListener { vm.scannerUnavailable() }
    }
}
