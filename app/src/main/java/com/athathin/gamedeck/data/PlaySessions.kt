package com.athathin.gamedeck.data

import kotlinx.serialization.Serializable

/** One play session of a phone game: when it came to the front, and for how long it stayed there. */
@Serializable
data class PlaySession(val packageName: String, val startMillis: Long, val seconds: Long)

/** A game came to the front ([foreground] = true) or left it, at [timeMillis]. */
data class FrontEvent(val packageName: String, val timeMillis: Long, val foreground: Boolean)

/**
 * Turns Android's "came to the front" / "left the front" events into play sessions. A game that leaves the front and comes
 * back within [joinGapMs] (a notification pulled down, switching to another of its own screens) is one session. Games still
 * in front at the end are returned as [StillOpen], to be finished on the next sync.
 */
object PlaySessions {
    data class Result(val sessions: List<PlaySession>, val stillOpen: Map<String, Long>)

    fun build(
        events: List<FrontEvent>,
        openBefore: Map<String, Long> = emptyMap(),
        joinGapMs: Long = 30_000,
        minSeconds: Long = 5,
    ): Result {
        val open = openBefore.toMutableMap()          // package -> session start
        val closedAt = mutableMapOf<String, Long>()   // package -> when it left the front (may still be joined)
        val starts = mutableMapOf<String, Long>()     // package -> start of the session that left the front
        val sessions = mutableListOf<PlaySession>()

        fun finish(pkg: String) {
            val start = starts.remove(pkg) ?: return
            val end = closedAt.remove(pkg) ?: return
            val seconds = (end - start) / 1000
            if (seconds >= minSeconds) sessions += PlaySession(pkg, start, seconds)
        }

        for (event in events.sortedBy { it.timeMillis }) {
            val pkg = event.packageName
            if (event.foreground) {
                if (pkg in open) continue
                val leftAt = closedAt[pkg]
                if (leftAt != null && event.timeMillis - leftAt <= joinGapMs) {
                    open[pkg] = starts.remove(pkg)!!   // back soon enough: the same session goes on
                    closedAt.remove(pkg)
                } else {
                    finish(pkg)
                    open[pkg] = event.timeMillis
                }
            } else {
                val start = open.remove(pkg) ?: continue
                finish(pkg)
                starts[pkg] = start
                closedAt[pkg] = event.timeMillis
            }
        }
        for (pkg in closedAt.keys.toList()) finish(pkg)

        return Result(sessions.sortedBy { it.startMillis }, open)
    }
}
