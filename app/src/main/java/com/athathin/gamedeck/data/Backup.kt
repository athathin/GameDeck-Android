package com.athathin.gamedeck.data

import android.content.Context
import android.net.Uri
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.time.LocalDate

/**
 * Settings › System › Backup: the phone's own data in one file (the settings, the games added or removed by hand, the play
 * sessions and the "where I left off" notes). The paired PCs are left out on purpose: their keys stay on this phone, and a
 * new phone pairs with a new QR code. Export / import go through Android's file picker; the daily copy goes in a folder the
 * user chose once.
 */
object Backup {
    private const val APP = "GameDeck for Android"

    /** Every field written, even the ones with their default value: the file always says what it is. */
    private val backupJson = kotlinx.serialization.json.Json(json) { encodeDefaults = true; prettyPrint = true }

    @Serializable
    data class File(
        val app: String,   // (no default: a JSON file without it isn't a GameDeck backup)
        val version: Int = 1,
        val saved: String = "",
        val settings: Map<String, String> = emptyMap(),
        val addedGames: Set<String> = emptySet(),
        val removedGames: Set<String> = emptySet(),
        val sessions: PhoneLibrary.Saved = PhoneLibrary.Saved(),
        val leftOff: Map<String, LeftOffNote> = emptyMap(),
        val favorites: Set<String> = emptySet(),
    )

    fun build(context: Context): File {
        AppSettings.init(context)
        val phone = PhoneLibrary(context)
        return File(
            app = APP,
            saved = java.time.Instant.now().toString(),
            settings = AppSettings.export(),
            addedGames = phone.added(),
            removedGames = phone.removed(),
            sessions = phone.savedSessions(),
            leftOff = LeftOffStore(context).all(),
            favorites = PhoneFavorites(context).all(),
        )
    }

    /** Writes the backup to a file the user picked. False when it couldn't be written. */
    fun export(context: Context, target: Uri): Boolean = runCatching {
        context.contentResolver.openOutputStream(target, "wt")!!.use { it.write(backupJson.encodeToString(build(context)).toByteArray()) }
    }.isSuccess

    /**
     * Reads a backup the user picked and puts it back: settings and the game choices replace the current ones, sessions and
     * notes are joined with the phone's. Returns how many sessions it held, or null when it isn't a GameDeck backup.
     */
    fun import(context: Context, source: Uri): Int? {
        val file = runCatching {
            context.contentResolver.openInputStream(source)!!.use { backupJson.decodeFromString<File>(it.readBytes().decodeToString()) }
        }.getOrNull()?.takeIf { it.app == APP } ?: return null

        AppSettings.init(context)
        AppSettings.restore(file.settings)
        val phone = PhoneLibrary(context)
        phone.restoreChoices(file.addedGames, file.removedGames)
        phone.restoreSessions(file.sessions)
        val notes = LeftOffStore(context)
        notes.replaceAll(file.leftOff + notes.all())   // (a note written on this phone since wins)
        PhoneFavorites(context).let { it.replaceAll(file.favorites + it.all()) }
        return file.sessions.sessions.size
    }

    /** Today's copy in the chosen folder (once a day), and only the newest 7 kept. False when the folder can't be written. */
    fun saveDaily(context: Context, tree: Uri): Boolean = runCatching {
        val folder = folderOf(context, tree) ?: return false
        val name = "GameDeck-phone-backup-${LocalDate.now()}.json"
        if (folder.findFile(name) == null) {
            val file = folder.createFile("application/json", name) ?: return false
            if (!export(context, file.uri)) return false
        }
        folder.listFiles()
            .filter { it.name?.startsWith("GameDeck-phone-backup-") == true }
            .sortedByDescending { it.name }
            .drop(7)
            .forEach { it.delete() }
        true
    }.getOrDefault(false)

    /** What the folder is called, for Settings ("Documents › Backups"), or null when it can't be read any more. */
    fun folderName(context: Context, tree: Uri): String? = runCatching { folderOf(context, tree)?.name }.getOrNull()
}
