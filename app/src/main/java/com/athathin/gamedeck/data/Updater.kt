package com.athathin.gamedeck.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.athathin.gamedeck.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** A newer GameDeck on GitHub: its version, what's new, and its APK. [sha256] is GitHub's own checksum of the file (when it gives one). */
data class Release(val version: String, val notes: String, val apkUrl: String, val size: Long, val sha256: String?)

/**
 * GameDeck updating itself, like the PC app: the latest release of github.com/athathin/GameDeck-Android, its APK downloaded,
 * checked and handed to Android's installer (which asks the user to confirm). Only the "GameDeck" edition updates itself;
 * "GameDeck Beta" never does ([BuildConfig.SELF_UPDATE]).
 *
 * The APK is installed only when it is GameDeck (this app's package), newer, and signed with the same key as the app
 * installed now: Android would refuse anything else, but checking first gives a clear message instead.
 */
class Updater(private val context: Context) {
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    private val folder get() = File(context.cacheDir, "update")

    /** The latest release when it is newer than this app (null: up to date). Throws [IOException] when GitHub can't be reached. */
    suspend fun newer(): Release? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(BuildConfig.UPDATE_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "GameDeck-Android")   // (GitHub wants one; nothing about the user)
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub answered ${response.code}")
            val release = parse(response.body?.string().orEmpty()) ?: throw IOException("The release has no $ApkName")
            release.takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }
        }
    }

    /** Downloads the release's APK (progress 0..1 as it goes) and checks it. Returns the checked file. */
    suspend fun download(release: Release, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        folder.deleteRecursively()
        folder.mkdirs()
        val file = File(folder, "GameDeck-${release.version}.apk")

        val request = Request.Builder().url(release.apkUrl).header("User-Agent", "GameDeck-Android").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("The download failed (${response.code})")
            val body = response.body ?: throw IOException("The download was empty")
            val total = body.contentLength().takeIf { it > 0 } ?: release.size
            val digest = MessageDigest.getInstance("SHA-256")
            body.byteStream().use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        done += read
                        if (total > 0) progress((done.toFloat() / total).coerceAtMost(1f))
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (release.sha256 != null && !hash.equals(release.sha256, ignoreCase = true)) {
                file.delete()
                throw IOException("The download is damaged (its checksum doesn't match). Try again.")
            }
        }

        check(file)
        file
    }

    /** The APK must be this app, newer, and signed like this app. */
    private fun check(file: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val apk = pm.getPackageArchiveInfo(file.path, flags) ?: fail(file, "The download isn't an app Android can read.")
        val mine = pm.getPackageInfo(context.packageName, flags)

        if (apk.packageName != context.packageName) fail(file, "The download is another app (${apk.packageName}).")
        if (versionCode(apk) <= versionCode(mine)) fail(file, "The download isn't newer than the GameDeck you have.")
        if (signatures(apk) != signatures(mine)) fail(file, "The download isn't signed like your GameDeck, so it wasn't installed.")
    }

    private fun fail(file: File, message: String): Nothing {
        file.delete()
        throw IOException(message)
    }

    /**
     * Hands the APK to Android's installer. False when GameDeck may not install apps yet: Android's "Install unknown apps"
     * screen for GameDeck opens instead (allow it, then install again).
     */
    fun install(file: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }

        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("GameDeck.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, InstallResult::class.java)
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0   // (Android adds the result to it)
            val callback = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
            session.commit(callback.intentSender)
        }
        return true
    }

    companion object {
        /** The release's file the app installs (the GameDeck edition's APK). */
        const val ApkName = "GameDeck.apk"

        private val json = Json { ignoreUnknownKeys = true }

        /** GitHub's "latest release" answer: its version (the tag without "v"), notes and the APK (null when there is none). */
        fun parse(text: String): Release? = runCatching {
            val root = json.parseToJsonElement(text).jsonObject
            val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
            val asset = root["assets"]?.jsonArray?.map { it.jsonObject }
                ?.firstOrNull { it["name"]?.jsonPrimitive?.contentOrNull == ApkName } ?: return null
            Release(
                version = tag.removePrefix("v").removePrefix("V"),
                notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
                apkUrl = asset.string("browser_download_url") ?: return null,
                size = asset["size"]?.jsonPrimitive?.longOrNull ?: 0,
                sha256 = asset.string("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
            )
        }.getOrNull()

        private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.contentOrNull

        /** "0.2.0" is newer than "0.1.10"? Compared number by number; anything after a "-" ("0.2.0-beta") is ignored. */
        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }

        @Suppress("DEPRECATION")
        private fun versionCode(info: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

        @Suppress("DEPRECATION")
        private fun signatures(info: PackageInfo): Set<String> {
            val sigs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
            return sigs.orEmpty().map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
        }

        /** The installer's last word when it failed (shown in Settings), null otherwise. */
        @Volatile var lastFailure: String? = null
    }
}

/** Android's installer reporting back: asks the user to confirm when it needs to, and keeps a failure for Settings to show. */
class InstallResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                              else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.lastFailure = null
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.lastFailure = "The update was cancelled."
            else -> Updater.lastFailure = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android couldn't install the update."
        }
    }
}
