package io.github.darthigi.dictatedroid.text

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpeechSectionsTest {
    private val rate = SpeechSections.SAMPLE_RATE

    /* "Speech": a loud tone, with silent pauses at the given seconds (each 0.5 s long) */
    private fun speech(seconds: Double, pausesAt: List<Double> = emptyList()): FloatArray {
        val samples = FloatArray((seconds * rate).toInt()) { index -> (0.3 * sin(2 * PI * 220 * index / rate)).toFloat() }
        for (pause in pausesAt) {
            val from = (pause * rate).toInt()
            for (index in from until minOf(samples.size, from + rate / 2)) samples[index] = 0f
        }
        return samples
    }

    @Test
    fun aShortDictationIsOneSection() {
        val samples = speech(12.0)
        assertNull(SpeechSections.nextCut(samples, 0, samples.size, final = false), "not cut while recording")
        assertEquals(listOf(samples.size), SpeechSections.cuts(samples))
        // exactly the longest section is still one
        val longest = speech(SpeechSections.LONGEST_SECONDS)
        assertEquals(listOf(longest.size), SpeechSections.cuts(longest))
    }

    @Test
    fun aLongDictationIsCutInAPause() {
        val samples = speech(40.0, pausesAt = listOf(23.0))
        val cut = SpeechSections.nextCut(samples, 0, samples.size, final = false)!!
        assertTrue(cut in (23.0 * rate).toInt()..(23.5 * rate).toInt(), "cut at ${cut / rate.toDouble()} s, pause at 23–23.5 s")
        val cuts = SpeechSections.cuts(samples)
        assertEquals(2, cuts.size)
        assertEquals(samples.size, cuts.last())
    }

    @Test
    fun withoutAPauseTheSectionStaysWithinTheLimits() {
        val samples = speech(70.0)
        val cuts = SpeechSections.cuts(samples)
        var start = 0
        cuts.dropLast(1).forEach { cut ->
            val length = (cut - start) / rate.toDouble()
            assertTrue(length >= SpeechSections.SHORTEST_SECONDS && length <= SpeechSections.LONGEST_SECONDS, "section of $length s")
            start = cut
        }
        assertEquals(samples.size, cuts.last())
        assertTrue((cuts.last() - start) / rate.toDouble() <= SpeechSections.LONGEST_SECONDS)
    }

    @Test
    fun twoMinutesBecomeSectionsThatCoverEverything() {
        // two minutes, not five: this test also runs on an emulator whose app heap may only grow to 16 MB
        val pauses = (1..24).map { it * 5.0 - 0.7 }
        val samples = speech(120.0, pauses)
        val cuts = SpeechSections.cuts(samples)
        assertTrue(cuts.size in 5..6)
        assertEquals(samples.size, cuts.last())
        assertEquals(cuts.sorted(), cuts)
        // every cut lands in a pause
        cuts.dropLast(1).forEach { cut -> assertEquals(0f, samples[cut]) }
    }

    @Test
    fun whileRecordingTheCutStartsWhereTheLastEnded() {
        val samples = speech(65.0, pausesAt = listOf(22.0, 47.0))
        val first = SpeechSections.nextCut(samples, 0, samples.size, final = false)!!
        val second = SpeechSections.nextCut(samples, first, samples.size, final = false)!!
        assertTrue(second / rate.toDouble() in 47.0..47.5)
        // the rest (about 18 s) waits for the end of the recording
        assertNull(SpeechSections.nextCut(samples, second, samples.size, final = false))
        assertEquals(samples.size, SpeechSections.nextCut(samples, second, samples.size, final = true))
    }
}
