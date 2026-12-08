package com.athathin.gamedeck.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The PC's screenshots as they were looked at, kept in the phone's cache (Android clears it when space is needed), so
 * scrolling back doesn't fetch them again.
 */
class ScreenshotStore(context: Context) {
    private val dir = File(context.cacheDir, "screenshots").apply { mkdirs() }
    private val gate = Semaphore(4)   // a few downloads at a time (the PC answers 16 connections at once)

    /** The picture, small or screen sized; null when it can't be had now. Never throws. */
    suspend fun fetch(id: String, thumbnail: Boolean, api: GameDeckApi?): File? {
        val target = File(dir, id.filter { it.isLetterOrDigit() } + if (thumbnail) ".small.jpg" else ".jpg")
        if (target.length() > 0) return target
        if (api == null) return null

        return withContext(Dispatchers.IO) {
            gate.withPermit {
                if (target.length() > 0) return@withPermit target
                val bytes = runCatching { api.download(api.screenshotUrl(id, thumbnail)) }.getOrNull() ?: return@withPermit null
                runCatching {
                    val temp = File.createTempFile("shot", ".tmp", dir)
                    temp.writeBytes(bytes)
                    temp.renameTo(target)
                }
                target.takeIf { it.length() > 0 }
            }
        }
    }
}
