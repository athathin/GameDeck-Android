package com.athathin.gamedeck

import com.athathin.gamedeck.data.DaySeconds
import com.athathin.gamedeck.data.Stats
import com.athathin.gamedeck.data.WidgetData
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class WidgetTest {
    private val wednesday = LocalDate.of(2026, 12, 9)
    private val data = WidgetData(
        phoneDays = mapOf("2026-12-09" to 100L),
        pc = Stats(thisWeekSeconds = 500, streakDays = 2, lastDays = listOf(DaySeconds("2026-12-08", 200), DaySeconds("2026-12-09", 300))),
        pcDate = "2026-12-09",
    )

    @Test fun thePhonesAndThePcsTimeTogether() {
        val stats = data.stats(wednesday)
        assertEquals(600, stats.thisWeekSeconds)
        assertEquals(2, stats.streakDays)
        assertEquals(400, stats.lastDays.last().seconds)
    }

    @Test fun anOldAnswerOfThePcDoesntCountForANewWeek() {
        val stats = data.stats(LocalDate.of(2026, 12, 16))
        assertEquals(0, stats.thisWeekSeconds)
        assertEquals(0, stats.streakDays)
    }

    @Test fun aTallerWidgetListsMoreGames() {
        assertEquals(1, PlayWidget.rows(100))
        assertEquals(3, PlayWidget.rows(211))
        assertEquals(5, PlayWidget.rows(600))
    }

    @Test fun shortTimesOnTheChart() {
        assertEquals("14m", StatsWidget.short(14 * 60L))
        assertEquals("1.5h", StatsWidget.short(5400))
        assertEquals("12h", StatsWidget.short(12 * 3600L + 100))
    }
}
