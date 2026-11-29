package com.athathin.gamedeck.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** "Where I left off" in a phone game: a short note, and when it was written. */
@Serializable
data class LeftOffNote(val text: String, val millis: Long)

/**
 * The phone games' "where I left off" notes (shown on the game's page), and the game last started from GameDeck, so that
 * coming back after a real session (10 minutes or more) can ask where the player left off, like the PC does when a game closes.
 */
class LeftOffStore(context: Context) {
    private val prefs = context.getSharedPreferences("left_off", Context.MODE_PRIVATE)

    fun all(): Map<String, LeftOffNote> = prefs.getString("notes", null)
        ?.let { runCatching { json.decodeFromString<Map<String, LeftOffNote>>(it) }.getOrNull() }.orEmpty()

    fun note(packageName: String): LeftOffNote? = all()[packageName]

    /** Saves (or, with blank text, removes) the note of a game. */
    fun set(packageName: String, text: String?) {
        val notes = all().toMutableMap()
        if (text.isNullOrBlank()) notes.remove(packageName) else notes[packageName] = LeftOffNote(text.trim().take(200), System.currentTimeMillis())
        replaceAll(notes)
    }

    fun replaceAll(notes: Map<String, LeftOffNote>) = prefs.edit().putString("notes", json.encodeToString(notes)).apply()

    /** A phone game was started from GameDeck now. */
    fun started(packageName: String) = prefs.edit().putString("started", packageName).putLong("startedAt", System.currentTimeMillis()).apply()

    /** The game last started from GameDeck and when, or null (asked about already, or none). */
    fun lastStarted(): Pair<String, Long>? {
        val pkg = prefs.getString("started", null) ?: return null
        return pkg to prefs.getLong("startedAt", 0)
    }

    fun clearStarted() = prefs.edit().remove("started").remove("startedAt").apply()

    companion object {
        /** Sessions this long or longer are worth asking about (the PC's limit). */
        const val ASK_AFTER_SECONDS = 600L
    }
}
