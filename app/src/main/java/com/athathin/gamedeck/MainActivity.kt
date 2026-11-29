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
import androidx.compose.ui.Modifier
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
                Box(Modifier.fillMaxSize().background(Deck.Background).safeDrawingPadding()) {
                    if (vm.pc == null) {
                        PairScreen(busy = vm.pairing, error = vm.pairError, onScan = ::scan, onPaste = vm::pairWith)
                    } else {
                        LibraryScreen(vm)
                        vm.openGame?.let { game ->
                            BackHandler(onBack = vm::close)
                            GameSheet(game, vm)
                        }
                    }
                }
            }
        }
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
