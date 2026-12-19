/*
 * PreferencesHelper.kt
 * Implements the PreferencesHelper object
 * A PreferencesHelper provides helper methods for saving and loading values from shared preferences
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid.helpers

import android.content.Context
import android.content.SharedPreferences
import io.github.darthigi.dictatedroid.Keys
import io.github.darthigi.dictatedroid.R


/*
 * PreferencesHelper object
 */
object PreferencesHelper {

    /* The sharedPreferences object to be initialized */
    private lateinit var sharedPreferences: SharedPreferences

    /* Initialize a single sharedPreferences object when the app is launched */
    fun Context.initPreferences() {
        sharedPreferences = getSharedPreferences("$packageName${Keys.PREFERENCES_FILE_NAME_SUFFIX}", Context.MODE_PRIVATE)
    }

    /* Registers a listener for shared-preferences changes */
    fun registerPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        sharedPreferences.registerOnSharedPreferenceChangeListener(listener)
    }

    /* Unregisters a shared-preferences change listener */
    fun unregisterPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        sharedPreferences.unregisterOnSharedPreferenceChangeListener(listener)
    }

    /* Loads whether dynamic colors are enabled */
    fun loadDynamicColorsEnabled(): Boolean {
        return sharedPreferences.getBoolean(Keys.PREF_DYNAMIC_COLORS, false)
    }

    /* Saves whether dynamic colors are enabled */
    fun saveDynamicColorsEnabled(enabled: Boolean) {
        sharedPreferences.edit()
            .putBoolean(Keys.PREF_DYNAMIC_COLORS, enabled)
            .apply()
    }

    /* Loads the currently selected app theme */
    fun loadThemeSelection(): String {
        return sharedPreferences.getString(Keys.PREF_THEME_SELECTION, Keys.STATE_THEME_FOLLOW_SYSTEM) ?: Keys.STATE_THEME_FOLLOW_SYSTEM
    }

    /* Returns a human-readable label for the selected app theme */
    fun getCurrentTheme(context: Context): String {
        return when (loadThemeSelection()) {
            Keys.STATE_THEME_LIGHT_MODE -> context.getString(R.string.pref_theme_selection_mode_light)
            Keys.STATE_THEME_DARK_MODE -> context.getString(R.string.pref_theme_selection_mode_dark)
            else -> context.getString(R.string.pref_theme_selection_mode_device_default)
        }
    }

    /* Loads whether the panel gestures (cursor swipe, double tap) are enabled */
    fun loadPanelGesturesEnabled(): Boolean {
        return sharedPreferences.getBoolean(Keys.PREF_PANEL_GESTURES, Keys.DEFAULT_PANEL_GESTURES)
    }

    /* Loads whether automatic language detection is enabled */
    fun loadAutoDetectLanguage(): Boolean {
        return sharedPreferences.getBoolean(Keys.PREF_AUTO_DETECT_LANGUAGE, Keys.DEFAULT_AUTO_DETECT_LANGUAGE)
    }

    /* Loads the first favourite language (ISO 639-1 code) */
    fun loadLanguageOne(): String {
        return sharedPreferences.getString(Keys.PREF_LANGUAGE_ONE, Keys.DEFAULT_LANGUAGE_ONE) ?: Keys.DEFAULT_LANGUAGE_ONE
    }

    /* Loads the second favourite language (ISO 639-1 code) */
    fun loadLanguageTwo(): String {
        return sharedPreferences.getString(Keys.PREF_LANGUAGE_TWO, Keys.DEFAULT_LANGUAGE_TWO) ?: Keys.DEFAULT_LANGUAGE_TWO
    }

    /* Saves the picked model file's URI and display name */
    fun saveModel(uri: String, displayName: String) {
        sharedPreferences.edit()
            .putString(Keys.PREF_MODEL_URI, uri)
            .putString(Keys.PREF_MODEL_DISPLAY_NAME, displayName)
            .apply()
    }

    /* Loads the picked model file's URI (empty string if no model is selected) */
    fun loadModelUri(): String {
        return sharedPreferences.getString(Keys.PREF_MODEL_URI, "") ?: ""
    }

    /* Loads the picked model file's display name (empty string if no model is selected) */
    fun loadModelDisplayName(): String {
        return sharedPreferences.getString(Keys.PREF_MODEL_DISPLAY_NAME, "") ?: ""
    }

    /* Saves the figures of the last dictations (see DictationTimings) */
    fun saveDictationTimings(stored: String) {
        sharedPreferences.edit().putString(Keys.PREF_DICTATION_TIMINGS, stored).apply()
    }

    /* Loads the figures of the last dictations, empty when there were none */
    fun loadDictationTimings(): String {
        return sharedPreferences.getString(Keys.PREF_DICTATION_TIMINGS, "") ?: ""
    }

    /* Loads whether hesitation sounds ("äh", "ähm") are removed from a transcript */
    fun loadRemoveFillerWords(): Boolean {
        return sharedPreferences.getBoolean(Keys.PREF_REMOVE_FILLER_WORDS, Keys.DEFAULT_REMOVE_FILLER_WORDS)
    }

    /* Loads whether misheard words are corrected to the user's custom terms */
    fun loadCorrectCustomTerms(): Boolean {
        return sharedPreferences.getBoolean(Keys.PREF_CORRECT_CUSTOM_TERMS, Keys.DEFAULT_CORRECT_CUSTOM_TERMS)
    }

    /* Loads whether a dictation is fitted to the text around the cursor (spaces, capitals) */
    fun loadFitInsertion(): Boolean {
        return sharedPreferences.getBoolean(Keys.PREF_FIT_INSERTION, Keys.DEFAULT_FIT_INSERTION)
    }

    /* Loads how German is written: "automatic", "standard" or "swiss" (GermanVariant raw values) */
    fun loadGermanVariant(): String {
        return sharedPreferences.getString(Keys.PREF_GERMAN_VARIANT, null) ?: "automatic"
    }

    /* Loads the custom terms as the text the user edits: one term per line */
    fun loadCustomTermsText(): String {
        return sharedPreferences.getString(Keys.PREF_CUSTOM_TERMS, "") ?: ""
    }

    /* Loads the fixed replacements as the text the user edits: one "spoken = written" rule per line */
    fun loadReplacementsText(): String {
        return sharedPreferences.getString(Keys.PREF_REPLACEMENTS, "") ?: ""
    }

    /* Saves the picked language-model file's URI and display name (empty strings forget it) */
    fun saveLlmModel(uri: String, displayName: String) {
        sharedPreferences.edit()
            .putString(Keys.PREF_LLM_MODEL_URI, uri)
            .putString(Keys.PREF_LLM_MODEL_DISPLAY_NAME, displayName)
            .apply()
    }

    /* Loads the picked language-model file's URI (empty string if none is selected) */
    fun loadLlmModelUri(): String {
        return sharedPreferences.getString(Keys.PREF_LLM_MODEL_URI, "") ?: ""
    }

    /* Loads the picked language-model file's display name (empty string if none is selected) */
    fun loadLlmModelDisplayName(): String {
        return sharedPreferences.getString(Keys.PREF_LLM_MODEL_DISPLAY_NAME, "") ?: ""
    }

    /* Saves the SHA-256 of the language-model file, together with which file (URI and size) it belongs to */
    fun saveLlmModelChecksum(uri: String, identity: String, checksum: String) {
        sharedPreferences.edit()
            .putString(Keys.PREF_LLM_MODEL_CHECKSUM, checksum)
            .putString(Keys.PREF_LLM_MODEL_CHECKSUM_OF, "$identity $uri")
            .apply()
    }

    /* Loads the stored SHA-256 if it belongs to this file (same URI, size and modification time), else
       null — values stored by 0.5.2 and earlier (size and URI only) no longer match and are computed anew */
    fun loadLlmModelChecksum(uri: String, identity: String): String? {
        if (sharedPreferences.getString(Keys.PREF_LLM_MODEL_CHECKSUM_OF, null) != "$identity $uri") return null
        return sharedPreferences.getString(Keys.PREF_LLM_MODEL_CHECKSUM, null)
    }

    fun forgetLlmModelChecksum() {
        sharedPreferences.edit().remove(Keys.PREF_LLM_MODEL_CHECKSUM).remove(Keys.PREF_LLM_MODEL_CHECKSUM_OF).apply()
    }

    /* Saves the writing mode chosen on the keyboard (WritingMode raw value) */
    fun saveWritingMode(rawValue: String) {
        sharedPreferences.edit().putString(Keys.PREF_WRITING_MODE, rawValue).apply()
    }

    /* Loads the writing mode chosen on the keyboard (WritingMode raw value), word for word by default */
    fun loadWritingMode(): String {
        return sharedPreferences.getString(Keys.PREF_WRITING_MODE, null) ?: "verbatim"
    }

}
