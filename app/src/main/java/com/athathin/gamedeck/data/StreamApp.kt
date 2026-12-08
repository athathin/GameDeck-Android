package com.athathin.gamedeck.data

import android.content.Context
import android.content.Intent

/** The apps that show a PC's screen on the phone: "Stream with …" starts the game on the PC, then opens one of them. */
enum class StreamApp(val label: String, private val packageName: String) {
    Moonlight("Moonlight", "com.limelight"),
    SteamLink("Steam Link", "com.valvesoftware.steamlink");

    /** Opens it (false: it can't be opened). */
    fun open(context: Context): Boolean {
        val intent = launchIntent(context) ?: return false
        return runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    private fun launchIntent(context: Context): Intent? = context.packageManager.getLaunchIntentForPackage(packageName)

    companion object {
        /** The ones installed on this phone. */
        fun installed(context: Context): List<StreamApp> = entries.filter { it.launchIntent(context) != null }
    }
}
