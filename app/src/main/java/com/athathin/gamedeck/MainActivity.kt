package com.athathin.gamedeck

import android.annotation.SuppressLint
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.content.pm.ActivityInfo
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import com.athathin.gamedeck.bigpicture.BigPictureScreen
import com.athathin.gamedeck.bigpicture.Controllers
import com.athathin.gamedeck.data.AppSettings
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import com.athathin.gamedeck.data.Notices
import com.athathin.gamedeck.ui.LeftOffDialog
import com.athathin.gamedeck.ui.ConfirmDialog
import com.athathin.gamedeck.ui.RemovePcDialog
import com.athathin.gamedeck.updates.UpdateColors
import com.athathin.gamedeck.updates.Updates
import com.athathin.gamedeck.updates.UpdatesHost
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

    companion object {
        /** The stats widget was tapped: open on the Stats tab. */
        const val SHOW_STATS = "showStats"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // updates like every Deck app (Settings › System › Updates); GameDeck Beta never updates itself
        Updates.init(this, "GameDeck", BuildConfig.SELF_UPDATE) {
            UpdateColors(Deck.Background, Deck.Panel, Deck.Raised, Deck.Text, Deck.Muted, Deck.Accent)
        }
        enableEdgeToEdge()
        // Big Picture gives the whole window the focus: Android would grey all of it over with its focus highlight
        window.decorView.defaultFocusHighlightEnabled = false
        if (savedInstanceState == null) handleLink(intent)

        // Big Picture's way out (Power › Exit Big Picture, or Back), and Power › Close GameDeck
        vm.bigPicture.onLeave = vm::closeBigPicture
        vm.bigPicture.onQuit = { vm.closeBigPicture(); finishAndRemoveTask() }

        // what Big Picture's settings need from the activity: pairing (the QR scanner) and the backups (Android's file pickers)
        vm.bigPicture.onScanQr = ::scan
        vm.bigPicture.onExportBackup = { exportBackup.launch("GameDeck-phone-backup-${java.time.LocalDate.now()}.json") }
        vm.bigPicture.onImportBackup = { importBackup.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }
        vm.bigPicture.onChooseBackupFolder = { backupFolder.launch(null) }

        // opened with a controller already connected (once per start, so leaving Big Picture sticks)
        if (savedInstanceState == null && AppSettings.bpOnController && Controllers.connected(this).isNotEmpty()) vm.openBigPicture()
        if (savedInstanceState == null) showAsked(intent)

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

                // Big Picture: sideways, full screen, the screen kept on (its own screen saver guards against burn-in)
                LaunchedEffect(vm.bigPictureOpen) { bigPictureWindow(vm.bigPictureOpen) }
                if (vm.bigPictureOpen) {
                    BigPictureScreen(vm.bigPicture)
                    return@GameDeckTheme
                }

                LeftOffDialog(vm)
                RemovePcDialog(vm)
                ConfirmDialog(vm)
                UpdatesHost()   // the release notes (not over Big Picture: they wait until it's closed)

                Box(Modifier.fillMaxSize().background(Deck.Background).safeDrawingPadding()) {
                    when {
                        vm.showPairing -> {
                            BackHandler(onBack = vm::cancelPairing)
                            PairScreen(busy = vm.pairing, error = vm.pairError, onScan = ::scan, onPaste = vm::pairWith,
                                       onCancel = vm::cancelPairing)
                        }
                        choosing && vm.openGame == null -> {
                            BackHandler { choosing = false }
                            ChooseGamesScreen(vm, onBack = { choosing = false })
                        }
                        else -> {
                            LibraryScreen(vm, onChooseGames = { choosing = true }, onBigPicture = vm::openBigPicture)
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
        PlayShortcutActivity.take()?.let { (pc, game) -> vm.playShortcut(pc, game) }
        if (vm.bigPictureOpen) { vm.bigPicture.wake(); vm.bigPicture.refreshControllers() }   // (back in front: no screen saver, the idle time starts again)
    }

    override fun onPause() {
        super.onPause()
        vm.bigPicture.input.reset()   // (a stick held while a game opens must not keep moving the selection)
    }

    // ---------- Big Picture and the controllers ----------

    private val controllerListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) {
            val device = InputDevice.getDevice(deviceId) ?: return
            if (!Controllers.isController(device)) return
            if (AppSettings.bpOnController && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) vm.openBigPicture()
            vm.bigPicture.refreshControllers()
        }
        override fun onInputDeviceRemoved(deviceId: Int) = vm.bigPicture.refreshControllers()
        override fun onInputDeviceChanged(deviceId: Int) = vm.bigPicture.refreshControllers()
    }

    override fun onStart() {
        super.onStart()
        getSystemService(InputManager::class.java).registerInputDeviceListener(controllerListener, null)
    }

    override fun onStop() {
        super.onStop()
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(controllerListener)
    }

    // (lint wrongly reads the override of Activity.dispatchKeyEvent as a call of androidx's restricted helper of the same name)
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (vm.bigPictureOpen) {
            if (vm.bigPicture.onKeyboardKey(event) || vm.bigPicture.input.onKey(event)) return true
        } else if (event.keyCode == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (event.action == KeyEvent.ACTION_UP) vm.openBigPicture()   // a controller's Home button opens Big Picture, like on the PC
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * After a touch Android is in "touch mode", and the first D-pad press only takes it out of it (that press never reaches the
     * app). In Big Picture the screen leaves touch mode itself right after each touch, so no press of the controller is lost.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val handled = super.dispatchTouchEvent(event)
        if (vm.bigPictureOpen && (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL))
            window.decorView.post(::leaveTouchMode)
        return handled
    }

    private fun leaveTouchMode() {
        if (vm.bigPictureOpen && window.decorView.isInTouchMode) window.decorView.requestFocusFromTouch()
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (vm.bigPictureOpen && vm.bigPicture.input.onMotion(event)) return true
        return super.dispatchGenericMotionEvent(event)
    }

    /** Big Picture's window: held sideways, without the system bars, the screen kept on. Back to normal when it closes. */
    private fun bigPictureWindow(open: Boolean) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        if (open) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            // Big Picture draws its own selection: the views inside never take Android's focus (and its focus rings)
            (window.decorView as ViewGroup).descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            window.decorView.isFocusableInTouchMode = true
            window.decorView.post(::leaveTouchMode)
        } else {
            (window.decorView as ViewGroup).descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
            window.decorView.isFocusableInTouchMode = false
            window.decorView.clearFocus()
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            bars.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            vm.bigPicture.input.reset()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
        showAsked(intent)
    }

    private fun showAsked(intent: Intent?) {
        if (intent?.getBooleanExtra(SHOW_STATS, false) != true) return
        vm.closeBigPicture()
        vm.close()
        vm.showTab(Tab.Stats)
    }

    /** Opened from a pairing link (gamedeck://pair?...), e.g. a QR code read by the phone's camera app. */
    private fun handleLink(intent: Intent?) {
        val link = intent?.data?.takeIf { it.scheme == "gamedeck" } ?: return
        vm.pairWith(link.toString(), showScreen = !vm.bigPictureOpen)
    }

    // Android's file pickers for the backups, for Big Picture's settings (the Settings tab has its own)
    private val exportBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(vm::exportBackup) }
    private val importBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importBackup) }
    private val backupFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(vm::chooseBackupFolder) }

    /** Google Play services' QR scanner: no camera permission needed, the scanning happens in its own screen. */
    private fun scan() {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(this, options).startScan()
            .addOnSuccessListener { code -> vm.pairWith(code.rawValue, showScreen = !vm.bigPictureOpen) }   // (Big Picture shows it itself)
            .addOnFailureListener { vm.scannerUnavailable() }
    }
}
