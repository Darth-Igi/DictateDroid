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
import io.github.darthigi.dictatedroid.text.TranscriptPostProcessor
import java.util.Locale


/*
 * TranscriptProcessor object
 */
object TranscriptProcessor {

    /* Drops text the speech model invented on a recording without speech ("Thank you.", subtitle
       credits). Returns the remaining text, empty when nothing real was said. */
    fun withoutHallucinations(transcript: String, samples: FloatArray): String {
        val longestVoicedRun: Double = HallucinationFilter.longestVoicedRun(samples)
        return HallucinationFilter.whisperText(transcript, longestVoicedRun) ?: ""
    }

    /* Cleans a transcript before it is committed to the focused field: hesitation sounds, the user's fixed
       replacements and custom terms, dictated e-mail addresses and times, stutters, and Swiss spelling if set.
       This is the single insertion seam for text post-processing — all of it lives in the :textlogic module
       (ported from Blitztext), which has no Android dependency and is covered by unit tests.
       language is the ISO code the dictation was transcribed in, or null when whisper detected it itself. */
    fun process(transcript: String, language: String?): String {
        val systemLocale: Locale = Locale.getDefault()
        val variant: GermanVariant = GermanVariant.fromRawValue(PreferencesHelper.loadGermanVariant())
        val postProcessor = TranscriptPostProcessor(
            customTerms = DictionaryText.parseTerms(PreferencesHelper.loadCustomTermsText()),
            replacements = DictionaryText.parseReplacements(PreferencesHelper.loadReplacementsText()),
            correctCustomTerms = PreferencesHelper.loadCorrectCustomTerms(),
            removeFillerWords = PreferencesHelper.loadRemoveFillerWords(),
            language = language ?: TranscriptPostProcessor.automaticLanguage,
            swissSpelling = variant.isSwiss(systemIsSwiss = GermanVariant.isSwiss(systemLocale, listOf(systemLocale.toLanguageTag())))
        )
        return postProcessor.process(transcript)
    }

}
