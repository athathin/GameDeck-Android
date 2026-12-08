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
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.athathin.gamedeck.data.AppSettings
import com.athathin.gamedeck.data.CoverStore
import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.GameDeckApi
import com.athathin.gamedeck.data.PcLibraryCache
import com.athathin.gamedeck.data.PcStore
import com.athathin.gamedeck.data.PhoneLibrary
import com.athathin.gamedeck.data.SavedPc
import com.athathin.gamedeck.data.Shortcuts
import com.athathin.gamedeck.data.WeekPlayed
import com.athathin.gamedeck.data.formatPlaytime
import com.athathin.gamedeck.data.pcLabels
import java.io.File
import java.time.LocalDate

/**
 * The home screen widget: the PC games played last (as many as its height holds; Play starts one on its PC) and this week's
 * play time, the PC's and the phone's together. It draws only from what is kept on the phone, so it shows with the PC off too.
 */
class PlayWidget : AppWidgetProvider() {
    /** Added, or Android's half-hourly turn: drawn at once, then once more with what the PCs say now. */
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        draw(context)
        WorkManager.getInstance(context)
            .enqueueUniqueWork("widget", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<WidgetWorker>().build())
    }

    /** Resized: more or fewer games fit. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = draw(context)

    companion object {
        /** The most games a tall widget lists. */
        const val MOST = 5

        /** Redraws the widgets on the home screen, if there are any. */
        fun draw(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayWidget::class.java))
            if (ids.isEmpty()) return

            val pcs = PcStore(context).all()
            val cache = PcLibraryCache(context)
            val games = Shortcuts.recent(pcs.flatMap { cache.load(it.fingerprint) }, MOST)
            val week = WeekPlayed.load(context).seconds(LocalDate.now())
            for (id in ids) {
                val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                manager.updateAppWidget(id, views(context, pcs, games.take(rows(height)), week))
            }
        }

        /** How many games fit in a widget [height] dp tall: under the header, about 54 dp each. */
        fun rows(height: Int): Int = ((height - 40) / 54).coerceIn(1, MOST)

        private fun views(context: Context, pcs: List<SavedPc>, games: List<Game>, week: Long): RemoteViews {
            val labels = pcLabels(pcs)
            val views = RemoteViews(context.packageName, R.layout.widget_play)
            views.setTextViewText(R.id.widget_caption,
                if (games.isEmpty()) "GameDeck" else if (pcs.size == 1) "Continue on ${labels.values.first()}" else "Continue playing")
            views.setTextViewText(R.id.widget_week, if (week > 0) "This week: ${formatPlaytime(week)}" else "No play this week")
            views.setOnClickPendingIntent(R.id.widget, PendingIntent.getActivity(context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS))

            views.setViewVisibility(R.id.widget_empty, if (games.isEmpty()) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_rows, if (games.isEmpty()) View.GONE else View.VISIBLE)
            views.setTextViewText(R.id.widget_empty, if (pcs.isEmpty()) "Pair your PC" else "No PC game played yet")

            views.removeAllViews(R.id.widget_rows)
            games.forEachIndexed { index, game ->
                val row = RemoteViews(context.packageName, R.layout.widget_row)
                row.setTextViewText(R.id.row_name, game.name)
                val playtime = formatPlaytime(game.playtimeSeconds)
                row.setTextViewText(R.id.row_detail, if (pcs.size > 1) "${labels[game.pc]} · $playtime" else playtime)
                val cover = CoverStore(context).cached(game)?.let(::rounded)
                if (cover != null) row.setImageViewBitmap(R.id.row_cover, cover)
                row.setInt(R.id.row_play_circle, "setColorFilter", AppSettings.accent.toInt())
                row.setOnClickPendingIntent(R.id.row_play, PendingIntent.getActivity(context, index + 1,
                    Intent(context, PlayShortcutActivity::class.java)
                        .putExtra(PlayShortcutActivity.PC, game.pc)
                        .putExtra(PlayShortcutActivity.GAME, game.id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS))
                views.addView(R.id.widget_rows, row)
            }
            return views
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
            Canvas(result).drawRoundRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), 12f, 12f, paint)
            return result
        }

        private const val WIDTH = 100
        private const val HEIGHT = 150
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
            Shortcuts.recent(games, PlayWidget.MOST).forEach { covers.fetch(it, api) }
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
