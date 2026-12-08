package com.athathin.gamedeck.data

import kotlinx.serialization.Serializable

/** The answers of GameDeck on the PC (RemoteServer.cs). Unknown fields are ignored, so newer GameDecks stay readable. */

@Serializable
data class PcInfo(
    val app: String = "",
    val api: Int = 0,
    val beta: Boolean = false,
    val version: String = "",
    val pc: String = "",
    val port: Int = 0,
    val tls: Boolean = false,
    /** Its certificate's fingerprint (newer GameDecks): finds the paired PC even when two PCs have the same name. */
    val fingerprint: String? = null,
)

@Serializable
data class PairAnswer(val token: String, val pc: String = "")

@Serializable
data class Game(
    val id: String,
    val name: String,
    val source: String = "",
    val playtimeSeconds: Long = 0,
    val lastPlayedUtc: String? = null,
    val addedUtc: String? = null,
    val favorite: Boolean = false,
    val rating: Int = 0,
    val status: String? = null,
    val genres: List<String> = emptyList(),
    val sizeBytes: Long? = null,
    val achievements: String? = null,
    val leftOff: String? = null,
    /** The Android package of one of the phone's own games; null for a game on the PC. Never sent by the PC. */
    val packageName: String? = null,
    /** The PC it is on (its certificate's fingerprint), set by the phone; null for the phone's own games. Never sent by the PC. */
    val pc: String? = null,
) {
    /** A game installed on this phone (started here), not on the PC. */
    val onPhone: Boolean get() = packageName != null

    /** Tells games apart on screen: the same game on two PCs is two entries (each started on its own PC). */
    val key: String get() = if (pc != null) "$pc/$id" else id
}

/** Where a PC can be woken (Wake-on-LAN): a network card's hardware address and its network's broadcast address. */
@Serializable
data class WakeTarget(val mac: String, val broadcast: String? = null, val wired: Boolean = true)

@Serializable
data class WakeAnswer(val targets: List<WakeTarget> = emptyList())

@Serializable
data class ResultAnswer(val result: String? = null, val seconds: Int = 0, val error: String? = null)

@Serializable
data class Library(val games: List<Game> = emptyList())

@Serializable
data class History(val sessions: Int = 0, val averageSeconds: Long = 0, val longestSeconds: Long = 0, val daysPlayed: Int = 0)

@Serializable
data class SessionLine(val `when`: String = "", val duration: String = "")

@Serializable
data class GameDetails(
    val game: Game,
    val description: String? = null,
    val developers: List<String>? = null,
    val publishers: List<String>? = null,
    val released: String? = null,
    val metacritic: Int? = null,
    val notes: String? = null,
    val history: History? = null,
    val recentSessions: List<SessionLine> = emptyList(),
)

@Serializable
data class NowPlaying(val playing: Boolean = false, val id: String? = null, val name: String? = null, val sinceUtc: String? = null)

/** One picture of the PC's Media tab: its id there, the game it is of (null: none) and when it was taken. */
@Serializable
data class Screenshot(val id: String, val game: String? = null, val takenUtc: String = "")

@Serializable
data class Screenshots(val shots: List<Screenshot> = emptyList())

/** A change to a PC game, sent to its PC: only what is set (empty notes remove them). */
@Serializable
data class GameEdit(val favorite: Boolean? = null, val rating: Int? = null, val status: String? = null, val notes: String? = null) {
    companion object {
        const val MAX_NOTES = 2000   // (the PC takes no longer ones)
    }
}

@Serializable
data class DaySeconds(val date: String, val seconds: Long)

@Serializable
data class TopGame(val id: String, val name: String, val seconds: Long)

@Serializable
data class Stats(
    val games: Int = 0,
    val gamesPlayed: Int = 0,
    val totalSeconds: Long = 0,
    val thisWeekSeconds: Long = 0,
    val streakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val lastDays: List<DaySeconds> = emptyList(),
    val mostPlayed: List<TopGame> = emptyList(),
)

@Serializable
data class NameSeconds(val name: String, val seconds: Long)

/** One week on the PC (and the week before), for the weekly recap: seconds per day and the week's most played games. */
@Serializable
data class WeekAnswer(val days: List<DaySeconds> = emptyList(), val top: List<NameSeconds> = emptyList())

/** One phone session as the PC takes it: the game (the app's package), its name, when it started (UTC, ISO) and how long. */
@Serializable
data class SyncSession(val game: String, val name: String, val startUtc: String, val seconds: Long)

@Serializable
data class SessionsUpload(val sessions: List<SyncSession>)

@Serializable
data class SessionsAnswer(val received: Int = 0, val added: Int = 0, val error: String? = null)

@Serializable
data class LaunchAnswer(val result: String? = null, val error: String? = null)

@Serializable
data class ErrorAnswer(val error: String? = null)

/** "45 min", "12 h 30 min", "< 1 min", or "Not played". */
fun formatPlaytime(seconds: Long): String = when {
    seconds <= 0 -> "Not played"
    seconds < 60 -> "< 1 min"
    seconds < 3600 -> "${seconds / 60} min"
    else -> "${seconds / 3600} h ${seconds % 3600 / 60} min"
}
