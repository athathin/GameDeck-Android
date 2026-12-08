package com.athathin.gamedeck.data

import android.content.Context
import java.time.LocalDate

/**
 * This week's play time as last known, kept for the home screen widget. The phone's and the PC's are kept apart: the PC's
 * stays as it was while it can't be reached. [monday] says which week they are of (last week's don't count any more).
 */
data class WeekPlayed(val monday: String, val phone: Long, val pc: Long) {
    fun seconds(today: LocalDate): Long = if (monday == Background.mondayOf(today).toString()) phone + pc else 0

    /** With newer numbers (null: not known now, the one of the same week stays). */
    fun with(today: LocalDate, newPhone: Long?, newPc: Long?): WeekPlayed {
        val week = Background.mondayOf(today).toString()
        val same = week == monday
        return WeekPlayed(week, newPhone ?: if (same) phone else 0, newPc ?: if (same) pc else 0)
    }

    companion object {
        /** The seconds of [today]'s week among seconds per day. */
        fun ofDays(days: Map<LocalDate, Long>, today: LocalDate): Long =
            Background.mondayOf(today).let { monday -> (0L..6L).sumOf { days[monday.plusDays(it)] ?: 0 } }

        fun load(context: Context): WeekPlayed = prefs(context).let {
            WeekPlayed(it.getString("monday", "").orEmpty(), it.getLong("phone", 0), it.getLong("pc", 0))
        }

        fun save(context: Context, phone: Long?, pc: Long?) {
            val next = load(context).with(LocalDate.now(), phone, pc)
            prefs(context).edit().putString("monday", next.monday).putLong("phone", next.phone).putLong("pc", next.pc).apply()
        }

        private fun prefs(context: Context) = context.getSharedPreferences("week", Context.MODE_PRIVATE)
    }
}
