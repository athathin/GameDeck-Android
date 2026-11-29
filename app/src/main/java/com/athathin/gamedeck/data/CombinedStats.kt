package com.athathin.gamedeck.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** The Stats tab: the PC's and the phone's play time together. */
data class CombinedStats(
    val games: Int,
    val gamesPlayed: Int,
    val totalSeconds: Long,
    val thisWeekSeconds: Long,
    val streakDays: Int,
    val lastDays: List<DaySeconds>,      // the last 14 days, today last
    val mostPlayed: List<TopGame>,       // the 5 most played, both places
    val phoneSeconds: Long,
    val pcSeconds: Long,
) {
    companion object {
        /**
         * [pc] may be null (no PC paired, or not reachable); [pcDays] is the PC's seconds per day (its stats with many days),
         * [phoneDays] the phone's. A day counts for the streak when something was played on either.
         */
        fun build(
            pc: Stats?,
            phoneGames: List<Game>,
            phoneDays: Map<LocalDate, Long>,
            today: LocalDate = LocalDate.now(),
        ): CombinedStats {
            val pcDays = pc?.lastDays.orEmpty().mapNotNull { d -> runCatching { LocalDate.parse(d.date) to d.seconds }.getOrNull() }.toMap()
            fun day(date: LocalDate) = (pcDays[date] ?: 0) + (phoneDays[date] ?: 0)

            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val phoneWeek = (0L..6L).sumOf { phoneDays[monday.plusDays(it)] ?: 0 }

            // the streak: days in a row with play, back from today (or from yesterday, when today has none yet)
            var streak = 0
            var cursor = if (day(today) > 0) today else today.minusDays(1)
            while (day(cursor) > 0 && streak < 1000) { streak++; cursor = cursor.minusDays(1) }
            // (the PC knows more days back than it sent: its own streak wins when it is longer and touches today)
            if (pc != null && pc.streakDays > streak && pc.lastDays.size < 400) streak = pc.streakDays

            val phoneTop = phoneGames.filter { it.playtimeSeconds > 0 }.map { TopGame(it.id, it.name, it.playtimeSeconds) }
            val top = (pc?.mostPlayed.orEmpty() + phoneTop).sortedByDescending { it.seconds }.take(5)
            val phoneSeconds = phoneGames.sumOf { it.playtimeSeconds }

            return CombinedStats(
                games = (pc?.games ?: 0) + phoneGames.size,
                gamesPlayed = (pc?.gamesPlayed ?: 0) + phoneGames.count { it.playtimeSeconds > 0 },
                totalSeconds = (pc?.totalSeconds ?: 0) + phoneSeconds,
                thisWeekSeconds = (pc?.thisWeekSeconds ?: 0) + phoneWeek,
                streakDays = streak,
                lastDays = (13L downTo 0L).map { back -> today.minusDays(back).let { DaySeconds(it.toString(), day(it)) } },
                mostPlayed = top,
                phoneSeconds = phoneSeconds,
                pcSeconds = pc?.totalSeconds ?: 0,
            )
        }
    }
}
