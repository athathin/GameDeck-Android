package com.athathin.gamedeck

import com.athathin.gamedeck.data.CombinedStats
import com.athathin.gamedeck.data.DaySeconds
import com.athathin.gamedeck.data.FrontEvent
import com.athathin.gamedeck.data.Game
import com.athathin.gamedeck.data.PlaySessions
import com.athathin.gamedeck.data.Stats
import com.athathin.gamedeck.data.TopGame
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class PhoneLibraryTest {
    private val min = 60_000L

    @Test
    fun `a game in front and out again is one session`() {
        val r = PlaySessions.build(listOf(FrontEvent("g", 0, true), FrontEvent("g", 10 * min, false)))
        assertEquals(1, r.sessions.size)
        assertEquals(600L, r.sessions[0].seconds)
        assertEquals(emptyMap<String, Long>(), r.stillOpen)
    }

    @Test
    fun `a short trip away joins the session, a long one starts a new one`() {
        val events = listOf(
            FrontEvent("g", 0, true), FrontEvent("g", 5 * min, false),
            FrontEvent("g", 5 * min + 10_000, true), FrontEvent("g", 10 * min, false),   // 10 s away: same session
            FrontEvent("g", 30 * min, true), FrontEvent("g", 40 * min, false),            // 20 min later: a new one
        )
        val r = PlaySessions.build(events)
        assertEquals(listOf(600L, 600L), r.sessions.map { it.seconds })
    }

    @Test
    fun `a game still in front is kept open for the next read, and finished then`() {
        val first = PlaySessions.build(listOf(FrontEvent("g", 0, true)))
        assertEquals(0, first.sessions.size)
        assertEquals(mapOf("g" to 0L), first.stillOpen)

        val second = PlaySessions.build(listOf(FrontEvent("g", 20 * min, false)), first.stillOpen)
        assertEquals(listOf(1200L), second.sessions.map { it.seconds })
    }

    @Test
    fun `a few seconds in front is not a session, and two games are kept apart`() {
        val r = PlaySessions.build(listOf(
            FrontEvent("a", 0, true), FrontEvent("a", 2_000, false),
            FrontEvent("b", 0, true), FrontEvent("b", 3 * min, false),
        ))
        assertEquals(listOf("b"), r.sessions.map { it.packageName })
    }

    @Test
    fun `stats add the phone to the PC and count the streak across both`() {
        val today = LocalDate.of(2026, 11, 29)   // a Sunday
        val pc = Stats(games = 10, gamesPlayed = 4, totalSeconds = 36_000, thisWeekSeconds = 3_600,
                       lastDays = listOf(DaySeconds("2026-11-27", 1_800), DaySeconds("2026-11-29", 600)),
                       mostPlayed = listOf(TopGame("pc1", "PC game", 30_000)))
        val phoneGames = listOf(Game("android:p", "Phone game", playtimeSeconds = 40_000, packageName = "p"),
                                Game("android:q", "Unplayed", packageName = "q"))
        val phoneDays = mapOf(LocalDate.of(2026, 11, 28) to 900L)

        val s = CombinedStats.build(pc, phoneGames, phoneDays, today)

        assertEquals(12, s.games)
        assertEquals(5, s.gamesPlayed)
        assertEquals(76_000L, s.totalSeconds)
        assertEquals(3_600L + 900, s.thisWeekSeconds)
        assertEquals(3, s.streakDays)                       // Fri on the PC, Sat on the phone, Sun on the PC
        assertEquals("Phone game", s.mostPlayed.first().name)
        assertEquals(14, s.lastDays.size)
        assertEquals(900L, s.lastDays[12].seconds)
    }

    @Test
    fun `stats without a PC are the phone's alone`() {
        val s = CombinedStats.build(null, listOf(Game("android:p", "P", playtimeSeconds = 120, packageName = "p")), emptyMap(),
                                    LocalDate.of(2026, 11, 29))
        assertEquals(1, s.games)
        assertEquals(120L, s.totalSeconds)
        assertEquals(0, s.streakDays)
    }
}
