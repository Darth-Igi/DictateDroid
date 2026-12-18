/*
 * TranscriptProcessor.kt
 * Implements the TranscriptProcessor object
 * A TranscriptProcessor is the single seam between a produced transcript and the text committed to the field
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid

import io.github.darthigi.dictatedroid.helpers.PreferencesHelper
import io.github.darthigi.dictatedroid.text.DictionaryText
import io.github.darthigi.dictatedroid.text.GermanVariant
import io.github.darthigi.dictatedroid.text.HallucinationFilter
import io.github.darthigi.dictatedroid.text.SpeechEngine
import io.github.darthigi.dictatedroid.text.TranscriptPostProcessor
import java.util.Locale


/*
 * TranscriptProcessor object
 */
object TranscriptProcessor {

    /* Drops text Whisper invented on a recording without speech ("Thank you.", subtitle credits),
       learnt from its training on subtitles. Returns the remaining text, empty when nothing real was
       said. Parakeet does not invent such phrases: its text is kept as it is. */
    fun withoutHallucinations(transcript: String, samples: FloatArray, engine: SpeechEngine): String {
        if (engine == SpeechEngine.PARAKEET) return transcript
        val longestVoicedRun: Double = HallucinationFilter.longestVoicedRun(samples)
        return HallucinationFilter.whisperText(transcript, longestVoicedRun) ?: ""
    }

    /* Cleans a transcript before it is committed to the focused field: hesitation sounds, the user's fixed
       replacements and custom terms, dictated e-mail addresses and times, stutters, and Swiss spelling if set.
       This is the single insertion seam for text post-processing — all of it lives in the :textlogic module
       (ported from Blitztext), which has no Android dependency and is covered by unit tests.
       language is the ISO code the dictation was transcribed in, or null when whisper detected it itself. */
    fun process(transcript: String, language: String?): String {
        val postProcessor = TranscriptPostProcessor(
            customTerms = customTerms(),
            replacements = DictionaryText.parseReplacements(PreferencesHelper.loadReplacementsText()),
            correctCustomTerms = PreferencesHelper.loadCorrectCustomTerms(),
            removeFillerWords = PreferencesHelper.loadRemoveFillerWords(),
            language = language ?: TranscriptPostProcessor.automaticLanguage,
            swissSpelling = usesSwissSpelling()
        )
        return postProcessor.process(transcript)
    }

    /* The user's custom terms: names and words to be written exactly like this */
    fun customTerms(): List<String> = DictionaryText.parseTerms(PreferencesHelper.loadCustomTermsText())

    /* Whether German is written the Swiss way (ss for ß): as set, or following the system language */
    fun usesSwissSpelling(): Boolean {
        val systemLocale: Locale = Locale.getDefault()
        val variant: GermanVariant = GermanVariant.fromRawValue(PreferencesHelper.loadGermanVariant())
        return variant.isSwiss(systemIsSwiss = GermanVariant.isSwiss(systemLocale, listOf(systemLocale.toLanguageTag())))
    }

}
