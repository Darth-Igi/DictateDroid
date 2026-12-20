/*
 * Keys.kt
 * Implements the keys used throughout the app
 * This object hosts all keys used to control DictateDroid state
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid


/*
 * Keys object
 */
object Keys {

    // shared preferences
    const val PREFERENCES_FILE_NAME_SUFFIX: String = "_preferences"

    // preference keys
    const val PREF_DYNAMIC_COLORS: String = "prefDynamicColors"
    const val PREF_THEME_SELECTION: String = "prefThemeSelection"
    const val PREF_AUTO_DETECT_LANGUAGE: String = "prefAutoDetectLanguage"
    const val PREF_LANGUAGE_ONE: String = "prefLanguageOne"
    const val PREF_LANGUAGE_TWO: String = "prefLanguageTwo"
    const val PREF_MODEL_URI: String = "prefModelUri"
    const val PREF_MODEL_DISPLAY_NAME: String = "prefModelDisplayName"
    const val PREF_DICTATION_TIMINGS: String = "prefDictationTimings"
    const val PREF_PANEL_GESTURES: String = "prefPanelGestures"

    const val PREF_LLM_MODEL_URI: String = "prefLlmModelUri"
    const val PREF_LLM_MODEL_DISPLAY_NAME: String = "prefLlmModelDisplayName"
    const val PREF_WRITING_MODE: String = "prefWritingMode"
    const val PREF_LLM_MODEL_CHECKSUM: String = "prefLlmModelChecksum"
    const val PREF_LLM_MODEL_CHECKSUM_OF: String = "prefLlmModelChecksumOf"
    const val PREF_REMOVE_FILLER_WORDS: String = "prefRemoveFillerWords"
    const val PREF_CORRECT_CUSTOM_TERMS: String = "prefCorrectCustomTerms"
    const val PREF_FIT_INSERTION: String = "prefFitInsertion"
    const val PREF_GERMAN_VARIANT: String = "prefGermanVariant"
    const val PREF_CUSTOM_TERMS: String = "prefCustomTerms"
    const val PREF_REPLACEMENTS: String = "prefReplacements"

    // preference defaults
    const val DEFAULT_REMOVE_FILLER_WORDS: Boolean = true
    const val DEFAULT_CORRECT_CUSTOM_TERMS: Boolean = true
    const val DEFAULT_FIT_INSERTION: Boolean = true
    const val DEFAULT_AUTO_DETECT_LANGUAGE: Boolean = false
    const val DEFAULT_PANEL_GESTURES: Boolean = true
    const val DEFAULT_LANGUAGE_ONE: String = "en"
    const val DEFAULT_LANGUAGE_TWO: String = "de"

    // curated list of Whisper-supported languages offered in the favourite-language pickers (ISO 639-1 codes)
    // edit this list to change which languages are selectable; display names are derived automatically via Locale
    val SUPPORTED_LANGUAGE_CODES: List<String> = listOf(
        "en", "de", "es", "fr", "it", "pt", "nl", "pl", "ru", "uk",
        "tr", "ar", "hi", "zh", "ja", "ko", "sv", "da", "no", "fi"
    )

    // model file format
    // whisper.cpp GGML_FILE_MAGIC, stored little-endian on disk (first four bytes: 6c 6d 67 67)
    const val GGML_MODEL_MAGIC: Int = 0x67676d6c

    // recording
    // hard cap on a dictation; beyond 30 seconds it is recognized in sections (SpeechSections), mostly while still recording
    const val MAX_RECORDING_SECONDS: Int = 300

    // longer dictations go in word for word: a writing mode would take minutes and outgrow the language model's context
    const val MAX_REWRITE_SECONDS: Int = 120

    // theme states
    const val STATE_THEME_FOLLOW_SYSTEM: String = "stateFollowSystem"
    const val STATE_THEME_LIGHT_MODE: String = "stateLightMode"
    const val STATE_THEME_DARK_MODE: String = "stateDarkMode"

}
