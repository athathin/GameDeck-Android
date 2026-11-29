package com.athathin.gamedeck.data

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.hardware.input.InputManager
import android.net.Uri
import android.os.Build
import android.view.InputDevice
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

/**
 * What GameDeck does while it isn't on screen, through Android's WorkManager (it runs these even after the phone restarts):
 * the break reminder, the weekly recap, the controller battery warning and the daily backup in a folder.
 */
object Background {
    /** Starts the regular checks (kept when already scheduled). Called at every start of the app. */
    fun schedule(context: Context) {
        val work = WorkManager.getInstance(context)
        work.enqueueUniquePeriodicWork("recap", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RecapWorker>(6, TimeUnit.HOURS).build())
        work.enqueueUniquePeriodicWork("battery", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<BatteryWorker>(15, TimeUnit.MINUTES).build())
        work.enqueueUniquePeriodicWork("backup", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<BackupWorker>(12, TimeUnit.HOURS).build())
    }

    /** A phone game was started from GameDeck: the break reminder looks again after the chosen time (if it is on). */
    fun gameStarted(context: Context, packageName: String, name: String) {
        val minutes = AppSettings.breakMinutes
        val work = WorkManager.getInstance(context)
        if (minutes <= 0) {
            work.cancelUniqueWork("break")
            return
        }
        work.enqueueUniqueWork("break", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BreakWorker>()
                .setInitialDelay(minutes.toLong(), TimeUnit.MINUTES)
                .setInputData(workDataOf("package" to packageName, "name" to name, "start" to System.currentTimeMillis(), "count" to 1))
                .build())
    }

    /** The Monday of the week [date] is in. */
    fun mondayOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}

/**
 * The break reminder: still in the same session of the game started from GameDeck (it stayed in front, short trips away
 * aside)? Then "You've been playing … for 2 h", and the next look after the same time again.
 */
class BreakWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        AppSettings.init(applicationContext)
        val minutes = AppSettings.breakMinutes
        val pkg = inputData.getString("package") ?: return Result.success()
        val name = inputData.getString("name") ?: pkg
        val start = inputData.getLong("start", 0)
        val count = inputData.getInt("count", 1)
        if (minutes <= 0) return Result.success()

        // Android's front / not-front events of the game since it was started
        val usage = applicationContext.getSystemService(UsageStatsManager::class.java)
        val events = usage.queryEvents(start - 60_000, System.currentTimeMillis())
        val event = UsageEvents.Event()
        val front = mutableListOf<FrontEvent>()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.packageName != pkg) continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> front += FrontEvent(pkg, event.timeStamp, true)
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> front += FrontEvent(pkg, event.timeStamp, false)
            }
        }
        val sessionStart = PlaySessions.build(front).stillOpen[pkg] ?: return Result.success()   // closed: the session is over
        if (sessionStart > start + 120_000) return Result.success()                                // a later session, not this one

        Notices.show(applicationContext, Notices.Kind.Break, Notices.ID_BREAK,
            "Time for a break?", "You've been playing $name for ${formatPlaytime(count.toLong() * minutes * 60)}.")

        WorkManager.getInstance(applicationContext).enqueueUniqueWork("break", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BreakWorker>()
                .setInitialDelay(minutes.toLong(), TimeUnit.MINUTES)
                .setInputData(workDataOf("package" to pkg, "name" to name, "start" to start, "count" to count + 1))
                .build())
        return Result.success()
    }
}

/** The weekly recap: from Monday on, once, the week before (the phone's play, and the connected PC's when it answers). */
class RecapWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        AppSettings.init(applicationContext)
        if (!AppSettings.weeklyRecap) return Result.success()

        val lastWeek = Background.mondayOf(LocalDate.now()).minusDays(7)
        if (AppSettings.lastRecapWeek == lastWeek.toString()) return Result.success()

        val recap = runCatching { buildRecap(applicationContext, lastWeek) }.getOrNull()
        if (recap != null) Notices.show(applicationContext, Notices.Kind.Recap, Notices.ID_RECAP, recap.headline, recap.text)
        AppSettings.lastRecapWeek = lastWeek.toString()   // (a week without play is skipped, like on the PC)
        return Result.success()
    }

    companion object {
        /** The recap of the week starting [monday]: the phone's sessions, plus the connected PC's week when it can be reached. */
        suspend fun buildRecap(context: Context, monday: LocalDate): Recap? {
            val phone = PhoneLibrary(context)
            val apps = phone.launchableApps().filter { it.isGame }
            val names = apps.associate { it.packageName to it.name }
            if (phone.hasUsageAccess()) phone.sync(names.keys)

            val days = phone.secondsPerDay(names.keys).toMutableMap()
            val games = mutableMapOf<String, Long>()
            val end = monday.plusDays(7)
            for (s in phone.sessions()) {
                val day = java.time.Instant.ofEpochMilli(s.startMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                if (s.packageName in names && day >= monday && day < end)
                    games.merge(names.getValue(s.packageName), s.seconds, Long::plus)
            }

            PcStore(context).active()?.let { pc ->
                runCatching { GameDeckApi(pc).week(monday.toString()) }.getOrNull()?.let { week ->
                    for (d in week.days) runCatching { LocalDate.parse(d.date) }.getOrNull()?.let { days.merge(it, d.seconds, Long::plus) }
                    for (t in week.top) games.merge(t.name, t.seconds, Long::plus)
                }
            }
            return WeeklyRecap.build(monday, days, games)
        }
    }
}

/** A connected controller's battery (Android 12 and later know it): a notice at 15% and at 5%. */
class BatteryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        AppSettings.init(applicationContext)
        if (!AppSettings.lowBattery || Build.VERSION.SDK_INT < 31) return Result.success()

        val prefs = applicationContext.getSharedPreferences("battery", Context.MODE_PRIVATE)
        val input = applicationContext.getSystemService(InputManager::class.java)

        for (id in input.inputDeviceIds) {
            val device = input.getInputDevice(id) ?: continue
            if (device.sources and (InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK) == 0) continue
            val battery = device.batteryState
            if (!battery.isPresent || battery.capacity.isNaN()) continue

            val percent = (battery.capacity * 100).toInt()
            val key = device.descriptor
            val (warn, warnedAt) = WeeklyRecap.Battery.decide(percent, prefs.getInt(key, WeeklyRecap.Battery.NONE))
            prefs.edit().putInt(key, warnedAt).apply()

            if (warn)
                Notices.show(applicationContext, Notices.Kind.Battery, Notices.ID_BATTERY, "Controller battery low",
                    "${device.name}: $percent% left. " + if (percent <= 5) "Charge it now, or it will turn off soon." else "Time to charge it soon.")
        }
        return Result.success()
    }
}

/** The daily backup in the folder the user chose (Settings › System): one file a day, the last 7 kept. */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        AppSettings.init(applicationContext)
        val folder = AppSettings.backupFolder ?: return Result.success()
        return if (Backup.saveDaily(applicationContext, Uri.parse(folder))) Result.success() else Result.retry()
    }
}

/** (DocumentFile is only used here and in Backup.) */
internal fun folderOf(context: Context, tree: Uri): DocumentFile? = DocumentFile.fromTreeUri(context, tree)
