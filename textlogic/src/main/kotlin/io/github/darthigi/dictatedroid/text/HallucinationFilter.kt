/*
 * HallucinationFilter.kt
 * Ported from Blitztext (BlitztextShared/Transcription/HallucinationFilter.swift)
 * Copyright (c) 2026 Blitztext contributors — MIT License, see licenses/BLITZTEXT-LICENSE
 *
 * Deviation from the original: the functions that read an audio file (AVFoundation) are left
 * out. DictateDroid never writes audio to disk; the recorder hands over the samples directly.
 */
package io.github.darthigi.dictatedroid.text

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Drops text the speech models invent: subtitle credits from Whisper's training data
 * ("Untertitel im Auftrag des ZDF, 2021"), doubtful phrases like "Thank you." on a recording
 * with hardly any speech, and anything at all on a short dictation without speech.
 *
 * Whisper's no-speech probability would be the natural gate, but it is unreliable for these
 * cases, so the filter checks whether the recording holds a stretch loud enough and long
 * enough to be a word.
 */
object HallucinationFilter {
    /** Credits and sign-offs that are never meant as dictation. Normalized, without years. */
    val credits: Set<String> = setOf(
        "untertitel im auftrag des zdf",
        "untertitel im auftrag des zdf für funk",
        "untertitelung im auftrag des zdf",
        "untertitelung des zdf",
        "untertitel des zdf",
        "untertitel der amara org community",
        "untertitel von der amara org community",
        "untertitel von amara org",
        "untertitel von stephanie geiges",
        "copyright wdr",
        "copyright swr",
        "vielen dank fürs zuschauen",
        "vielen dank für s zuschauen",
        "danke fürs zuschauen",
        "danke für s zuschauen",
        "abonniert den kanal",
        "bitte abonnieren",
        "abonniere meinen kanal",
        "subtitles by the amara org community",
        "subtitles by amara org",
        "thanks for watching",
        "thank you for watching",
        "thank you so much for watching",
        "please subscribe",
        "like and subscribe",
        "please like and subscribe",
    )

    /**
     * Short phrases people do say, so they only count as invented when the recording holds
     * hardly any speech: Whisper writes them on a cough or a click that passes the speech check.
     */
    val doubtfulPhrases: Set<String> = setOf(
        "vielen dank", "danke", "danke schön", "dankeschön", "tschüss", "tschüs",
        "bis zum nächsten mal", "bis bald", "bis dann", "das war s", "ende",
        "thank you", "thanks", "thank you very much", "you", "bye", "bye bye",
        "okay", "ok", "ja", "hmm", "hm", "mhm",
        "musik", "music", "applaus", "applause", "lachen",
        "swr", "wdr", "zdf", "ard",
    )

    /** Shorter than this, the longest run of speech is no word: a quick "Ja." is one run of
     *  about 0.2 s, a click, a chair or a mic bump gives one or two 30 ms frames. */
    const val minimumVoicedSeconds: Double = 0.15

    /** Below this longest run, a doubtful phrase counts as invented. */
    const val doubtfulBelowSeconds: Double = 0.3

    /** Only dictations shorter than this are checked for speech before a model runs: an
     *  accidental tap. A longer recording may just be quiet (a whisper, a voice across the
     *  room), so it is not thrown away for lack of speech. */
    const val accidentalRecordingSeconds: Double = 3.0

    /** True when the whole transcript is a credit. */
    fun isCredit(text: String): Boolean = phraseKey(text) in credits

    /** True when no run of speech in the recording is long enough to be a word. */
    fun hasNoSpeech(longestVoicedRun: Double): Boolean = longestVoicedRun < minimumVoicedSeconds

    /** True when the whole transcript is a credit, or a doubtful phrase on a recording with
     *  hardly any speech. */
    fun isInvented(text: String, longestVoicedRun: Double): Boolean {
        val key = phraseKey(text)
        if (key.isEmpty()) return false
        if (key in credits) return true
        return longestVoicedRun < doubtfulBelowSeconds && key in doubtfulPhrases
    }

    /**
     * What Whisper's text leaves for a dictation. Null on hardly any speech when the text is
     * invented (a credit or a doubtful phrase on a cough or click), which counts as a dictation
     * without speech. A credit on a recording with speech leaves an empty text instead.
     */
    fun whisperText(text: String, longestVoicedRun: Double): String? {
        if (!isInvented(text, longestVoicedRun)) return removingTrailingCredits(text)
        return if (longestVoicedRun < doubtfulBelowSeconds) null else ""
    }

    /** Longest run of speech in samples (mono, -1..1), in seconds. See [VoicedRunMeter]. */
    fun longestVoicedRun(samples: FloatArray, sampleRate: Double = 16_000.0): Double {
        val meter = VoicedRunMeter(sampleRate)
        meter.add(samples)
        return meter.longestRun
    }

    /**
     * True for a dictation that was an accidental tap: shorter than [accidentalRecordingSeconds]
     * and without a run of speech long enough to be a word. A longer one is never dropped.
     */
    fun isAccidentalRecording(samples: FloatArray, sampleRate: Double = 16_000.0): Boolean {
        if (sampleRate <= 0 || samples.size / sampleRate >= accidentalRecordingSeconds) return false
        return hasNoSpeech(longestVoicedRun(samples, sampleRate))
    }

    /**
     * Runs of speech in audio fed in pieces of any length: 30 ms frames, gaps of up to two
     * frames (60 ms) bridged, so a plosive does not split a word.
     *
     * A frame is speech above about -40 dBFS, or, when that is lower, 15 dB above the noise
     * floor of the recording (its quietest tenth of frames). Never below -60 dBFS, so digital
     * silence and dither are no speech.
     */
    class VoicedRunMeter(private val sampleRate: Double) {
        private val frameLength: Int = max(1, (sampleRate * 0.03).toInt())
        private var frameEnergy = 0f
        private var frameFill = 0

        /* RMS of every finished frame. */
        private val levels = ArrayList<Float>()

        /** Seconds of the longest run so far, including one still going on. */
        val longestRun: Double
            get() = (longestRun(levels, speechLevel(levels)) * frameLength).toDouble() / sampleRate

        fun add(samples: FloatArray) {
            for (sample in samples) {
                frameEnergy += sample * sample
                frameFill++
                if (frameFill == frameLength) {
                    levels.add(sqrt(frameEnergy / frameLength))
                    frameEnergy = 0f
                    frameFill = 0
                }
            }
        }

        companion object {
            const val loudLevel: Float = 0.01f
            const val aboveNoiseFloor: Float = 5.62f
            const val quietestLevel: Float = 0.001f

            /** The RMS a frame must exceed to count as speech. */
            fun speechLevel(levels: List<Float>): Float {
                if (levels.isEmpty()) return loudLevel
                val noiseFloor = levels.sorted()[levels.size / 10]
                return min(loudLevel, max(noiseFloor * aboveNoiseFloor, quietestLevel))
            }

            /** Frames in the longest run above `level`. */
            fun longestRun(levels: List<Float>, level: Float): Int {
                var longest = 0
                var runStart = -1
                var lastVoiced = 0
                for ((index, frame) in levels.withIndex()) {
                    if (frame > level) {
                        if (runStart < 0) runStart = index
                        lastVoiced = index
                    } else if (runStart >= 0 && index - lastVoiced > 2) {
                        longest = max(longest, lastVoiced - runStart + 1)
                        runStart = -1
                    }
                }
                if (runStart >= 0) longest = max(longest, lastVoiced - runStart + 1)
                return longest
            }
        }
    }

    /**
     * Removes credits at the end of a transcript ("... bis morgen. Untertitel im Auftrag
     * des ZDF, 2021.").
     */
    fun removingTrailingCredits(text: String): String {
        var result = text.trim()
        while (true) {
            val cut = trailingCreditStart(result) ?: break
            result = result.substring(0, cut).trim()
        }
        return result
    }

    /* Start of the last one to three sentences when together they are a credit. */
    private fun trailingCreditStart(text: String): Int? {
        if (text.isEmpty()) return null
        for (start in sentenceStarts(text).takeLast(3).asReversed()) {
            if (phraseKey(text.substring(start)) in credits) return start
        }
        return null
    }

    /* Index 0 and every position after ".", "!", "?" or "…" plus whitespace, or after a
       line break. "Amara.org" stays one sentence. */
    private fun sentenceStarts(text: String): List<Int> {
        val starts = mutableListOf(0)
        for (index in text.indices) {
            val character = text[index]
            val next = index + 1
            if (next >= text.length) break
            if (character == '\n' || character == '\r') {
                starts += next
            } else if (character in ".!?…" && text[next].isWhitespace()) {
                starts += next
            }
        }
        return starts
    }

    /** Lowercased letters and digits, everything else becomes a single space. */
    fun normalized(text: String): String {
        val result = StringBuilder()
        var pendingSpace = false
        for (character in text.lowercase()) {
            if (character.isLetterOrDigit()) {
                if (pendingSpace && result.isNotEmpty()) result.append(' ')
                result.append(character)
                pendingSpace = false
            } else {
                pendingSpace = true
            }
        }
        return result.toString()
    }

    /** Like [normalized], without numbers, so "ZDF, 2021" and "ZDF 2017" match "zdf". */
    fun phraseKey(text: String): String =
        normalized(text).split(' ').filter { it.isNotEmpty() && !it.all { c -> c.isDigit() } }.joinToString(" ")
}
