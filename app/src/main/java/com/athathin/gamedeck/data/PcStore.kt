package com.athathin.gamedeck.data

import android.content.Context

/** The PC this app is paired with. */
data class SavedPc(
    val name: String,
    val hosts: List<String>,
    val port: Int,
    val fingerprint: String,
    val token: String,
)

/**
 * Remembers the paired PC in the app's private storage (no other app can read it). One PC for now; the key it holds only
 * works on that PC, and only over the encrypted connection to the pinned certificate.
 */
class PcStore(context: Context) {
    private val prefs = context.getSharedPreferences("pc", Context.MODE_PRIVATE)

    fun load(): SavedPc? {
        val token = prefs.getString("token", null) ?: return null
        val fingerprint = prefs.getString("fingerprint", null) ?: return null
        return SavedPc(
            name = prefs.getString("name", "PC") ?: "PC",
            hosts = prefs.getString("hosts", "").orEmpty().split(',').filter { it.isNotBlank() },
            port = prefs.getInt("port", 47820),
            fingerprint = fingerprint,
            token = token,
        )
    }

    fun save(pc: SavedPc) {
        prefs.edit()
            .putString("name", pc.name)
            .putString("hosts", pc.hosts.joinToString(","))
            .putInt("port", pc.port)
            .putString("fingerprint", pc.fingerprint)
            .putString("token", pc.token)
            .apply()
    }

    fun clear() = prefs.edit().clear().apply()
}
