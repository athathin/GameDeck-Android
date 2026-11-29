package com.athathin.gamedeck

import com.athathin.gamedeck.data.SavedPc
import com.athathin.gamedeck.data.pcLabels
import org.junit.Assert.assertEquals
import org.junit.Test

class PcLabelsTest {
    private fun pc(name: String, fingerprint: String, nickname: String? = null) =
        SavedPc(name, listOf("192.168.1.2"), 47820, fingerprint, "token", nickname)

    @Test
    fun twoPcsWithTheSameNameAreToldApartInPairingOrder() {
        val labels = pcLabels(listOf(pc("ATHATHIN", "a"), pc("athathin", "b"), pc("LIVING-ROOM", "c")))
        assertEquals(mapOf("a" to "ATHATHIN", "b" to "athathin 2", "c" to "LIVING-ROOM"), labels)
    }

    @Test
    fun aNameGivenOnThePhoneIsUsedAndEndsTheClash() {
        val labels = pcLabels(listOf(pc("ATHATHIN", "a", nickname = "Desktop"), pc("ATHATHIN", "b", nickname = "Laptop")))
        assertEquals(mapOf("a" to "Desktop", "b" to "Laptop"), labels)
    }
}
