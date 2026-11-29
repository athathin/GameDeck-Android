package com.athathin.gamedeck

import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.WakeOnLan
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakeOnLanTest {
    @Test
    fun theMagicPacketIsSixFfThenTheAddressSixteenTimes() {
        val packet = WakeOnLan.magicPacket("00:1A:2b-3C4D5E")!!
        assertEquals(6 + 16 * 6, packet.size)
        assertArrayEquals(ByteArray(6) { 0xFF.toByte() }, packet.copyOfRange(0, 6))
        val address = byteArrayOf(0x00, 0x1A, 0x2B, 0x3C, 0x4D, 0x5E)
        for (i in 0 until 16) assertArrayEquals(address, packet.copyOfRange(6 + i * 6, 12 + i * 6))
    }

    @Test
    fun notAnAddressNoPacket() {
        assertNull(WakeOnLan.magicPacket("00:1A:2B"))
        assertNull(WakeOnLan.magicPacket("00:1A:2B:3C:4D:ZZ"))
        assertNull(WakeOnLan.magicPacket(""))
    }

    @Test
    fun theSameGameOnTwoPcsIsTwoEntries() {
        val onDesktop = Game(id = "abc", name = "LIMBO", pc = "fp-desktop")
        val onLaptop = Game(id = "abc", name = "LIMBO", pc = "fp-laptop")
        assertNotEquals(onDesktop.key, onLaptop.key)
        assertEquals("abc", Game(id = "abc", name = "Phone game", packageName = "com.game").key)
    }
}
