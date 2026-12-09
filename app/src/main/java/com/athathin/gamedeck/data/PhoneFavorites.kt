package com.athathin.gamedeck.data

import android.content.Context

/** The phone games marked as favorites (by package name): kept on the phone, since only a PC's games live in a GameDeck there. */
class PhoneFavorites(context: Context) {
    private val prefs = context.getSharedPreferences("phone_favorites", Context.MODE_PRIVATE)

    fun all(): Set<String> = prefs.getStringSet("games", null).orEmpty().toSet()

    /** Marks or unmarks a game; true when it is a favorite now. */
    fun toggle(packageName: String): Boolean {
        val now = packageName !in all()
        replaceAll(if (now) all() + packageName else all() - packageName)
        return now
    }

    fun replaceAll(packages: Set<String>) = prefs.edit().putStringSet("games", packages).apply()
}
