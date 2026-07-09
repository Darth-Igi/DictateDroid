/*
 * SettingsFragment.kt
 * Implements the SettingsFragment fragment
 * A SettingsFragment displays the user accessible settings of the app
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package org.y20k.voxscribe

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale


/*
 * SettingsFragment class
 */
class SettingsFragment: PreferenceFragmentCompat () {

    /* Overrides onCreatePreferences from PreferenceFragmentCompat */
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = preferenceManager.context
        val screen = preferenceManager.createPreferenceScreen(context)

        // category: speech recognition
        val speechCategory = PreferenceCategory(context).apply {
            title = getString(R.string.pref_speech_recognition_category_title)
        }
        screen.addPreference(speechCategory)

        // mode toggle: automatic detection (on) vs two favourite languages (off, the default)
        val autoDetectSwitch = SwitchPreferenceCompat(context).apply {
            key = Keys.PREF_AUTO_DETECT_LANGUAGE
            title = getString(R.string.pref_auto_detect_language_title)
            summary = getString(R.string.pref_auto_detect_language_summary)
            setDefaultValue(Keys.DEFAULT_AUTO_DETECT_LANGUAGE)
        }
        speechCategory.addPreference(autoDetectSwitch)

        // language pickers: values are the curated codes from Keys, names derived via Locale
        val languageCodes = Keys.SUPPORTED_LANGUAGE_CODES.toTypedArray()
        val languageNames = Keys.SUPPORTED_LANGUAGE_CODES.map { code ->
            Locale.forLanguageTag(code).displayLanguage.replaceFirstChar { it.uppercase() }
        }.toTypedArray()

        val languageOne = ListPreference(context).apply {
            key = Keys.PREF_LANGUAGE_ONE
            title = getString(R.string.pref_language_one_title)
            entries = languageNames
            entryValues = languageCodes
            setDefaultValue(Keys.DEFAULT_LANGUAGE_ONE)
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        }
        speechCategory.addPreference(languageOne)

        val languageTwo = ListPreference(context).apply {
            key = Keys.PREF_LANGUAGE_TWO
            title = getString(R.string.pref_language_two_title)
            entries = languageNames
            entryValues = languageCodes
            setDefaultValue(Keys.DEFAULT_LANGUAGE_TWO)
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        }
        speechCategory.addPreference(languageTwo)

        // language pickers are usable only in favourite-languages mode (switch off)
        val setLanguagePickersEnabled = { autoDetect: Boolean ->
            languageOne.isEnabled = !autoDetect
            languageTwo.isEnabled = !autoDetect
        }
        setLanguagePickersEnabled(autoDetectSwitch.isChecked)
        autoDetectSwitch.setOnPreferenceChangeListener { _, newValue ->
            setLanguagePickersEnabled(newValue as Boolean)
            true
        }

        // category: model
        val modelCategory = PreferenceCategory(context).apply {
            title = getString(R.string.pref_model_category_title)
        }
        screen.addPreference(modelCategory)

        // info action: download guidance (the model picker itself arrives in P3.1)
        val modelInfo = Preference(context).apply {
            title = getString(R.string.pref_model_info_title)
            summary = getString(R.string.pref_model_info_summary)
            isPersistent = false
            setOnPreferenceClickListener {
                showModelInfoDialog()
                true
            }
        }
        modelCategory.addPreference(modelInfo)

        // A future "Post-processing" category (V2 seam) slots in here, below the
        // speech-recognition category — see PROJECT_BRIEF "Future work". Not built in V1.

        preferenceScreen = screen
    }

    /* Shows a dialog with Whisper model download guidance */
    private fun showModelInfoDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.model_info_dialog_title)
            .setMessage(R.string.model_info_dialog_message)
            .setPositiveButton(R.string.model_info_open_button) { _, _ ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.model_info_url)))
                runCatching { startActivity(intent) }
            }
            .setNegativeButton(R.string.dialog_button_close, null)
            .show()
    }

}
