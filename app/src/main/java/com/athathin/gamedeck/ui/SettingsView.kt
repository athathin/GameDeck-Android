package com.athathin.gamedeck.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import com.athathin.gamedeck.data.SavedPc
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.athathin.gamedeck.BuildConfig
import com.athathin.gamedeck.MainViewModel
import com.athathin.gamedeck.UpdateState
import com.athathin.gamedeck.bigpicture.NavSound
import com.athathin.gamedeck.bigpicture.NavSounds
import com.athathin.gamedeck.data.AppSettings
import com.athathin.gamedeck.data.Backup
import com.athathin.gamedeck.data.Notices
import com.athathin.gamedeck.data.ThemeChoice
import com.athathin.gamedeck.data.UsageAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate

private data class Section(val name: String, val icon: ImageVector, val summary: String)

private val sections = listOf(
    Section("General", Icons.Filled.Settings, "Notifications, where you left off, weekly recap, breaks"),
    Section("Library", Icons.AutoMirrored.Filled.LibraryBooks, "Find the phone's games, play time"),
    Section("Appearance", Icons.Filled.Brush, "Theme, accent color, Big Picture's size and screen saver"),
    Section("Sound", Icons.AutoMirrored.Filled.VolumeUp, "Big Picture's sounds"),
    Section("Controller", Icons.Filled.SportsEsports, "Big Picture, buttons, battery warning"),
    Section("PCs", Icons.Filled.Computer, "Your paired PCs"),
    Section("System", Icons.Filled.SettingsSuggest, "Updates, backup, uninstall"),
    Section("Support", Icons.Filled.Favorite, "Donate"),
)

/** The Settings tab: the sections (like the left column on the PC), each opening its own page. */
@Composable
fun SettingsView(vm: MainViewModel, onChooseGames: () -> Unit, onBigPicture: () -> Unit) {
    val open = vm.settingsSection
    if (open == null) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (section in sections) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Deck.Panel)
                        .clickable { vm.settingsSection = section.name }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(section.icon, null, tint = Deck.Accent)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(section.name, color = Deck.Text, fontWeight = FontWeight.SemiBold)
                        Text(section.summary, color = Deck.Muted, fontSize = 13.sp)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Deck.Dim)
                }
            }
        }
        return
    }

    BackHandler { vm.settingsSection = null }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.settingsSection = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Deck.Text) }
            Text(open, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
               verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (open) {
                "General" -> General(vm)
                "Library" -> LibrarySection(vm, onChooseGames)
                "Appearance" -> Appearance()
                "Sound" -> Sound()
                "Controller" -> Controller(onBigPicture)
                "PCs" -> Pcs(vm)
                "System" -> SystemSection(vm)
                "Support" -> Support()
            }
        }
    }
}

// ---------- the sections ----------

@Composable
private fun General(vm: MainViewModel) {
    NoticePermissionCard(vm)
    Heading("Games")
    SwitchCard("Show a notification when a game starts", "A small \"Game on!\" notification when you start one of the phone's games from GameDeck.",
               AppSettings.launchNotice) { AppSettings.setLaunchNotice(it); if (it) vm.wantsNoticePermission = true }
    SwitchCard("Ask where I left off when a game closes",
               "After a session of 10 minutes or more of a game started from GameDeck, when you come back. Your answer shows on the game's page; you can always skip it.",
               AppSettings.askLeftOff, AppSettings::setAskLeftOff)
    SwitchCard("Show a weekly recap",
               "Once a week, a notification with the week before: how long you played, on how many days, and your most played game. The phone's games, and your connected PC's.",
               AppSettings.weeklyRecap) { AppSettings.setWeeklyRecap(it); if (it) vm.wantsNoticePermission = true }
    Card {
        Title("Remind me to take a break")
        Note("A friendly reminder that you have been playing for quite a while")
        Choices(AppSettings.BreakChoices, AppSettings.breakMinutes, label = { m ->
            when { m == 0 -> "Off"; m % 60 == 0 -> "${m / 60} h"; else -> "$m min" }
        }) { AppSettings.setBreakMinutes(it); if (it > 0) vm.wantsNoticePermission = true }
    }
}

/** Notices need Android's permission (Android 13 and later): said here, with the way to allow them. */
@Composable
private fun NoticePermissionCard(vm: MainViewModel) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Notices.allowed(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it || Notices.allowed(context) }
    if (allowed) return

    Card {
        Title("Notifications are off")
        Note("Android doesn't let GameDeck show notifications yet, so the settings below have nothing to show.")
        Button(onClick = {
            if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }, colors = accentButton(), modifier = Modifier.padding(top = 10.dp)) { Text("Allow notifications") }
    }
}

@Composable
private fun LibrarySection(vm: MainViewModel, onChooseGames: () -> Unit) {
    val context = LocalContext.current
    Heading("Games")
    Card {
        Title("Find games")
        Note("Look through the phone's apps for games again, or choose the phone's games yourself.")
        FlowRow2 {
            SmallButton("Scan for games", onClick = vm::scanForGames)
            SmallButton("Add games", onClick = onChooseGames)
        }
        vm.scanMessage?.let { Note(it, Modifier.padding(top = 8.dp)) }
    }
    Heading("Play time")
    Card {
        Title(if (vm.usageAccess) "Usage access is allowed" else "Usage access is off")
        Note(if (vm.usageAccess) "GameDeck reads how long each of the phone's games was played (it stays on this phone)."
             else "Allow it, and the play time of the phone's games shows, like on the PC. It stays on this phone.")
        SmallButton(if (vm.usageAccess) "Open usage access" else "Allow usage access", Modifier.padding(top = 10.dp)) {
            UsageAccess.open(context)
        }
        if (!vm.usageAccess && UsageAccess.mayBeRestricted) {
            Note(UsageAccess.RestrictedHelp, Modifier.padding(top = 10.dp))
            SmallButton("Open App info", Modifier.padding(top = 8.dp)) { UsageAccess.openAppInfo(context) }
        }
    }
}

@Composable
private fun Appearance() {
    Heading("Colors")
    Card {
        Title("Theme")
        Choices(ThemeChoice.entries, AppSettings.theme, label = { it.label }, onPick = AppSettings::setTheme)
    }
    Card {
        Title("Accent color")
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((name, argb) in AppSettings.Accents) {
                val chosen = argb == AppSettings.accent
                Box(
                    Modifier.size(36.dp).clip(CircleShape)
                        .border(2.dp, if (chosen) Deck.Text else Color.Transparent, CircleShape)
                        .padding(4.dp).clip(CircleShape).background(Color(argb))
                        .selectable(selected = chosen, role = Role.RadioButton, onClick = { AppSettings.setAccent(argb) })
                        .semantics { contentDescription = name }
                ) {}
            }
        }
    }
    Heading("Big Picture")
    Card {
        Title("Size")
        Note("Bigger is easier to read from further away.")
        Choices(AppSettings.Scales.map { it.first }, AppSettings.bpScale,
                label = { s -> AppSettings.Scales.first { it.first == s }.second }, onPick = AppSettings::setBpScale)
    }
    Card {
        Title("Screen saver")
        Note("Fades to black with your covers moving around, against burn-in. Any button wakes it.")
        Choices(AppSettings.ScreenSaverChoices, AppSettings.screenSaverMinutes,
                label = { if (it == 0) "Off" else "$it min" }, onPick = AppSettings::setScreenSaverMinutes)
    }
}

@Composable
private fun Sound() {
    Heading("Big Picture")
    SwitchCard("Sounds", "Moving, selecting, going back, starting a game.", AppSettings.navSounds) {
        AppSettings.setNavSounds(it)
        if (it) NavSounds.play(NavSound.Select)
    }
    if (AppSettings.navSounds) {
        Card {
            Title("Volume")
            Choices(AppSettings.SoundVolumes, AppSettings.soundVolume, label = { "${(it * 100).toInt()}%" }) {
                AppSettings.setSoundVolume(it)
                NavSounds.play(NavSound.Move)
            }
        }
    }
}

@Composable
private fun Controller(onBigPicture: () -> Unit) {
    Heading("Big Picture")
    Card {
        Title("Big Picture mode")
        Note("The library full screen with large tiles, made for a controller. Like on the PC.")
        SmallButton("Open Big Picture", Modifier.padding(top = 10.dp), onClick = onBigPicture)
    }
    SwitchCard("Open Big Picture when a controller connects", "Also when GameDeck opens with a controller connected. The controller's Home button opens it too.",
               AppSettings.bpOnController, AppSettings::setBpOnController)
    SwitchCard("Confirm with B, go back with A", "The Nintendo arrangement, on any controller.",
               AppSettings.swapConfirmBack, AppSettings::setSwapConfirmBack)
    Heading("Battery")
    if (Build.VERSION.SDK_INT >= 31) {
        SwitchCard("Warn when the controller's battery is low",
                   "A notification at 15% and at 5%, also during games, for a controller connected to the phone that reports its battery " +
                   "(most Bluetooth controllers do). Checked every 15 minutes.",
                   AppSettings.lowBattery, AppSettings::setLowBattery)
    } else {
        Card { Note("This phone's Android is too old to tell a controller's battery (Android 12 or later is needed).") }
    }
}

@Composable
private fun Pcs(vm: MainViewModel) {
    Heading("Your PCs")
    if (vm.savedPcs.isEmpty()) {
        Card { Note("None yet. Pair GameDeck on your PC to see its games here and start them from the phone.") }
    }
    var renaming by remember { mutableStateOf<SavedPc?>(null) }
    for (saved in vm.savedPcs) {
        val connected = saved.fingerprint == vm.pc?.fingerprint
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Computer, null, tint = if (connected) Deck.Accent else Deck.Muted)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Title(vm.label(saved))
                    val away = saved.fingerprint in vm.awayPcs
                    val state = when {
                        away && vm.canWake(saved) -> "Off or away: it can be turned on from here"
                        away -> "Off or away"
                        connected -> "Connected"
                        else -> "Saved"
                    }
                    Note(if (saved.nickname != null) "$state · on the PC: ${saved.name}" else state)
                }
            }
            FlowRow2 {
                if (connected) SmallButton("Disconnect", onClick = vm::disconnect) else SmallButton("Connect") { vm.connectTo(saved) }
                if (saved.fingerprint in vm.awayPcs && vm.canWake(saved) && vm.waking == null) SmallButton("Turn on") { vm.wake(saved) }
                SmallButton("Rename") { renaming = saved }
                SmallButton("Remove device", danger = true) { vm.removingPc = saved }
            }
            if (vm.waking == saved.fingerprint || (vm.wakeMessage != null && vm.waking == null && saved.fingerprint in vm.awayPcs))
                vm.wakeMessage?.let { Note(it, Modifier.padding(top = 8.dp)) }
        }
    }
    renaming?.let { target -> RenamePcDialog(target, onDone = { name -> vm.renamePc(target, name); renaming = null },
                                            onCancel = { renaming = null }) }
    SmallButton("Pair a new PC", Modifier.padding(top = 4.dp), onClick = vm::startPairing)
    Note("Every paired PC's games are in the library, also while it is off (as they were the last time). Connect picks the PC " +
         "whose Now Playing and stats show. Turn on wakes a PC that is off: its network card must allow Wake-on-LAN, and " +
         "GameDeck must start with Windows. Remove device forgets it here, and GameDeck on the PC removes this phone.",
         Modifier.padding(start = 4.dp, top = 8.dp))
}

/** "Rename ATHATHIN": a name of its own for a PC on this phone (two PCs can have the same name); empty = the PC's own name. */
@Composable
private fun RenamePcDialog(pc: SavedPc, onDone: (String) -> Unit, onCancel: () -> Unit) {
    // (the whole name selected and the keyboard up: typing replaces it)
    var text by remember { mutableStateOf(TextFieldValue(pc.shownName, TextRange(0, pc.shownName.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Rename ${pc.shownName}") },
        text = {
            Column {
                Text("The name it goes by on this phone. Leave it empty for the PC's own name (${pc.name}).", fontSize = 13.sp)
                OutlinedTextField(text, { text = it.copy(text = it.text.take(40)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).focusRequester(focus),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Deck.Text, unfocusedTextColor = Deck.Text,
                        focusedBorderColor = Deck.Accent, unfocusedBorderColor = Deck.Raised, cursorColor = Deck.Accent))
            }
        },
        confirmButton = { TextButton(onClick = { onDone(text.text) }) { Text("Save", color = Deck.Accent) } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel", color = Deck.Muted) } },
        containerColor = Deck.Panel, titleContentColor = Deck.Text, textContentColor = Deck.Muted,
    )
}

@Composable
private fun SystemSection(vm: MainViewModel) {
    val context = LocalContext.current
    val message = vm.backupMessage

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(vm::exportBackup) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importBackup) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(vm::chooseBackupFolder) }

    Heading("Updates")
    Card {
        Title("Version")
        Note(if (BuildConfig.SELF_UPDATE) "You have GameDeck ${BuildConfig.VERSION_NAME}. New versions come from github.com/athathin/GameDeck-Android."
             else "You have GameDeck Beta ${BuildConfig.VERSION_NAME}. The Beta doesn't update itself.")
        if (BuildConfig.SELF_UPDATE) {
            val state = vm.update
            FlowRow2 {
                when (state) {
                    is UpdateState.Available -> SmallButton("Install ${state.release.version}") { vm.installUpdate(state.release) }
                    is UpdateState.NeedsPermission -> SmallButton("Install ${state.release.version}") { vm.installUpdate(state.release) }
                    else -> SmallButton(if (state is UpdateState.Checking) "Checking…" else "Check for updates") { vm.checkForUpdates(manual = true) }
                }
            }
            state.text?.let { Note(it, Modifier.padding(top = 8.dp)) }
        }
    }
    if (BuildConfig.SELF_UPDATE)
        SwitchCard("Look for updates automatically", "Once a day when GameDeck opens; you're asked before anything is installed",
                   AppSettings.autoUpdate, AppSettings::setAutoUpdate)

    Heading("Backup")
    Card {
        Title("Save your data to a file")
        Note("Your settings, the games you added or removed, the play time sessions and your \"where I left off\" notes. Useful when moving to a new phone. Your paired PCs aren't in it: pair them again with their QR code.")
        FlowRow2 {
            SmallButton("Export backup") { export.launch("GameDeck-phone-backup-${LocalDate.now()}.json") }
            SmallButton("Import backup") { import.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }
        }
        message?.let { Note(it, Modifier.padding(top = 8.dp)) }
    }
    Card {
        val chosen = AppSettings.backupFolder
        Title("Save a backup every day in a folder you choose")
        Note(if (chosen == null) "Off. Choose a folder (Google Drive, Documents…), and your data survives a reinstall or a new phone."
             else "On: ${Backup.folderName(context, Uri.parse(chosen)) ?: "the chosen folder"}. The last 7 days are kept; Import backup restores any of them.")
        FlowRow2 {
            SmallButton("Choose folder…") { folder.launch(null) }
            if (chosen != null) SmallButton("Turn off") { AppSettings.setBackupFolder(null) }
        }
    }

    Heading("Uninstall")
    Card {
        Title("Remove GameDeck from this phone")
        Note("Android removes the app and everything it keeps (settings, play sessions, paired PCs). Your games are not touched. Export a backup first to keep your data.")
        SmallButton("Uninstall GameDeck…", Modifier.padding(top = 10.dp), danger = true) {
            context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${context.packageName}")))
        }
    }
}

@Composable
private fun Support() {
    val context = LocalContext.current
    Card {
        Text("Enjoying GameDeck?", color = Deck.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Note("GameDeck is free, with no ads, no account and no tracking. If it makes your gaming a little nicer, a donation helps keep it going: new features, fixes and more launchers.",
             Modifier.padding(top = 6.dp))
        Button(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.paypal.com/paypalme/athathin"))) },
               colors = accentButton(), modifier = Modifier.padding(top = 14.dp)) {
            Icon(Icons.Filled.Favorite, null, modifier = Modifier.size(16.dp))   // (a white heart, like the PC's button: not the emoji)
            Spacer(Modifier.width(8.dp))
            Text("Donate with PayPal", fontWeight = FontWeight.SemiBold)
        }
        Note("Opens paypal.me/athathin in your browser. Any amount is welcome, and thank you!", Modifier.padding(top = 10.dp))
    }
}

// ---------- the pieces (like the PC's setting cards) ----------

@Composable
private fun Heading(text: String) =
    Text(text, color = Deck.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp))

@Composable
private fun Title(text: String) = Text(text, color = Deck.Text, fontSize = 15.sp)

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) = Text(text, color = Deck.Muted, fontSize = 13.sp, modifier = modifier.padding(top = 2.dp))

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Deck.Panel).padding(16.dp)) { content() }
}

@Composable
private fun SwitchCard(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Deck.Panel)
            .selectable(selected = checked, role = Role.Switch, onClick = { onChange(!checked) }).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Title(title)
            Note(note)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White, checkedTrackColor = Deck.Accent,
            uncheckedThumbColor = Deck.Muted, uncheckedTrackColor = Deck.Raised, uncheckedBorderColor = Deck.Raised))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(options: List<T>, chosen: T, label: (T) -> String, onPick: (T) -> Unit) {
    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (option in options) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).selectable(selected = option == chosen, role = Role.RadioButton, onClick = { onPick(option) })
                    .padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = option == chosen, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = Deck.Accent, unselectedColor = Deck.Muted),
                            modifier = Modifier.padding(10.dp))
                Text(label(option), color = Deck.Text)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRow2(content: @Composable () -> Unit) {
    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun SmallButton(text: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = modifier.height(40.dp), shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Deck.Raised, contentColor = if (danger) Deck.Bad else Deck.Text),
    ) { Text(text, fontSize = 14.sp) }
}

@Composable
private fun accentButton() = ButtonDefaults.buttonColors(containerColor = Deck.Accent, contentColor = Color.White)
