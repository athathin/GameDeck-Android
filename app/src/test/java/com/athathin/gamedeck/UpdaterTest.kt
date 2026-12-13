package com.athathin.gamedeck

import com.athathin.gamedeck.updates.ReleaseNotes
import com.athathin.gamedeck.updates.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdaterTest {
    @Test fun readsGitHubsAnswer() {
        val json = """
            {"tag_name":"v0.3.1","body":"New: updates.","published_at":"2026-12-13T10:00:00Z","assets":[
              {"name":"notes.txt","browser_download_url":"https://x/notes.txt","size":3},
              {"name":"GameDeck.apk","browser_download_url":"https://x/GameDeck.apk","size":1234,
               "digest":"sha256:ABCDEF0123"}]}
        """.trimIndent()
        val release = Updater.parse(json, "GameDeck.apk")!!
        assertEquals("0.3.1", release.version)
        assertEquals("New: updates.", release.notes)
        assertEquals("Dec 13, 2026", release.date)
        assertEquals("https://x/GameDeck.apk", release.apkUrl)
        assertEquals(1234L, release.size)
        assertEquals("ABCDEF0123", release.sha256)
    }

    @Test fun noApkNothingToInstall() {
        val release = Updater.parse("""{"tag_name":"v1.0.0","assets":[{"name":"GameDeck-Beta.apk","browser_download_url":"u"}]}""", "GameDeck.apk")!!
        assertNull(release.apkUrl)
        assertNull(Updater.parse("not json", "GameDeck.apk"))
    }

    @Test fun noDigestIsAllowed() {
        val release = Updater.parse("""{"tag_name":"0.4.0","assets":[{"name":"GameDeck.apk","browser_download_url":"u"}]}""", "GameDeck.apk")!!
        assertEquals("0.4.0", release.version)
        assertNull(release.sha256)
    }

    @Test fun releaseNotesGroups() {
        val items = ReleaseNotes.parse("New:\n- **Favorites**: sort and filter\n\nFixed:\n- A crash\n  on start")
        assertEquals(2, items.size)
        assertEquals(ReleaseNotes.Kind.Update, items[0].kind)
        assertEquals(ReleaseNotes.Kind.BugFix, items[1].kind)
        assertEquals("A crash on start", items[1].text)
    }
}
