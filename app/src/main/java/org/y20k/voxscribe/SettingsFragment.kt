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
import android.provider.OpenableColumns
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.y20k.voxscribe.helpers.ModelHelper
import org.y20k.voxscribe.helpers.PreferencesHelper
import java.util.Locale


/*
 * SettingsFragment class
 */
class SettingsFragment: PreferenceFragmentCompat () {

    /* The model file preference — its summary reflects the currently picked model */
    private lateinit var modelFilePreference: Preference

    /* Launches the Storage Access Framework picker for the Whisper model file */
    private val modelPickerLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) onModelPicked(uri)
        }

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

        // model file picker: launches SAF, persists the read grant, stores URI + display name
        modelFilePreference = Preference(context).apply {
            title = getString(R.string.pref_model_file_title)
            isPersistent = false
            setOnPreferenceClickListener {
                modelPickerLauncher.launch(arrayOf("*/*"))
                true
            }
        }
        modelCategory.addPreference(modelFilePreference)
        updateModelSummary()

        // info action: download guidance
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

    /* TEMPORARY (P3.2 verification): logs model validity off the main thread — remove when P3.3 wires the warning row */
    override fun onResume() {
        super.onResume()
        val context = requireContext().applicationContext
        Thread { ModelHelper.checkModel(context) }.start()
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

    /* Handles a model file picked via SAF: persists read access, stores URI + display name */
    private fun onModelPicked(uri: Uri) {
        val resolver = requireContext().contentResolver
        // release the previous model's persistable grant so it does not leak (SAF caps persisted grants)
        val previousUri: String = PreferencesHelper.loadModelUri()
        if (previousUri.isNotEmpty() && previousUri != uri.toString()) {
            runCatching {
                resolver.releasePersistableUriPermission(Uri.parse(previousUri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        // keep read access to the new model across app restarts and reboots
        runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val displayName = queryDisplayName(uri) ?: uri.lastPathSegment.orEmpty()
        PreferencesHelper.saveModel(uri.toString(), displayName)
        updateModelSummary()
    }

    /* Reflects the stored model display name in the model file preference summary */
    private fun updateModelSummary() {
        val displayName = PreferencesHelper.loadModelDisplayName()
        modelFilePreference.summary =
            displayName.ifEmpty { getString(R.string.pref_model_file_summary_none) }
    }

    /* Resolves a content URI's display name via OpenableColumns */
    private fun queryDisplayName(uri: Uri): String? {
        val projection = arrayOf(OpenableColumns.DISPLAY_NAME)
        requireContext().contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return cursor.getString(index)
            }
        }
        return null
    }

}
