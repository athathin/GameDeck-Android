package com.athathin.gamedeck

import com.athathin.gamedeck.data.PairingLink
import com.athathin.gamedeck.data.formatPlaytime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingLinkTest {
    private val fp = "dXlRvJP-3yAbCdEfGhIjKlMnOpQrStUvWxYz012345_"   // 43 characters, like a real SHA-256 in base64url

    @Test
    fun `a link from GameDeck is read`() {
        val link = PairingLink.parse("gamedeck://pair?v=1&pc=MY%20PC&hosts=192.168.1.20%2C10.0.0.5&port=47820&fp=$fp&s=abc_-123")!!

        assertEquals("MY PC", link.pc)
        assertEquals(listOf("192.168.1.20", "10.0.0.5"), link.hosts)
        assertEquals(47820, link.port)
        assertEquals(fp, link.fingerprint)
        assertEquals("abc_-123", link.secret)
    }

    @Test
    fun `anything else is refused`() {
        assertNull(PairingLink.parse(null))
        assertNull(PairingLink.parse("https://example.com"))
        assertNull(PairingLink.parse("gamedeck://pair?v=2&pc=x&hosts=1.2.3.4&port=1&fp=$fp&s=x"))           // unknown version
        assertNull(PairingLink.parse("gamedeck://pair?v=1&pc=x&hosts=&port=47820&fp=$fp&s=x"))              // no address
        assertNull(PairingLink.parse("gamedeck://pair?v=1&pc=x&hosts=1.2.3.4&port=99999&fp=$fp&s=x"))       // bad port
        assertNull(PairingLink.parse("gamedeck://pair?v=1&pc=x&hosts=1.2.3.4&port=47820&fp=short&s=x"))     // not a fingerprint
        assertNull(PairingLink.parse("gamedeck://pair?v=1&pc=x&hosts=1.2.3.4&port=47820&fp=$fp"))           // no secret
    }

    @Test
    fun `playtime reads like on the PC`() {
        assertEquals("Not played", formatPlaytime(0))
        assertEquals("< 1 min", formatPlaytime(30))
        assertEquals("45 min", formatPlaytime(45 * 60))
        assertEquals("12 h 30 min", formatPlaytime(12 * 3600 + 30 * 60))
    }
}
