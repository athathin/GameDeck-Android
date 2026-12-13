package com.athathin.gamedeck.data

import com.athathin.gamedeck.updates.Updates
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeChoice(val label: String) { Dark("Dark"), Light("Light"), System("Follow the phone") }

/**
 * The app's settings (the Settings tab), saved on the phone. The same defaults as GameDeck on the PC. Every value is also
 * Compose state, so screens change the moment a setting does. Call [init] once (the app does, at start).
 */
object AppSettings {
    /** The accent colors to choose from: the PC's (Settings › Appearance), the first is the default. */
    val Accents = listOf(
        "Purple" to 0xFF8037FE, "Blue" to 0xFF2F6FED, "Teal" to 0xFF0E9488, "Green" to 0xFF1E9E57,
        "Orange" to 0xFFE8701A, "Red" to 0xFFD93B3B, "Pink" to 0xFFD63A84,
    )

    /** Break reminder choices, in minutes of one session (0 = off). */
    val BreakChoices = listOf(0, 60, 90, 120, 180)

    /** Big Picture's sizes (Settings › Appearance › Size), like the PC's: Normal, Large, Extra large. */
    val Scales = listOf(1.0f to "Normal", 1.2f to "Large", 1.4f to "Extra large")

    /** Minutes without input before Big Picture's screen saver starts (0 = never), the PC's choices. */
    val ScreenSaverChoices = listOf(0, 5, 10, 20, 30)

    /** The volumes of Big Picture's sounds, the PC's steps. */
    val SoundVolumes = listOf(0.25f, 0.5f, 0.75f, 1f)

    private lateinit var prefs: SharedPreferences
    private lateinit var updatePrefs: SharedPreferences   // (the Updates kit's own)

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        updatePrefs = context.applicationContext.getSharedPreferences("updates", Context.MODE_PRIVATE)
        moveUpdateSettings()
        launchNotice = prefs.getBoolean("launchNotice", true)
        askLeftOff = prefs.getBoolean("askLeftOff", true)
        weeklyRecap = prefs.getBoolean("weeklyRecap", true)
        breakMinutes = prefs.getInt("breakMinutes", 0).takeIf { it in BreakChoices } ?: 0
        theme = runCatching { ThemeChoice.valueOf(prefs.getString("theme", "Dark")!!) }.getOrDefault(ThemeChoice.Dark)
        accent = prefs.getLong("accent", Accents[0].second)
        lowBattery = prefs.getBoolean("lowBattery", true)
        backupFolder = prefs.getString("backupFolder", null)
        bpScale = prefs.getFloat("bpScale", 1f).takeIf { s -> Scales.any { it.first == s } } ?: 1f
        screenSaverMinutes = prefs.getInt("screenSaverMinutes", 10).takeIf { it in ScreenSaverChoices } ?: 10
        navSounds = prefs.getBoolean("navSounds", true)
        soundVolume = prefs.getFloat("soundVolume", 1f).takeIf { it in SoundVolumes } ?: 1f
        swapConfirmBack = prefs.getBoolean("swapConfirmBack", false)
        bpOnController = prefs.getBoolean("bpOnController", true)
    }

    /** "Install updates automatically": kept by the Updates kit (here for the backups, which also run in the background). */
    val autoUpdate: Boolean get() = updatePrefs.getBoolean("auto", true)

    @JvmName("saveAutoUpdate") fun setAutoUpdate(on: Boolean) {
        if (Updates.ready) Updates.changeAuto(on) else updatePrefs.edit().putBoolean("auto", on).apply()
    }

    /**
     * Up to 0.5.0 the update settings were kept here: moved once to the Updates kit's own. A phone that had them was on 0.5.0
     * or older, so the release notes of the new version are shown once after this update.
     */
    private fun moveUpdateSettings() {
        if (!prefs.contains("autoUpdate") && !prefs.contains("lastUpdateCheck")) return
        updatePrefs.edit().apply {
            putBoolean("auto", prefs.getBoolean("autoUpdate", true))
            if (!updatePrefs.contains("seen")) putString("seen", "0.5.0")
        }.apply()
        prefs.edit().remove("autoUpdate").remove("lastUpdateCheck").apply()
    }

    /**
     * This install of the app, for syncing play sessions (sent with every request to a PC): the PCs then know these sessions
     * whichever PC passes them on, and never send them back. Made once (random, nothing about the phone or the user).
     */
    val installId: String
        get() = prefs.getString("installId", null) ?: ("phone-" + java.util.UUID.randomUUID().toString().replace("-", "").take(24))
            .also { prefs.edit().putString("installId", it).apply() }

    // ---------- Big Picture (the controller mode) ----------

    /** How big Big Picture draws everything (one of [Scales]). */
    var bpScale by mutableStateOf(1f)
        private set

    /** Big Picture's screen saver after this many minutes without input (0 = off). */
    var screenSaverMinutes by mutableStateOf(10)
        private set

    /** Big Picture's sounds: moving, selecting, going back, starting a game. */
    var navSounds by mutableStateOf(true)
        private set

    var soundVolume by mutableStateOf(1f)
        private set

    /** Confirm with B, go back with A (the Nintendo arrangement, on any controller). */
    var swapConfirmBack by mutableStateOf(false)
        private set

    /** Big Picture opens by itself when a controller connects while GameDeck is open (or is connected when it opens). */
    var bpOnController by mutableStateOf(true)
        private set

    @JvmName("saveBpScale") fun setBpScale(scale: Float) { bpScale = scale; prefs.edit().putFloat("bpScale", scale).apply() }
    @JvmName("saveScreenSaverMinutes") fun setScreenSaverMinutes(minutes: Int) { screenSaverMinutes = minutes; prefs.edit().putInt("screenSaverMinutes", minutes).apply() }
    @JvmName("saveNavSounds") fun setNavSounds(on: Boolean) { navSounds = on; prefs.edit().putBoolean("navSounds", on).apply() }
    @JvmName("saveSoundVolume") fun setSoundVolume(volume: Float) { soundVolume = volume; prefs.edit().putFloat("soundVolume", volume).apply() }
    @JvmName("saveSwapConfirmBack") fun setSwapConfirmBack(on: Boolean) { swapConfirmBack = on; prefs.edit().putBoolean("swapConfirmBack", on).apply() }
    @JvmName("saveBpOnController") fun setBpOnController(on: Boolean) { bpOnController = on; prefs.edit().putBoolean("bpOnController", on).apply() }

    /** "Game on!": a notice when a game is started from GameDeck. */
    var launchNotice by mutableStateOf(true)
        private set

    /** After a session of 10 minutes or more of a game started from GameDeck, ask where the player left off. */
    var askLeftOff by mutableStateOf(true)
        private set

    /** Once a week, a notice with the week before. */
    var weeklyRecap by mutableStateOf(true)
        private set

    /** A notice after every so many minutes of one session of a game started from GameDeck (0 = off, the default). */
    var breakMinutes by mutableStateOf(0)
        private set

    var theme by mutableStateOf(ThemeChoice.Dark)
        private set

    /** The accent color, as ARGB (one of [Accents]). */
    var accent by mutableStateOf(Accents[0].second)
        private set

    /** A notice when a connected controller's battery runs low (15%, then 5%). */
    var lowBattery by mutableStateOf(true)
        private set

    /** The folder (a document tree the user chose) a backup is saved in every day; null = off. */
    var backupFolder by mutableStateOf<String?>(null)
        private set

    // (saving setters; their JVM names differ from the properties' own private setters)
    @JvmName("saveLaunchNotice") fun setLaunchNotice(on: Boolean) { launchNotice = on; prefs.edit().putBoolean("launchNotice", on).apply() }
    @JvmName("saveAskLeftOff") fun setAskLeftOff(on: Boolean) { askLeftOff = on; prefs.edit().putBoolean("askLeftOff", on).apply() }
    @JvmName("saveWeeklyRecap") fun setWeeklyRecap(on: Boolean) { weeklyRecap = on; prefs.edit().putBoolean("weeklyRecap", on).apply() }
    @JvmName("saveBreakMinutes") fun setBreakMinutes(minutes: Int) { breakMinutes = minutes; prefs.edit().putInt("breakMinutes", minutes).apply() }
    @JvmName("saveTheme") fun setTheme(choice: ThemeChoice) { theme = choice; prefs.edit().putString("theme", choice.name).apply() }
    @JvmName("saveAccent") fun setAccent(argb: Long) { accent = argb; prefs.edit().putLong("accent", argb).apply() }
    @JvmName("saveLowBattery") fun setLowBattery(on: Boolean) { lowBattery = on; prefs.edit().putBoolean("lowBattery", on).apply() }
    @JvmName("saveBackupFolder") fun setBackupFolder(uri: String?) { backupFolder = uri; prefs.edit().putString("backupFolder", uri).apply() }

    // ---------- kept by the background checks ----------

    /** The Monday of the last week whose recap was shown (or skipped), so each week is shown once. */
    var lastRecapWeek: String?
        get() = prefs.getString("lastRecapWeek", null)
        set(value) = prefs.edit().putString("lastRecapWeek", value).apply()

    /** Everything above, for a backup (the background checks' own notes are left out). */
    fun export(): Map<String, String> = mapOf(
        "launchNotice" to launchNotice.toString(), "askLeftOff" to askLeftOff.toString(),
        "weeklyRecap" to weeklyRecap.toString(), "breakMinutes" to breakMinutes.toString(),
        "theme" to theme.name, "accent" to accent.toString(), "lowBattery" to lowBattery.toString(),
        "bpScale" to bpScale.toString(), "screenSaverMinutes" to screenSaverMinutes.toString(),
        "navSounds" to navSounds.toString(), "soundVolume" to soundVolume.toString(),
        "swapConfirmBack" to swapConfirmBack.toString(), "bpOnController" to bpOnController.toString(),
        "autoUpdate" to autoUpdate.toString(),
    )

    /** Puts back what [export] saved (unknown or broken values keep the current setting). */
    fun restore(values: Map<String, String>) {
        values["launchNotice"]?.toBooleanStrictOrNull()?.let(::setLaunchNotice)
        values["askLeftOff"]?.toBooleanStrictOrNull()?.let(::setAskLeftOff)
        values["weeklyRecap"]?.toBooleanStrictOrNull()?.let(::setWeeklyRecap)
        values["breakMinutes"]?.toIntOrNull()?.takeIf { it in BreakChoices }?.let(::setBreakMinutes)
        values["theme"]?.let { runCatching { ThemeChoice.valueOf(it) }.getOrNull() }?.let(::setTheme)
        values["accent"]?.toLongOrNull()?.takeIf { a -> Accents.any { it.second == a } }?.let(::setAccent)
        values["lowBattery"]?.toBooleanStrictOrNull()?.let(::setLowBattery)
        values["bpScale"]?.toFloatOrNull()?.takeIf { s -> Scales.any { it.first == s } }?.let(::setBpScale)
        values["screenSaverMinutes"]?.toIntOrNull()?.takeIf { it in ScreenSaverChoices }?.let(::setScreenSaverMinutes)
        values["navSounds"]?.toBooleanStrictOrNull()?.let(::setNavSounds)
        values["soundVolume"]?.toFloatOrNull()?.takeIf { it in SoundVolumes }?.let(::setSoundVolume)
        values["swapConfirmBack"]?.toBooleanStrictOrNull()?.let(::setSwapConfirmBack)
        values["bpOnController"]?.toBooleanStrictOrNull()?.let(::setBpOnController)
        values["autoUpdate"]?.toBooleanStrictOrNull()?.let(::setAutoUpdate)
    }
}
