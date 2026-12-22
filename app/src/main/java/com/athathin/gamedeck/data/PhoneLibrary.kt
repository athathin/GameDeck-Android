package com.athathin.gamedeck.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Process
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** An app that can be opened from the home screen. */
data class PhoneApp(val packageName: String, val name: String, val isGame: Boolean)

/**
 * The phone's own games: found among the installed apps (those Android marks as games, and those built with a game engine),
 * plus the ones the user added, minus the ones they removed. Play time comes from Android's usage statistics (which the
 * user allows once, in Settings › Usage access); the sessions are also kept here, because Android forgets them after a week
 * or so.
 */
class PhoneLibrary(private val context: Context) {
    private val pm = context.packageManager
    private val prefs = context.getSharedPreferences("phone_games", Context.MODE_PRIVATE)
    private val sessionsFile = File(context.filesDir, "sessions.json")

    /** What is kept on the phone: the sessions, the games still in front at the last read, and up to when it was read. */
    @Serializable
    data class Saved(val sessions: List<PlaySession> = emptyList(), val open: Map<String, Long> = emptyMap(), val syncedTo: Long = 0)

    // ---------- which apps are games ----------

    /** Every app on the home screen except GameDeck itself, by name. */
    fun launchableApps(): List<PhoneApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val added = added()
        val removed = removed()

        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
            .map { info ->
                val detected = looksLikeGame(info)
                PhoneApp(info.packageName, info.loadLabel(pm).toString(), (detected || info.packageName in added) && info.packageName !in removed)
            }
            .sortedBy { it.name.lowercase() }
    }

    /**
     * Android's own mark (the developer says it is a game), or a game engine inside the app (Unity, Unreal, Godot, cocos2d,
     * libGDX…): many games never set the mark.
     */
    private fun looksLikeGame(info: ApplicationInfo): Boolean {
        @Suppress("DEPRECATION")
        if (info.category == ApplicationInfo.CATEGORY_GAME || info.flags and ApplicationInfo.FLAG_IS_GAME != 0) return true

        // remembered per app until it is updated (its APK changes): reading every app's file list each time would be slow
        val stamp = "${File(info.sourceDir ?: "").lastModified()}"
        val known = engineCache.getString(info.packageName, null)
        if (known != null && known.substringBefore(':') == stamp) return known.endsWith(":1")

        val engine = nativeLibraries(info).any { lib -> ENGINE_LIBS.any { lib.startsWith(it, ignoreCase = true) } }
        engineCache.edit().putString(info.packageName, "$stamp:${if (engine) 1 else 0}").apply()
        return engine
    }

    private val engineCache = context.getSharedPreferences("engine_check", Context.MODE_PRIVATE)

    /**
     * The names of the app's native libraries. Modern apps keep them inside their APK files (the main one or a split for the
     * phone's processor) instead of unpacking them, so the APKs' file lists are read; the unpacked folder too, for older apps.
     */
    private fun nativeLibraries(info: ApplicationInfo): Set<String> {
        val names = mutableSetOf<String>()
        info.nativeLibraryDir?.let { File(it).list() }?.let { names += it }

        val apks = listOfNotNull(info.sourceDir) + info.splitSourceDirs.orEmpty()
        for (apk in apks) {
            runCatching {
                java.util.zip.ZipFile(apk).use { zip ->
                    for (entry in zip.entries()) {
                        val name = entry.name
                        if (name.startsWith("lib/") && name.endsWith(".so")) names += name.substringAfterLast('/')
                    }
                }
            }
        }
        return names
    }

    fun setGame(packageName: String, isGame: Boolean) {
        val added = added().toMutableSet()
        val removed = removed().toMutableSet()
        if (isGame) { added += packageName; removed -= packageName } else { removed += packageName; added -= packageName }
        prefs.edit().putStringSet("added", added).putStringSet("removed", removed).apply()
    }

    fun added(): Set<String> = prefs.getStringSet("added", emptySet()).orEmpty()
    fun removed(): Set<String> = prefs.getStringSet("removed", emptySet()).orEmpty()

    /** Puts back the games added and removed by hand (from a backup). */
    fun restoreChoices(added: Set<String>, removed: Set<String>) =
        prefs.edit().putStringSet("added", added).putStringSet("removed", removed).apply()

    /** "Scan for games": every app is checked again for a game engine (not only the ones updated since). */
    fun forgetEngineChecks() = engineCache.edit().clear().apply()

    /** Everything logged (for a backup). */
    fun savedSessions(): Saved = load()

    /** Puts back logged sessions from a backup, joined with the ones on the phone (the same session isn't counted twice). */
    fun restoreSessions(from: Saved) = synchronized(gate) {
        val mine = load()
        val known = mine.sessions.map { it.packageName to it.startMillis }.toSet()
        val joined = (mine.sessions + from.sessions.filter { (it.packageName to it.startMillis) !in known }).sortedBy { it.startMillis }
        save(mine.copy(sessions = joined))
    }

    fun launch(packageName: String): Boolean {
        val intent = pm.getLaunchIntentForPackage(packageName) ?: return false
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    // ---------- play time ----------

    /** True once the user allowed GameDeck to read the usage statistics. */
    fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * The phone's games with their play time and last-played date. Play time is the larger of Android's own total (it keeps
     * yearly totals for about two years) and the sessions logged here. Reads Android's latest sessions first. Slow: not on
     * the main thread.
     */
    fun games(): List<Game> {
        val gameApps = launchableApps().filter { it.isGame }
        val packages = gameApps.map { it.packageName }.toSet()
        val access = hasUsageAccess()
        val saved = if (access) sync(packages) else load()

        val totals = if (access) {
            val usage = context.getSystemService(UsageStatsManager::class.java)
            usage.queryAndAggregateUsageStats(0, System.currentTimeMillis())
        } else emptyMap()

        val logged = saved.sessions.groupBy { it.packageName }
        val notes = LeftOffStore(context).all()
        val favorites = PhoneFavorites(context).all()

        return gameApps.map { app ->
            val mine = logged[app.packageName].orEmpty()
            val android = totals[app.packageName]
            val seconds = maxOf((android?.totalTimeInForeground ?: 0) / 1000, mine.sumOf { it.seconds })
            val last = maxOf(android?.lastTimeUsed ?: 0, mine.maxOfOrNull { it.startMillis + it.seconds * 1000 } ?: 0)

            Game(
                id = "android:${app.packageName}",
                name = app.name,
                source = "This phone",
                playtimeSeconds = seconds,
                lastPlayedUtc = if (last > 0 && seconds > 0) Instant.ofEpochMilli(last).toString() else null,
                favorite = app.packageName in favorites,
                leftOff = notes[app.packageName]?.text,
                packageName = app.packageName,
            )
        }
    }

    /** All logged sessions (newest last). */
    fun sessions(): List<PlaySession> = load().sessions

    /** Seconds played per local day, from the logged sessions (a session past midnight is split between the days). */
    fun secondsPerDay(packages: Set<String>? = null): Map<LocalDate, Long> {
        val zone = ZoneId.systemDefault()
        val days = mutableMapOf<LocalDate, Long>()
        for (s in sessions()) {
            if (packages != null && s.packageName !in packages) continue
            var start = Instant.ofEpochMilli(s.startMillis).atZone(zone)
            val end = start.plusSeconds(s.seconds)
            while (start < end) {
                val midnight = start.toLocalDate().plusDays(1).atStartOfDay(zone)
                val sliceEnd = if (end < midnight) end else midnight
                days.merge(start.toLocalDate(), sliceEnd.toEpochSecond() - start.toEpochSecond(), Long::plus)
                start = sliceEnd
            }
        }
        return days
    }

    /** Reads Android's events since the last time and adds the games' finished sessions to the log. */
    fun sync(packages: Set<String>): Saved = synchronized(gate) {
        val saved = load()
        val now = System.currentTimeMillis()
        val from = maxOf(saved.syncedTo, now - 10L * 24 * 3600 * 1000)   // (Android keeps the events about a week)

        val usage = context.getSystemService(UsageStatsManager::class.java)
        val events = usage.queryEvents(from, now)
        val event = UsageEvents.Event()
        val front = mutableListOf<FrontEvent>()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.packageName !in packages) continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> front += FrontEvent(event.packageName, event.timeStamp, true)
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED ->
                    front += FrontEvent(event.packageName, event.timeStamp, false)
            }
        }

        val result = PlaySessions.build(front, saved.open.filterKeys { it in packages })
        val known = saved.sessions.map { it.packageName to it.startMillis }.toSet()
        val fresh = result.sessions.filter { (it.packageName to it.startMillis) !in known }
        val updated = Saved((saved.sessions + fresh).sortedBy { it.startMillis }, result.stillOpen, now)

        save(updated)
        updated
    }

    private fun load(): Saved = synchronized(gate) {
        runCatching { json.decodeFromString<Saved>(sessionsFile.readText()) }.getOrDefault(Saved())
    }

    /** Whole or not at all: a half-written file would read as "no sessions", and the next sync would save that. */
    private fun save(saved: Saved) {
        runCatching {
            val temp = File(sessionsFile.path + ".tmp")
            temp.writeText(json.encodeToString(saved))
            temp.renameTo(sessionsFile)
        }
    }

    companion object {
        /** One for every PhoneLibrary: the app, its widgets and the background work each have their own, on the same file. */
        private val gate = Any()

        /** How the native libraries of game engines are named (the .so files in the app's lib folder). */
        private val ENGINE_LIBS = listOf("libunity", "libil2cpp", "libue4", "libunreal", "libgodot", "libcocos", "libgdx",
                                         "libfmod", "libyoyo", "libdefold", "libgamemaker", "libsolar2d", "libcorona")
    }
}
