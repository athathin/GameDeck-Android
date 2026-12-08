package com.athathin.gamedeck.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.athathin.gamedeck.PlayShortcutActivity
import com.athathin.gamedeck.R
import java.io.File
import java.time.Instant

/** The app icon's long-press menu: the PC games played last, each started on its PC with one tap. */
object Shortcuts {
    const val COUNT = 3

    /** The PC games played last, newest first (a game never played isn't listed). */
    fun recent(games: List<Game>, count: Int = COUNT): List<Game> =
        games.filter { !it.onPhone && it.pc != null }
            .mapNotNull { game -> game.lastPlayedUtc?.let { runCatching { Instant.parse(it) }.getOrNull() }?.let { game to it } }
            .sortedByDescending { it.second }
            .take(count)
            .map { it.first }

    /** One entry: the game, the longer text (with its PC's name when there are several) and its cover (null: the app's icon). */
    class Entry(val game: Game, val longLabel: String, val cover: File?)

    fun publish(context: Context, entries: List<Entry>) {
        val shortcuts = entries.mapIndexed { rank, entry ->
            ShortcutInfoCompat.Builder(context, entry.game.key)
                .setShortLabel(entry.game.name)
                .setLongLabel(entry.longLabel)
                .setIcon(entry.cover?.let(::coverIcon) ?: IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                .setRank(rank)
                .setIntent(Intent(context, PlayShortcutActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    .putExtra(PlayShortcutActivity.PC, entry.game.pc)
                    .putExtra(PlayShortcutActivity.GAME, entry.game.id))
                .build()
        }
        // (a launcher without shortcuts, or Android limiting how often they change: nothing to do about it)
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts) }
    }

    /** The middle of the cover as a square (Android cuts it to the launcher's icon shape). */
    private fun coverIcon(file: File): IconCompat? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val options = BitmapFactory.Options().apply { inSampleSize = maxOf(1, minOf(bounds.outWidth, bounds.outHeight) / SIZE) }
        val cover = BitmapFactory.decodeFile(file.path, options) ?: return null

        val side = minOf(cover.width, cover.height)
        val left = (cover.width - side) / 2
        val top = (cover.height - side) / 2
        val square = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        Canvas(square).drawBitmap(cover, Rect(left, top, left + side, top + side), Rect(0, 0, SIZE, SIZE), Paint(Paint.FILTER_BITMAP_FLAG))
        return IconCompat.createWithAdaptiveBitmap(square)
    }

    private const val SIZE = 324
}
