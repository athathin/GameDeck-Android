package com.athathin.gamedeck

import com.athathin.gamedeck.data.PhoneScreenshots
import com.athathin.gamedeck.data.PlaySession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneScreenshotsTest {
    private val names = mapOf("com.playdead.limbo" to "LIMBO", "com.robtopx.geometryjumplite" to "Geometry Dash Lite")
    private val sessions = listOf(PlaySession("com.playdead.limbo", 1_000_000, 600), PlaySession("com.bank.app", 5_000_000, 600))
    private fun of(time: Long, file: String = "Screenshot_20261209-101500.png") = PhoneScreenshots.gameOf(time, file, sessions, names)

    @Test fun aScreenshotIsOfTheGamePlayedThen() {
        assertEquals("com.playdead.limbo", of(1_300_000))
        assertNull(of(2_000_000))
        assertNull(of(5_100_000))   // (an app that isn't one of the games)
    }

    @Test fun orOfTheGameItsFileNameSays() {
        assertEquals("com.robtopx.geometryjumplite", of(9_000_000, "Screenshot_20260101-120000_Geometry Dash Lite.jpg"))
        assertNull(of(9_000_000, "Screenshot_20260101-120000_Gmail.jpg"))
    }
}
