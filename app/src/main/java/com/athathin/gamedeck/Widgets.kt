package com.athathin.gamedeck

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.athathin.gamedeck.data.CoverStore
import com.athathin.gamedeck.data.GameDeckApi
import com.athathin.gamedeck.data.PcLibraryCache
import com.athathin.gamedeck.data.PcStore
import com.athathin.gamedeck.data.PhoneLibrary
import com.athathin.gamedeck.data.Shortcuts
import com.athathin.gamedeck.data.Stats
import com.athathin.gamedeck.data.WidgetData

/** The home screen widgets: drawn from what is kept on the phone, so they show with the PC off too. */
object Widgets {
    /** Redraws the ones on the home screen. */
    fun draw(context: Context) {
        PlayWidget.draw(context)
        StatsWidget.draw(context)
    }

    /** Draws at once, then once more with what the PCs say now. */
    fun refresh(context: Context) {
        draw(context)
        WorkManager.getInstance(context)
            .enqueueUniqueWork("widget", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<WidgetWorker>().build())
    }
}

/** While the app is closed: asks the PCs that answer for their games and stats, reads the phone's play, and redraws. */
class WidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val store = PcStore(context)
        val cache = PcLibraryCache(context)
        val covers = CoverStore(context)
        var pcStats: Stats? = null

        for (pc in store.all()) {
            val api = GameDeckApi(pc)
            val games = runCatching { api.library() }.getOrNull()?.map { it.copy(pc = pc.fingerprint) } ?: continue
            cache.save(pc.fingerprint, games)
            Shortcuts.recent(games, PlayWidget.MOST).forEach { covers.fetch(it, api) }
            if (pc.fingerprint == store.active()?.fingerprint) pcStats = runCatching { api.stats() }.getOrNull()
        }

        val phoneDays = runCatching {
            val phone = PhoneLibrary(context)
            val games = phone.launchableApps().filter { it.isGame }.map { it.packageName }.toSet()
            if (phone.hasUsageAccess()) phone.sync(games)
            phone.secondsPerDay(games)
        }.getOrNull()

        WidgetData.save(context, phoneDays, pcStats, noPc = store.all().isEmpty())
        Widgets.draw(context)
        return Result.success()
    }
}
