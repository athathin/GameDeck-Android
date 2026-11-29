package com.athathin.gamedeck.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Android's usage access, which only the user can allow. Since Android 13 an app installed from a downloaded APK (not from a
 * store) is refused it at first ("App was denied access", a "restricted setting"): the user first has to tap ⋮ › Allow
 * restricted settings on the app's App info screen. GameDeck says so, and opens that screen.
 */
object UsageAccess {
    /** Android 13 or newer: the usage access switch may be refused until restricted settings are allowed. */
    val mayBeRestricted: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    const val RestrictedHelp = "If Android says GameDeck was denied access: open App info, tap ⋮ (top right) › " +
        "Allow restricted settings, then allow usage access again. Android asks this of apps installed from a download."

    /** Android's usage access screen (GameDeck's own page on it where Android has one). */
    fun open(context: Context) {
        val own = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(own.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** GameDeck's App info screen: its ⋮ menu has "Allow restricted settings". */
    fun openAppInfo(context: Context) {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
