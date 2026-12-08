package com.athathin.gamedeck

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.athathin.gamedeck.data.AppSettings
import com.athathin.gamedeck.data.CoverStore
import com.athathin.gamedeck.data.GameDeckApi
import com.athathin.gamedeck.data.PcLibraryCache
import com.athathin.gamedeck.data.PcStore
import com.athathin.gamedeck.data.PhoneLibrary
import com.athathin.gamedeck.data.Shortcuts
import com.athathin.gamedeck.data.WeekPlayed
import com.athathin.gamedeck.data.formatPlaytime
import com.athathin.gamedeck.data.pcLabels
import java.io.File
import java.time.LocalDate

/**
 * The home screen widget: the PC game played last (Play starts it on its PC) and this week's play time, the PC's and the
 * phone's together. It draws only from what is kept on the phone, so it shows with the PC off too.
 */
class PlayWidget : AppWidgetProvider() {
    /** Added, or Android's half-hourly turn: drawn at once, then once more with what the PCs say now. */
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        draw(context)
        WorkManager.getInstance(context)
            .enqueueUniqueWork("widget", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<WidgetWorker>().build())
    }

    companion object {
        /** Redraws the widgets on the home screen, if there are any. */
        fun draw(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayWidget::class.java))
            if (ids.isEmpty()) return

            val pcs = PcStore(context).all()
            val cache = PcLibraryCache(context)
            val game = Shortcuts.recent(pcs.flatMap { cache.load(it.fingerprint) }, 1).firstOrNull()
            val week = WeekPlayed.load(context).seconds(LocalDate.now())

            val views = RemoteViews(context.packageName, R.layout.widget_play)
            views.setTextViewText(R.id.widget_week, "This week: " + if (week > 0) formatPlaytime(week) else "nothing yet")
            views.setOnClickPendingIntent(R.id.widget, PendingIntent.getActivity(context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS))

            if (game == null) {
                views.setTextViewText(R.id.widget_caption, "GameDeck")
                views.setTextViewText(R.id.widget_name, if (pcs.isEmpty()) "Pair your PC" else "No PC game played yet")
                views.setImageViewResource(R.id.widget_cover, R.mipmap.ic_launcher)
                views.setViewVisibility(R.id.widget_play, View.GONE)
            } else {
                views.setTextViewText(R.id.widget_caption, "Continue on ${pcLabels(pcs)[game.pc] ?: "your PC"}")
                views.setTextViewText(R.id.widget_name, game.name)
                val cover = CoverStore(context).cached(game)?.let(::rounded)
                if (cover != null) views.setImageViewBitmap(R.id.widget_cover, cover)
                else views.setImageViewResource(R.id.widget_cover, R.mipmap.ic_launcher)
                views.setViewVisibility(R.id.widget_play, View.VISIBLE)
                views.setInt(R.id.widget_play_circle, "setColorFilter", AppSettings.accent.toInt())
                views.setOnClickPendingIntent(R.id.widget_play, PendingIntent.getActivity(context, 1,
                    Intent(context, PlayShortcutActivity::class.java)
                        .putExtra(PlayShortcutActivity.PC, game.pc)
                        .putExtra(PlayShortcutActivity.GAME, game.id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS))
            }
            manager.updateAppWidget(ids, views)
        }

        /** The cover cut to 2:3 with round corners, small (a widget's pictures travel to the home screen app). */
        private fun rounded(file: File): Bitmap? {
            val cover = BitmapFactory.decodeFile(file.path) ?: return null
            val result = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
            val scale = maxOf(WIDTH.toFloat() / cover.width, HEIGHT.toFloat() / cover.height)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            paint.shader = BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    setScale(scale, scale)
                    postTranslate((WIDTH - cover.width * scale) / 2, (HEIGHT - cover.height * scale) / 2)
                })
            }
            Canvas(result).drawRoundRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), 18f, 18f, paint)
            return result
        }

        private const val WIDTH = 160
        private const val HEIGHT = 240
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    }
}

/** While the app is closed: asks the PCs that answer for their games and this week, reads the phone's play, and redraws. */
class WidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val store = PcStore(context)
        val cache = PcLibraryCache(context)
        val covers = CoverStore(context)
        var pcWeek: Long? = null

        for (pc in store.all()) {
            val api = GameDeckApi(pc)
            val games = runCatching { api.library() }.getOrNull()?.map { it.copy(pc = pc.fingerprint) } ?: continue
            cache.save(pc.fingerprint, games)
            Shortcuts.recent(games, 1).firstOrNull()?.let { covers.fetch(it, api) }
            if (pc.fingerprint == store.active()?.fingerprint) pcWeek = runCatching { api.stats().thisWeekSeconds }.getOrNull()
        }

        val phoneWeek = runCatching {
            val phone = PhoneLibrary(context)
            val games = phone.launchableApps().filter { it.isGame }.map { it.packageName }.toSet()
            if (phone.hasUsageAccess()) phone.sync(games)
            WeekPlayed.ofDays(phone.secondsPerDay(games), LocalDate.now())
        }.getOrNull()

        WeekPlayed.save(context, phoneWeek, pcWeek)
        PlayWidget.draw(context)
        return Result.success()
    }
}
