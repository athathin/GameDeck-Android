package com.athathin.gamedeck

import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.Shortcuts
import org.junit.Assert.assertEquals
import org.junit.Test

class ShortcutsTest {
    private fun game(id: String, played: String?, pc: String? = "pc1", pkg: String? = null) =
        Game(id = id, name = id, lastPlayedUtc = played, pc = pc, packageName = pkg)

    @Test fun theThreePcGamesPlayedLast_newestFirst() {
        val games = listOf(
            game("old", "2026-01-01T10:00:00Z"),
            game("never", null),
            game("phone", "2026-12-01T10:00:00Z", pc = null, pkg = "com.example.game"),
            game("newest", "2026-11-03T10:00:00.1234567Z"),
            game("middle", "2026-11-02T10:00:00Z", pc = "pc2"),
            game("third", "2026-10-01T10:00:00Z"),
        )
        assertEquals(listOf("newest", "middle", "third"), Shortcuts.recent(games).map { it.id })
    }
}
