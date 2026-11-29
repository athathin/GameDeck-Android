package com.athathin.gamedeck.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The weekly recap notice: a headline and its text. */
data class Recap(val headline: String, val text: String)

/**
 * "Your week in games", like the PC's: the week's play time, on how many days, the most played game, and how it compares with
 * the week before. The phone's play and (when a PC was reachable) the PC's, together. Pure: tested.
 */
object WeeklyRecap {
    private val day = DateTimeFormatter.ofPattern("d MMM")

    /**
     * [days] = seconds per day (the phone's and the PC's added up) over the week starting [monday] and the week before;
     * [games] = the week's play per game (name to seconds), both places. Null when less than a minute was played.
     */
    fun build(monday: LocalDate, days: Map<LocalDate, Long>, games: Map<String, Long>): Recap? {
        fun week(start: LocalDate) = (0L..6L).sumOf { days[start.plusDays(it)] ?: 0 }

        val seconds = week(monday)
        if (seconds < 60) return null

        val played = (0L..6L).count { (days[monday.plusDays(it)] ?: 0) > 0 }
        val parts = mutableListOf("${formatPlaytime(seconds)} on ${if (played == 1) "1 day" else "$played days"}.")

        games.maxByOrNull { it.value }?.let { (name, s) -> parts += "Most played: $name (${formatPlaytime(s)})." }

        val before = week(monday.minusDays(7))
        if (before > 0 && kotlin.math.abs(seconds - before) >= 60)
            parts += if (seconds > before) "${formatPlaytime(seconds - before)} more than the week before."
                     else "${formatPlaytime(before - seconds)} less than the week before."

        return Recap("Your week in games (${day.format(monday)} – ${day.format(monday.plusDays(6))})", parts.joinToString(" "))
    }

    /** What decides a battery warning, like the PC: at 15% and again at 5%, once each, again after a charge above 25%. */
    object Battery {
        private val levels = listOf(5, 15)   // the lowest first
        const val NONE = 101

        /** Whether to warn at [percent], and the lowest level warned about from now on. */
        fun decide(percent: Int, warnedAt: Int): Pair<Boolean, Int> {
            if (percent > 25) return false to NONE
            for (level in levels) if (percent <= level && warnedAt > level) return true to level
            return false to warnedAt
        }
    }
}
