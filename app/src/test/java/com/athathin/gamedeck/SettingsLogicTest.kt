package com.athathin.gamedeck

import com.athathin.gamedeck.data.WeeklyRecap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class SettingsLogicTest {
    private val monday = LocalDate.of(2026, 11, 23)

    @Test
    fun `the recap tells the week, its days, the top game and the change`() {
        val days = mapOf(
            monday to 3_600L, monday.plusDays(2) to 1_800L,      // this week: 1 h 30 min on 2 days
            monday.minusDays(3) to 600L,                          // the week before: 10 min
        )
        val recap = WeeklyRecap.build(monday, days, mapOf("Balatro" to 3_000L, "Mindustry" to 2_400L))!!

        assertEquals("Your week in games (23 Nov – 29 Nov)", recap.headline)
        assertEquals("1 h 30 min on 2 days. Most played: Balatro (50 min). 1 h 20 min more than the week before.", recap.text)
    }

    @Test
    fun `a week with less than a minute has no recap`() {
        assertNull(WeeklyRecap.build(monday, mapOf(monday to 30L), emptyMap()))
    }

    @Test
    fun `the battery is warned about at 15 and 5 percent once each, again after a charge`() {
        val b = WeeklyRecap.Battery
        var warnedAt = b.NONE
        val warnings = mutableListOf<Int>()
        for (percent in listOf(40, 20, 15, 14, 10, 5, 4, 3, 30, 15)) {
            val (warn, next) = b.decide(percent, warnedAt)
            warnedAt = next
            if (warn) warnings += percent
        }
        assertEquals(listOf(15, 5, 15), warnings)
    }
}
