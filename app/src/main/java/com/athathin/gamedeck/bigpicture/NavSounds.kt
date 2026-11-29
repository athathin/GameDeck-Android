package com.athathin.gamedeck.bigpicture

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.athathin.gamedeck.data.AppSettings
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

enum class NavSound { Move, Select, Back, Launch, Enter, Exit }

/**
 * Big Picture's small sounds, the PC's very notes: a soft tick when the selection moves, a brighter blip for "select", a lower
 * one for "back", a rising chord when a game starts, and a three-note chime when Big Picture opens / closes. Made out of sine
 * waves (no sound files to ship) and played as the app's own sound (media volume).
 */
object NavSounds {
    private const val SampleRate = 22050

    /** How long the launch sound takes: Big Picture waits this long before the game opens. */
    const val LaunchMilliseconds = 650L

    private val tracks = mutableMapOf<NavSound, AudioTrack>()

    fun play(sound: NavSound) {
        if (!AppSettings.navSounds) return
        runCatching {
            if (sound in setOf(NavSound.Launch, NavSound.Enter, NavSound.Exit))   // these stand alone: nothing rings over them
                tracks.filterKeys { it != sound }.values.forEach { runCatching { it.stop() } }

            val track = tracks.getOrPut(sound) { build(sound) }
            track.setVolume(AppSettings.soundVolume)   // (read each time: a change in Settings is heard at once)
            track.stop()
            track.reloadStaticData()
            track.play()
        }.onFailure { tracks.remove(sound)?.let { runCatching { it.release() } } }   // (next time from a fresh one)
    }

    /** Lets go of the sound players (Big Picture closed). */
    fun release() {
        tracks.values.forEach { runCatching { it.release() } }
        tracks.clear()
    }

    private fun build(sound: NavSound): AudioTrack {
        val samples = samples(sound)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
        track.write(samples, 0, samples.size)
        return track
    }

    /** The notes of each sound (frequency in Hz, length in ms) and its loudness: the same as on the PC. */
    internal fun notes(sound: NavSound): Pair<List<Pair<Double, Int>>, Double> = when (sound) {
        NavSound.Move -> listOf(440.0 to 70) to 0.45
        NavSound.Select -> listOf(330.0 to 80, 494.0 to 130) to 0.55
        NavSound.Back -> listOf(392.0 to 80, 294.0 to 130) to 0.50
        NavSound.Launch -> listOf(262.0 to 110, 330.0 to 110, 392.0 to 110, 523.0 to 260) to 0.55
        NavSound.Enter -> listOf(294.0 to 90, 440.0 to 90, 587.0 to 260) to 0.50
        NavSound.Exit -> listOf(587.0 to 90, 440.0 to 90, 294.0 to 260) to 0.50
    }

    /** 16-bit mono samples: each note with a soft start and a fade-out (no click between notes). */
    internal fun samples(sound: NavSound): ShortArray {
        val (notes, volume) = notes(sound)
        val data = ArrayList<Short>()
        for ((frequency, milliseconds) in notes) {
            val count = SampleRate * milliseconds / 1000
            var phase = 0.0
            for (i in 0 until count) {
                val t = i.toDouble() / count
                phase += 2 * PI * frequency / SampleRate
                val tone = sin(phase) + 0.25 * sin(2 * phase)   // a touch of the octave above: rounder than a bare sine
                val fade = (1 - t).pow(1.5)
                val attack = min(1.0, i / 120.0)
                data.add((tone / 1.25 * fade * attack * volume * Short.MAX_VALUE).toInt().toShort())
            }
        }
        return data.toShortArray()
    }
}
