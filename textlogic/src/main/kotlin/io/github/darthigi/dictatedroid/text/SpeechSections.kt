/*
 * SpeechSections.kt
 * Splits a long dictation into sections the speech models handle well: at most about 28 seconds
 * each, cut in the quietest moment (a pause between words), never in the middle of a word if
 * there is a pause at all.
 */
package io.github.darthigi.dictatedroid.text

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object SpeechSections {
    const val SAMPLE_RATE: Int = 16_000

    /** A section is never shorter than this, unless it is the last one. */
    const val SHORTEST_SECONDS: Double = 20.0

    /** A section is never longer than this: Whisper reads 30-second windows, Parakeet's memory grows fast. */
    const val LONGEST_SECONDS: Double = 28.0

    /* Loudness is judged in 30 ms frames, the pause over 300 ms */
    private const val FRAME_SECONDS: Double = 0.03
    private const val PAUSE_FRAMES: Int = 10

    private val shortest: Int = (SHORTEST_SECONDS * SAMPLE_RATE).toInt()
    private val longest: Int = (LONGEST_SECONDS * SAMPLE_RATE).toInt()
    private val frameLength: Int = (FRAME_SECONDS * SAMPLE_RATE).toInt()

    /**
     * Where the section that starts at [start] ends, looking at [samples] up to [end].
     *
     * While recording ([final] false) a section is only cut once more than [LONGEST_SECONDS]
     * are waiting, so there is a choice of pauses; otherwise null. At the end ([final] true)
     * a remainder of up to [LONGEST_SECONDS] is the last section.
     */
    fun nextCut(samples: FloatArray, start: Int, end: Int, final: Boolean): Int? {
        val stop: Int = min(end, samples.size)
        if (start >= stop) return null
        if (stop - start <= longest) return if (final) stop else null
        val from: Int = start + shortest
        val to: Int = start + longest
        val frames: Int = (to - from) / frameLength
        if (frames <= PAUSE_FRAMES) return to
        val levels = FloatArray(frames) { index -> rms(samples, from + index * frameLength, frameLength) }
        // the quietest 300 ms stretch; ties go to the later one, so sections stay long
        var window = 0f
        for (index in 0 until PAUSE_FRAMES) window += levels[index]
        var best: Float = window
        var bestStart = 0
        for (index in PAUSE_FRAMES until frames) {
            window += levels[index] - levels[index - PAUSE_FRAMES]
            if (window <= best) {
                best = window
                bestStart = index - PAUSE_FRAMES + 1
            }
        }
        // cut in the middle of the pause
        return from + (bestStart + PAUSE_FRAMES / 2) * frameLength
    }

    /** All section ends from [start] to the end of [samples], for audio that is complete. */
    fun cuts(samples: FloatArray, start: Int = 0): List<Int> {
        val result = ArrayList<Int>()
        var position: Int = start
        while (true) {
            val cut: Int = nextCut(samples, position, samples.size, final = true) ?: break
            result.add(cut)
            position = cut
        }
        return result
    }

    private fun rms(samples: FloatArray, from: Int, length: Int): Float {
        val until: Int = min(samples.size, from + length)
        if (until <= from) return 0f
        var sum = 0.0
        for (index in from until until) sum += samples[index] * samples[index]
        return sqrt(sum / max(1, until - from)).toFloat()
    }
}
