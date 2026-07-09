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


package org.y20k.voxscribe.helpers

import android.content.Context
import android.content.SharedPreferences
import org.y20k.voxscribe.Keys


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

}
