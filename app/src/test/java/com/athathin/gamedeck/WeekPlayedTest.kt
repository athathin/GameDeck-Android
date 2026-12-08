package com.athathin.gamedeck

import com.athathin.gamedeck.data.WeekPlayed
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class WeekPlayedTest {
    private val wednesday = LocalDate.of(2026, 12, 9)
    private val nextMonday = LocalDate.of(2026, 12, 14)

    @Test fun thePcsTimeStaysWhileItCantBeReached_untilANewWeek() {
        val known = WeekPlayed("", 0, 0).with(wednesday, 100, 500)
        assertEquals(700, known.with(wednesday, 200, null).seconds(wednesday))
        assertEquals(0, known.seconds(nextMonday))
        assertEquals(50, known.with(nextMonday, 50, null).seconds(nextMonday))
    }

    @Test fun aTallerWidgetListsMoreGames() {
        assertEquals(1, PlayWidget.rows(100))
        assertEquals(3, PlayWidget.rows(211))
        assertEquals(5, PlayWidget.rows(600))
    }

    @Test fun onlyThisWeeksDaysCount() {
        val days = mapOf(wednesday to 60L, wednesday.minusDays(2) to 30L, wednesday.minusDays(3) to 1000L)
        assertEquals(90, WeekPlayed.ofDays(days, wednesday))
    }
}
