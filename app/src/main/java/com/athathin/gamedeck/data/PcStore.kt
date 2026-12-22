package com.athathin.gamedeck.data

import android.annotation.SuppressLint
import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** A PC this app is paired with. Its certificate fingerprint tells PCs apart (a name can change, or be the same twice). */
@Serializable
data class SavedPc(
    val name: String,
    val hosts: List<String>,
    val port: Int,
    val fingerprint: String,
    val token: String,
    /** The name the user gave it on this phone (Settings › Your PCs › Rename); null: the PC's own name. */
    val nickname: String? = null,
    /** Where it can be woken (learned from the PC while it was on); empty: not known (or an older GameDeck). */
    val wake: List<WakeTarget> = emptyList(),
) {
    /** The name it goes by on this phone. */
    val shownName: String get() = nickname ?: name
}

/**
 * The names the PCs are shown with, by fingerprint: their [SavedPc.shownName], and when two have the same one (two PCs called
 * "ATHATHIN"), a number after the second and later ones ("ATHATHIN 2"), in the order they were paired.
 */
fun pcLabels(pcs: List<SavedPc>): Map<String, String> {
    val seen = mutableMapOf<String, Int>()
    return pcs.associate { pc ->
        val count = seen.merge(pc.shownName.lowercase(), 1, Int::plus)!!
        pc.fingerprint to if (count == 1) pc.shownName else "${pc.shownName} $count"
    }
}

/**
 * The PCs this phone is paired with, and which one is connected now (none after "Disconnect": the PC stays saved, and
 * connecting again needs no QR code). Kept in the app's private storage: no other app can read it. The keys only work on
 * their own PC, and only over the encrypted connection to its pinned certificate.
 */
class PcStore(context: Context) {
    private val prefs = context.getSharedPreferences("pc", Context.MODE_PRIVATE)

    @Serializable
    private data class Saved(val pcs: List<SavedPc> = emptyList(), val active: String? = null)

    init {
        migrate()
    }

    fun all(): List<SavedPc> = load().pcs

    /** The PC connected now, or null. */
    fun active(): SavedPc? = load().let { saved -> saved.pcs.firstOrNull { it.fingerprint == saved.active } }

    /** Adds the PC (or updates the one with the same certificate, keeping its name on this phone) and connects to it. */
    fun saveAndConnect(pc: SavedPc) = write { s ->
        val known = s.pcs.firstOrNull { it.fingerprint == pc.fingerprint }
        val kept = if (known != null) pc.copy(nickname = pc.nickname ?: known.nickname, wake = pc.wake.ifEmpty { known.wake }) else pc
        Saved(s.pcs.map { if (it.fingerprint == pc.fingerprint) kept else it } + listOfNotNull(kept.takeIf { known == null }), pc.fingerprint)
    }

    /** Gives a saved PC a name of its own on this phone (blank: back to the PC's own name). */
    fun rename(fingerprint: String, nickname: String?) =
        change(fingerprint) { it.copy(nickname = nickname?.trim()?.takeIf(String::isNotEmpty)) }

    /** The PC's addresses, the one that answered last first (only they change: a stale copy can't undo a rename). */
    fun setHosts(fingerprint: String, hosts: List<String>) = change(fingerprint) { it.copy(hosts = hosts) }

    /** Where the PC can be woken, as it said while it was on. */
    fun setWake(fingerprint: String, wake: List<WakeTarget>) = change(fingerprint) { it.copy(wake = wake) }

    private fun change(fingerprint: String, how: (SavedPc) -> SavedPc) = write { s ->
        s.copy(pcs = s.pcs.map { if (it.fingerprint == fingerprint) how(it) else it })
    }

    fun connect(fingerprint: String) = write { s -> s.copy(active = fingerprint.takeIf { f -> s.pcs.any { it.fingerprint == f } }) }

    /** No PC connected; all stay saved. */
    fun disconnect() = write { s -> s.copy(active = null) }

    /** Forgets the PC. */
    fun remove(fingerprint: String) = write { s ->
        Saved(s.pcs.filter { it.fingerprint != fingerprint }, s.active.takeIf { it != fingerprint })
    }

    private fun load(): Saved = prefs.getString("saved", null)
        ?.let { runCatching { json.decodeFromString<Saved>(it) }.getOrNull() } ?: Saved()

    /** Written at once (commit, not apply): a pairing or a removal must not be lost if the app is closed right after. */
    @SuppressLint("ApplySharedPref")
    private fun write(change: (Saved) -> Saved) {
        // (one at a time: an address that answered is saved from the network's thread)
        synchronized(this) { prefs.edit().putString("saved", json.encodeToString(change(load()))).commit() }
    }

    /** The first version kept one PC in separate keys: becomes the list. */
    private fun migrate() {
        val token = prefs.getString("token", null) ?: return
        val fingerprint = prefs.getString("fingerprint", null)
        if (fingerprint != null) {
            val old = SavedPc(
                name = prefs.getString("name", "PC") ?: "PC",
                hosts = prefs.getString("hosts", "").orEmpty().split(',').filter { it.isNotBlank() },
                port = prefs.getInt("port", 47820),
                fingerprint = fingerprint,
                token = token,
            )
            prefs.edit().remove("token").remove("fingerprint").remove("name").remove("hosts").remove("port").apply()
            saveAndConnect(old)
        }
    }
}
