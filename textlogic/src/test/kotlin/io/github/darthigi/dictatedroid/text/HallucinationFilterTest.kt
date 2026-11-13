// Blitztext has no tests for HallucinationFilter; these follow its doc comments.
package io.github.darthigi.dictatedroid.text

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HallucinationFilterTest {
    private val rate = 16_000

    private fun silence(seconds: Double) = FloatArray((seconds * rate).toInt())

    private fun tone(seconds: Double, amplitude: Float = 0.2f) =
        FloatArray((seconds * rate).toInt()) { (amplitude * sin(2 * PI * 220 * it / rate)).toFloat() }

    @Test
    fun creditsAreRecognisedWhateverTheYearOrPunctuation() {
        assertTrue(HallucinationFilter.isCredit("Untertitel im Auftrag des ZDF, 2021"))
        assertTrue(HallucinationFilter.isCredit("Untertitel im Auftrag des ZDF für funk, 2017."))
        assertTrue(HallucinationFilter.isCredit("Untertitel der Amara.org-Community"))
        assertTrue(HallucinationFilter.isCredit("Thanks for watching!"))
        assertFalse(HallucinationFilter.isCredit("Das ZDF sendet heute Untertitel."))
        assertFalse(HallucinationFilter.isCredit(""))
    }

    @Test
    fun doubtfulPhrasesOnlyCountWithoutSpeech() {
        assertTrue(HallucinationFilter.isInvented("Vielen Dank.", longestVoicedRun = 0.1))
        assertFalse(HallucinationFilter.isInvented("Vielen Dank.", longestVoicedRun = 0.8))
        assertFalse(HallucinationFilter.isInvented("Vielen Dank für die Zahlen.", longestVoicedRun = 0.1))
        // a credit is invented even on a recording with speech
        assertTrue(HallucinationFilter.isInvented("Untertitel im Auftrag des ZDF, 2021", longestVoicedRun = 2.0))
    }

    @Test
    fun whisperTextDropsInventedTextAndKeepsDictation() {
        assertNull(HallucinationFilter.whisperText("Thank you.", longestVoicedRun = 0.05))
        assertEquals("", HallucinationFilter.whisperText("Untertitel im Auftrag des ZDF, 2021", longestVoicedRun = 2.0))
        assertEquals("Danke.", HallucinationFilter.whisperText("Danke.", longestVoicedRun = 0.5))
        assertEquals("Wir sehen uns morgen.", HallucinationFilter.whisperText(" Wir sehen uns morgen. ", longestVoicedRun = 1.5))
    }

    @Test
    fun trailingCreditsAreCutOff() {
        assertEquals(
            "Wir sehen uns morgen.",
            HallucinationFilter.removingTrailingCredits("Wir sehen uns morgen. Untertitel im Auftrag des ZDF, 2021."),
        )
        assertEquals(
            "Bis bald.",
            HallucinationFilter.removingTrailingCredits("Bis bald. Vielen Dank fürs Zuschauen! Untertitel der Amara.org-Community"),
        )
        assertEquals("Das ZDF war da.", HallucinationFilter.removingTrailingCredits("Das ZDF war da."))
        assertEquals("", HallucinationFilter.removingTrailingCredits("Thanks for watching."))
    }

    @Test
    fun phraseKeyDropsNumbersAndPunctuation() {
        assertEquals("zdf", HallucinationFilter.phraseKey("ZDF, 2021"))
        assertEquals("danke für s zuschauen", HallucinationFilter.phraseKey("Danke für's Zuschauen!"))
        assertEquals("a1 b", HallucinationFilter.normalized("  A1 – b  "))
    }

    @Test
    fun silenceHasNoSpeech() {
        assertEquals(0.0, HallucinationFilter.longestVoicedRun(silence(1.0)))
        assertTrue(HallucinationFilter.isAccidentalRecording(silence(1.0)))
    }

    @Test
    fun aSpokenStretchCounts() {
        val samples = silence(0.5) + tone(0.6) + silence(0.5)
        val run = HallucinationFilter.longestVoicedRun(samples)
        assertEquals(0.6, run, 0.07)
        assertFalse(HallucinationFilter.hasNoSpeech(run))
        assertFalse(HallucinationFilter.isAccidentalRecording(samples))
    }

    @Test
    fun aClickIsNoWord() {
        val samples = silence(0.5) + tone(0.03) + silence(0.5)
        assertTrue(HallucinationFilter.hasNoSpeech(HallucinationFilter.longestVoicedRun(samples)))
        assertTrue(HallucinationFilter.isAccidentalRecording(samples))
    }

    @Test
    fun shortGapsAreBridgedLongOnesAreNot() {
        val bridged = tone(0.2) + silence(0.05) + tone(0.2)
        assertTrue(HallucinationFilter.longestVoicedRun(silence(0.3) + bridged + silence(0.3)) > 0.4)
        val split = tone(0.2) + silence(0.3) + tone(0.2)
        assertTrue(HallucinationFilter.longestVoicedRun(silence(0.3) + split + silence(0.3)) < 0.3)
    }

    @Test
    fun quietSpeechAboveTheNoiseFloorCounts() {
        // speech at about -46 dBFS over a floor of about -70 dBFS: below the loud level, 24 dB above the floor
        val floor = FloatArray(rate) { if (it % 2 == 0) 0.0003f else -0.0003f }
        val quiet = tone(0.5, amplitude = 0.007f)
        val samples = floor + quiet + floor
        assertTrue(HallucinationFilter.longestVoicedRun(samples) > 0.4)
        // a steady hum stays at its own floor and is no speech
        val hum = tone(2.0, amplitude = 0.004f)
        assertTrue(HallucinationFilter.hasNoSpeech(HallucinationFilter.longestVoicedRun(hum)))
    }

    @Test
    fun longQuietRecordingsAreNeverAccidental() {
        assertFalse(HallucinationFilter.isAccidentalRecording(silence(3.5)))
    }
}
