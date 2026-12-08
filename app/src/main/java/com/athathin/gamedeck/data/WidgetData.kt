package com.athathin.gamedeck.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.time.LocalDate

/**
 * The play time as last known, kept for the home screen widgets. The phone's days and the PC's stats are kept apart: the
 * PC's stay as they were while it can't be reached. [pcDate] is the day the PC said them.
 */
@Serializable
data class WidgetData(val phoneDays: Map<String, Long> = emptyMap(), val pc: Stats? = null, val pcDate: String? = null) {
    /** The phone's and the PC's together, as of [today] (what the PC said on an earlier day only counts as far as it still can). */
    fun stats(today: LocalDate): CombinedStats {
        val said = pcDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val current = if (pc == null || said == today) pc else pc.copy(
            streakDays = 0,   // (counted again from its days)
            thisWeekSeconds = if (said != null && Background.mondayOf(said) == Background.mondayOf(today)) pc.thisWeekSeconds else 0,
        )
        val phone = phoneDays.mapNotNull { (date, seconds) -> runCatching { LocalDate.parse(date) to seconds }.getOrNull() }.toMap()
        return CombinedStats.build(current, emptyList(), phone, today)
    }

    companion object {
        fun load(context: Context): WidgetData =
            prefs(context).getString("data", null)?.let { runCatching { json.decodeFromString<WidgetData>(it) }.getOrNull() }
                ?: WidgetData()

        /** Newer numbers (null: not known now, the old one stays). [noPc]: no PC is paired, so none of a PC's time counts. */
        fun save(context: Context, phoneDays: Map<LocalDate, Long>?, pc: Stats?, noPc: Boolean = false) {
            var data = load(context)
            if (phoneDays != null) data = data.copy(phoneDays = phoneDays.mapKeys { it.key.toString() })
            if (pc != null) data = data.copy(pc = pc, pcDate = LocalDate.now().toString())
            if (noPc) data = data.copy(pc = null, pcDate = null)
            prefs(context).edit().putString("data", json.encodeToString(data)).apply()
        }

        private fun prefs(context: Context) = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    }
}
