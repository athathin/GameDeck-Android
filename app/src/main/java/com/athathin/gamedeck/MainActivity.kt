package com.athathin.gamedeck

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import com.athathin.gamedeck.data.Notices
import com.athathin.gamedeck.ui.LeftOffDialog
import com.athathin.gamedeck.ui.RemovePcDialog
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

                // the status bar's icons: light on the dark theme, dark on the light one
                val dark = Deck.dark
                LaunchedEffect(dark) {
                    val bars = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                               else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                }

                // a notice is about to be needed (a setting turned on, a game started): Android 13+ asks the user, once
                val askNotices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                LaunchedEffect(vm.wantsNoticePermission) {
                    if (!vm.wantsNoticePermission) return@LaunchedEffect
                    vm.wantsNoticePermission = false
                    if (Build.VERSION.SDK_INT >= 33 && !Notices.allowed(this@MainActivity))
                        askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
                }

                LeftOffDialog(vm)
                RemovePcDialog(vm)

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
