package com.athathin.gamedeck.data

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

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        launchNotice = prefs.getBoolean("launchNotice", true)
        askLeftOff = prefs.getBoolean("askLeftOff", true)
        weeklyRecap = prefs.getBoolean("weeklyRecap", true)
        breakMinutes = prefs.getInt("breakMinutes", 0).takeIf { it in BreakChoices } ?: 0
        theme = runCatching { ThemeChoice.valueOf(prefs.getString("theme", "Dark")!!) }.getOrDefault(ThemeChoice.Dark)
        accent = prefs.getLong("accent", Accents[0].second)
        lowBattery = prefs.getBoolean("lowBattery", true)
        backupFolder = prefs.getString("backupFolder", null)
    }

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
    }
}
