package com.athathin.gamedeck.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

/**
 * One picture as the screens show it: of the game [game] (null: none), taken at [takenMillis]. A PC's has its id there
 * ([pcId]); one of this phone's has its address ([uri]) and the game's package.
 */
data class Shot(
    val key: String,
    val game: String?,
    val takenMillis: Long,
    val pcId: String? = null,
    val uri: Uri? = null,
    val packageName: String? = null,
)

/**
 * The screenshots taken while playing the phone's games. Android doesn't say which app a screenshot shows, so it is the game
 * whose play session it was taken in (some phones also put the app's name in the file name). Other screenshots are never
 * shown, and none leave the phone.
 */
object PhoneScreenshots {
    /** The permission to see pictures, by Android's version. */
    val permission: String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasAccess(context: Context): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED ||
        // (Android 14: only the pictures the user picked: those are shown)
        Build.VERSION.SDK_INT >= 34 &&
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED

    /** The games' screenshots, newest first ([names]: package to name of the phone's games). Call off the main thread. */
    @Suppress("DEPRECATION")   // (DATA: how Android 9 and older say which folder a picture is in)
    fun find(context: Context, sessions: List<PlaySession>, names: Map<String, String>): List<Shot> {
        if (!hasAccess(context)) return emptyList()
        val folder = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA
        val columns = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_ADDED)

        val found = mutableListOf<Shot>()
        context.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, columns, "$folder LIKE ?",
            arrayOf("%Screenshots%"), "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { rows ->
            while (rows.moveToNext()) {
                val id = rows.getLong(0)
                val taken = rows.getLong(2).takeIf { it > 0 } ?: (rows.getLong(3) * 1000)
                val pkg = gameOf(taken, rows.getString(1).orEmpty(), sessions, names) ?: continue
                found += Shot("phone/$id", names[pkg], taken,
                    uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), packageName = pkg)
            }
        }
        return found.sortedByDescending { it.takenMillis }
    }

    /** The package of the game a screenshot shows, or null when it is of none. */
    fun gameOf(takenMillis: Long, fileName: String, sessions: List<PlaySession>, names: Map<String, String>): String? {
        sessions.firstOrNull {
            it.packageName in names && takenMillis >= it.startMillis - 2_000 && takenMillis <= it.startMillis + it.seconds * 1000 + 5_000
        }?.let { return it.packageName }

        // "Screenshot_20261209-101500_Limbo.jpg" (Samsung and others): older than the play sessions GameDeck knows
        val app = fileName.substringBeforeLast('.').substringAfterLast('_', "")
        val wanted = CoverStore.normalize(app).takeIf { it.length >= 3 } ?: return null
        return names.entries.firstOrNull { CoverStore.normalize(it.value) == wanted }?.key
    }
}
