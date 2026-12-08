package com.athathin.gamedeck

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.widget.RemoteViews
import com.athathin.gamedeck.data.AppSettings
import com.athathin.gamedeck.data.DaySeconds
import com.athathin.gamedeck.data.WidgetData
import com.athathin.gamedeck.data.formatPlaytime
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** The play stats widget: this week's time, the streak and the last 7 days, the phone's and the PC's together. */
class StatsWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = draw(context)

    companion object {
        fun draw(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, StatsWidget::class.java))
            if (ids.isEmpty()) return

            val stats = WidgetData.load(context).stats(LocalDate.now())
            for (id in ids) {
                val options = manager.getAppWidgetOptions(id)
                val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 180
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 110

                val views = RemoteViews(context.packageName, R.layout.widget_stats)
                views.setTextViewText(R.id.stats_week,
                    if (stats.thisWeekSeconds > 0) formatPlaytime(stats.thisWeekSeconds) else "0 min")
                views.setTextViewText(R.id.stats_streak,
                    if (stats.streakDays > 0) "${stats.streakDays}-day streak" else "No streak yet")
                // (the chart gets what the padding and the two lines above it leave)
                views.setImageViewBitmap(R.id.stats_chart,
                    chart(context, stats.lastDays.takeLast(7), width - 24, (height - 72).coerceAtLeast(34)))
                // (its own request number: the games widget's "open the app" must not take on this one's tab)
                views.setOnClickPendingIntent(R.id.stats, PendingIntent.getActivity(context, 100,
                    Intent(context, MainActivity::class.java)
                        .putExtra(MainActivity.SHOW_STATS, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                manager.updateAppWidget(id, views)
            }
        }

        /** "14m", "1.5h", "12h": short enough to sit over a bar. */
        fun short(seconds: Long): String = when {
            seconds < 3600 -> "${(seconds / 60).coerceAtLeast(1)}m"
            seconds < 36_000 -> "${(seconds / 360.0).roundToInt() / 10.0}h".replace(".0h", "h")
            else -> "${(seconds / 3600.0).roundToInt()}h"
        }

        /** A bar per day, today's in full color; the longest day and today say their time. */
        private fun chart(context: Context, days: List<DaySeconds>, widthDp: Int, heightDp: Int): Bitmap {
            // (at most twice the dp: sharp enough, and small enough to hand to the home screen)
            val scale = context.resources.displayMetrics.density.coerceAtMost(2f)
            val bitmap = Bitmap.createBitmap((widthDp.coerceIn(100, 400) * scale).toInt(), (heightDp.coerceAtMost(200) * scale).toInt(),
                Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10 * scale; textAlign = Paint.Align.CENTER }
            val bar = Paint(Paint.ANTI_ALIAS_FLAG)
            val accent = AppSettings.accent.toInt()

            val slot = bitmap.width / days.size.toFloat()
            val thick = (slot * 0.6f).coerceAtMost(24 * scale)
            val bottom = bitmap.height - 14 * scale          // the day letters under it
            val room = bottom - 13 * scale                   // a time over the tallest bar
            val longest = days.maxOf { it.seconds }.coerceAtLeast(1)

            days.forEachIndexed { i, day ->
                val today = i == days.lastIndex
                val middle = slot * i + slot / 2
                val tall = if (day.seconds > 0) (room * day.seconds / longest).coerceAtLeast(4 * scale) else 2 * scale
                bar.color = when {
                    day.seconds <= 0 -> 0xFF262634.toInt()
                    today -> accent
                    else -> (accent and 0x00FFFFFF) or (0x99 shl 24)
                }
                val round = 3 * scale
                canvas.drawPath(Path().apply {
                    addRoundRect(RectF(middle - thick / 2, bottom - tall, middle + thick / 2, bottom),
                        floatArrayOf(round, round, round, round, 0f, 0f, 0f, 0f), Path.Direction.CW)
                }, bar)

                text.color = if (today) 0xFFF2F2F7.toInt() else 0xFFA0A0B4.toInt()
                if (day.seconds > 0 && (today || day.seconds == longest))
                    canvas.drawText(short(day.seconds), middle, bottom - tall - 3 * scale, text)
                val letter = runCatching { LocalDate.parse(day.date).dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.ENGLISH) }
                canvas.drawText(letter.getOrDefault(""), middle, bitmap.height - 3 * scale, text)
            }
            return bitmap
        }
    }
}
