package com.athathin.gamedeck.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * The covers, kept on the phone once found, so they show whether a PC is connected or not.
 *
 * - A PC game's cover comes from its PC (while connected).
 * - A phone game's cover: from the connected PC, which looks it up with its own sources and keys (Steam, SteamGridDB, IGDB);
 *   without a PC, from Steam's store directly (by exact name, no key needed). Games only on phones may have no cover there:
 *   they keep their app icon until a PC finds one.
 *
 * "Nothing found" is remembered for a week, per way of looking (a PC may find what Steam alone didn't).
 */
class CoverStore(context: Context) {
    private val dir = File(context.filesDir, "covers").apply { mkdirs() }
    private val misses = context.getSharedPreferences("cover_misses", Context.MODE_PRIVATE)
    private val gate = Semaphore(4)   // a few downloads at a time

    private val web by lazy { OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build() }

    /** The cover already on the phone, or null. */
    fun cached(game: Game): File? = file(game).takeIf { it.exists() && it.length() > 0 }

    /** The cover: the one on the phone, else found now (null when there is none, or not now). Never throws. */
    suspend fun fetch(game: Game, api: GameDeckApi?): File? {
        cached(game)?.let { return it }

        return withContext(Dispatchers.IO) {
            gate.withPermit {
                cached(game)?.let { return@withPermit it }
                val bytes = runCatching { find(game, api) }.getOrNull() ?: return@withPermit null

                val target = file(game)
                val temp = File(dir, target.name + ".tmp")
                temp.writeBytes(bytes)
                temp.renameTo(target)
                target
            }
        }
    }

    private fun find(game: Game, api: GameDeckApi?): ByteArray? {
        if (!game.onPhone) {
            if (api == null) return null
            return api.download(api.coverUrl(game.id))   // (a PC game without a cover: 404, tried again next time)
        }

        // a phone game: the PC first (it has more sources), then Steam directly
        if (api != null && !missedRecently(game, "pc")) {
            api.download(api.coverLookupUrl(game.name, game.packageName!!))?.let { return it }
            missed(game, "pc")
        }
        if (!missedRecently(game, "steam")) {
            steamCover(game.name)?.let { return it }
            missed(game, "steam")
        }
        return null
    }

    /** Steam's store: a game of exactly this name (letters and digits compared), and its 600×900 poster. */
    private fun steamCover(name: String): ByteArray? {
        val search = get("https://store.steampowered.com/api/storesearch/?term=${URLEncoder.encode(name, "UTF-8")}&l=english&cc=us")
            ?: return null
        val wanted = normalize(name)
        val id = runCatching {
            json.parseToJsonElement(String(search)).jsonObject["items"]!!.jsonArray
                .map { it.jsonObject }
                .firstOrNull { normalize(it["name"]?.jsonPrimitive?.content) == wanted }
                ?.get("id")?.jsonPrimitive?.int
        }.getOrNull() ?: return null

        return listOf(
            "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/$id/library_600x900.jpg",
            "https://cdn.cloudflare.steamstatic.com/steam/apps/$id/library_600x900.jpg",
        ).firstNotNullOfOrNull { get(it) }
    }

    /** The page or picture, or null when it isn't there; throws when offline (so that isn't remembered as "nothing found"). */
    private fun get(url: String): ByteArray? =
        web.newCall(Request.Builder().url(url).header("User-Agent", "GameDeck").build()).execute().use { r ->
            if (r.isSuccessful) r.body?.bytes()?.takeIf { it.isNotEmpty() } else null
        }

    private fun missedRecently(game: Game, how: String): Boolean =
        System.currentTimeMillis() - misses.getLong("${game.id}|$how", 0) < WEEK_MS

    private fun missed(game: Game, how: String) = misses.edit().putLong("${game.id}|$how", System.currentTimeMillis()).apply()

    /** Forgets "nothing found" (a new PC may know more). */
    fun forgetMisses() = misses.edit().clear().apply()

    private fun file(game: Game) = File(dir, game.id.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".img")

    companion object {
        private const val WEEK_MS = 7L * 24 * 3600 * 1000

        /** A cover read at about the size it is needed ([side]: its shorter side), not at its full size. Null when unreadable. */
        fun decodeSmall(file: File, side: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            val options = BitmapFactory.Options().apply { inSampleSize = maxOf(1, minOf(bounds.outWidth, bounds.outHeight) / side) }
            return BitmapFactory.decodeFile(file.path, options)
        }

        /** Letters and digits only, lower case ("Hitman™: Absolution" = "hitmanabsolution"), like the PC compares names. */
        fun normalize(text: String?): String = text.orEmpty().filter { it.isLetterOrDigit() }.lowercase()
    }
}
