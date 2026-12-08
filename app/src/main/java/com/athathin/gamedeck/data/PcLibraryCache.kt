package com.athathin.gamedeck.data

import android.content.Context
import kotlinx.serialization.encodeToString
import java.io.File
import java.security.MessageDigest

/**
 * Each PC's library as it was last loaded, kept on the phone: the PC's games (and their covers, see [CoverStore]) still show
 * while it is off or away, so you can browse them, see their playtime, and turn the PC on to play one.
 */
class PcLibraryCache(context: Context) {
    private val dir = File(context.filesDir, "pc-libraries").apply { mkdirs() }

    fun load(fingerprint: String): List<Game> =
        runCatching { json.decodeFromString<Library>(file(fingerprint).readText()).games }.getOrDefault(emptyList())

    fun save(fingerprint: String, games: List<Game>): Unit = synchronized(WRITING) {   // (the app and the widgets' worker)
        runCatching {
            val target = file(fingerprint)
            val temp = File(dir, target.name + ".tmp")
            temp.writeText(json.encodeToString(Library(games)))
            temp.renameTo(target)
        }
    }

    private companion object {
        val WRITING = Any()
    }

    fun forget(fingerprint: String) {
        file(fingerprint).delete()
    }

    /** (a fingerprint has characters a file name can't: its own hash names the file) */
    private fun file(fingerprint: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(fingerprint.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.json")
    }
}
