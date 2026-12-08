package com.athathin.gamedeck

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Where the app icon's shortcuts land: it notes which game to start and opens GameDeck, with nothing to see of its own.
 * Not exported, so only the launcher (through GameDeck's own shortcuts) can start a game this way, no other app.
 */
class PlayShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pc = intent.getStringExtra(PC)
        val game = intent.getStringExtra(GAME)
        if (pc != null && game != null) pending = pc to game
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        const val PC = "pc"
        const val GAME = "game"

        /** The game (its PC's fingerprint, its id) waiting for [MainActivity] to start it. */
        private var pending: Pair<String, String>? = null

        fun take(): Pair<String, String>? = pending.also { pending = null }
    }
}
