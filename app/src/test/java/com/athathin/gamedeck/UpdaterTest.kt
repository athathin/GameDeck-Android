package com.athathin.gamedeck

import com.athathin.gamedeck.data.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun newerVersions() {
        assertTrue(Updater.isNewer("0.2.0", "0.1.0"))
        assertTrue(Updater.isNewer("0.10.0", "0.9.9"))
        assertTrue(Updater.isNewer("1.0", "0.9.9"))
        assertFalse(Updater.isNewer("0.2.0", "0.2.0"))
        assertFalse(Updater.isNewer("0.1.9", "0.2.0"))
        assertFalse(Updater.isNewer("0.2.0", "0.2.0-beta"))   // (a suffix doesn't count)
        assertFalse(Updater.isNewer("0.2", "0.2.0"))
    }

    @Test fun readsGitHubsAnswer() {
        val json = """
            {"tag_name":"v0.3.1","body":"New: updates.","assets":[
              {"name":"notes.txt","browser_download_url":"https://x/notes.txt","size":3},
              {"name":"GameDeck.apk","browser_download_url":"https://x/GameDeck.apk","size":1234,
               "digest":"sha256:ABCDEF0123"}]}
        """.trimIndent()
        val release = Updater.parse(json)!!
        assertEquals("0.3.1", release.version)
        assertEquals("New: updates.", release.notes)
        assertEquals("https://x/GameDeck.apk", release.apkUrl)
        assertEquals(1234L, release.size)
        assertEquals("ABCDEF0123", release.sha256)
    }

    @Test fun noApkNoRelease() {
        assertNull(Updater.parse("""{"tag_name":"v1.0.0","assets":[{"name":"GameDeck-Beta.apk","browser_download_url":"u"}]}"""))
        assertNull(Updater.parse("not json"))
    }

    @Test fun noDigestIsAllowed() {
        val release = Updater.parse("""{"tag_name":"0.4.0","assets":[{"name":"GameDeck.apk","browser_download_url":"u"}]}""")!!
        assertEquals("0.4.0", release.version)
        assertNull(release.sha256)
    }
}
