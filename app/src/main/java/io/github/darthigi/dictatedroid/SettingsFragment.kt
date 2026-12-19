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


package io.github.darthigi.dictatedroid

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.color.DynamicColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.darthigi.dictatedroid.helpers.AppThemeHelper
import io.github.darthigi.dictatedroid.helpers.CrashLogHelper
import io.github.darthigi.dictatedroid.helpers.ModelHelper
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper
import io.github.darthigi.dictatedroid.llm.LlmNative
import io.github.darthigi.dictatedroid.text.DictionaryText
import io.github.darthigi.dictatedroid.text.GermanVariant
import io.github.darthigi.dictatedroid.text.GgufHeader
import io.github.darthigi.dictatedroid.text.ModelFileCheck
import io.github.darthigi.dictatedroid.text.WritingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale


/*
 * SettingsFragment class
 */
class SettingsFragment: PreferenceFragmentCompat () {

    /* The model file preference — its summary reflects the currently picked model */
    private lateinit var modelFilePreference: Preference

    /* The warning banner (hosted in the activity layout) shown when no usable model is selected */
    /* The "last dictations" row under About — refreshed on every resume */
    private var dictationTimings: Preference? = null

    private var warningBanner: View? = null
    private var warningText: TextView? = null

    /* Posts model-validity results from the background check back to the main thread */
    private val mainHandler = Handler(Looper.getMainLooper())

    /* Launches the Storage Access Framework picker for the Whisper model file */
    private val modelPickerLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) onModelPicked(uri)
        }

    /* The language-model file preference — its summary reflects the currently picked model */
    private lateinit var llmModelFilePreference: Preference
    private lateinit var llmTrialPreference: Preference

    /* Launches the Storage Access Framework picker for the language model (GGUF) of the writing modes */
    /* SHA-256 of the selected language-model file once it has been computed */
    private var llmModelChecksum: String? = null
    /* The file judged by name, size and checksum, once the checksum is known */
    private var llmModelVerdict: ModelFileCheck.Verdict? = null

    private val llmModelPickerLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) onLlmModelPicked(uri)
        }

    /* Overrides onCreatePreferences from PreferenceFragmentCompat */
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = preferenceManager.context
        val screen = preferenceManager.createPreferenceScreen(context)

        // category: general
        val generalCategory = PreferenceCategory(context).apply {
            title = getString(R.string.pref_general_category_title)
        }
        screen.addPreference(generalCategory)

        // theme picker: light / dark / follow-system; MainActivity's preference listener applies the chosen theme
        val themeSelection: ListPreference = ListPreference(context).apply {
            title = getString(R.string.pref_theme_selection_title)
            setIcon(R.drawable.ic_smartphone_24dp)
            key = Keys.PREF_THEME_SELECTION
            summary = "${getString(R.string.pref_theme_selection_summary)} ${PreferencesHelper.getCurrentTheme(context)}"
            entries = arrayOf(getString(R.string.pref_theme_selection_mode_device_default), getString(R.string.pref_theme_selection_mode_light), getString(R.string.pref_theme_selection_mode_dark))
            entryValues = arrayOf(Keys.STATE_THEME_FOLLOW_SYSTEM, Keys.STATE_THEME_LIGHT_MODE, Keys.STATE_THEME_DARK_MODE)
            setDefaultValue(Keys.STATE_THEME_FOLLOW_SYSTEM)
            setOnPreferenceChangeListener { _, newValue ->
                // reflect the new choice in the summary; MainActivity's preference listener applies the theme
                val index: Int = entryValues.indexOf(newValue)
                summary = "${getString(R.string.pref_theme_selection_summary)} ${entries[index]}"
                true
            }
        }
        generalCategory.addPreference(themeSelection)

        // dynamic colors toggle: turns "Dynamic Colors" on / off (Android 12+ only)
        val enableDynamicColors: SwitchPreferenceCompat = SwitchPreferenceCompat(context).apply {
            title = getString(R.string.pref_dynamic_colors_title)
            setIcon(R.drawable.ic_color_palette_24)
            key = Keys.PREF_DYNAMIC_COLORS
            summaryOn = getString(R.string.pref_dynamic_colors_summary_enabled)
            summaryOff = getString(R.string.pref_dynamic_colors_summary_disabled)
            isVisible = DynamicColors.isDynamicColorAvailable()
            setDefaultValue(PreferencesHelper.loadDynamicColorsEnabled())
            setOnPreferenceChangeListener { _, newValue ->
                // the change listener runs before the framework persists, so store the new value first — setupDynamicColors reads it back
                PreferencesHelper.saveDynamicColorsEnabled(newValue as Boolean)
                AppThemeHelper.setupDynamicColors(requireActivity().application)
                requireActivity().recreate()
                true
            }
        }
        generalCategory.addPreference(enableDynamicColors)

        // panel gestures toggle: turns cursor swipe and double tap on / off — its summary doubles as their documentation
        val enablePanelGestures: SwitchPreferenceCompat = SwitchPreferenceCompat(context).apply {
            title = getString(R.string.pref_panel_gestures_title)
            setIcon(R.drawable.ic_swipe_24)
            key = Keys.PREF_PANEL_GESTURES
            summaryOn = getString(R.string.pref_panel_gestures_summary_enabled)
            summaryOff = getString(R.string.pref_panel_gestures_summary_disabled)
            setDefaultValue(Keys.DEFAULT_PANEL_GESTURES)
        }
        generalCategory.addPreference(enablePanelGestures)

        // category: speech recognition
        val speechCategory = PreferenceCategory(context).apply {
            title = getString(R.string.pref_speech_recognition_category_title)
        }
        screen.addPreference(speechCategory)

        // mode toggle: automatic detection (on) vs two favourite languages (off, the default)
        val autoDetectSwitch = SwitchPreferenceCompat(context).apply {
            key = Keys.PREF_AUTO_DETECT_LANGUAGE
            title = getString(R.string.pref_auto_detect_language_title)
            setIcon(R.drawable.ic_robot_24)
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
            setIcon(R.drawable.ic_flag_circle_24)
            entries = languageNames
            entryValues = languageCodes
            setDefaultValue(Keys.DEFAULT_LANGUAGE_ONE)
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        }
        speechCategory.addPreference(languageOne)

        val languageTwo = ListPreference(context).apply {
            key = Keys.PREF_LANGUAGE_TWO
            title = getString(R.string.pref_language_two_title)
            setIcon(R.drawable.ic_flag_circle_filled_24)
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
            setIcon(R.drawable.ic_file_24)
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
            setIcon(R.drawable.ic_dialog_24)
            isPersistent = false
            setOnPreferenceClickListener {
                showModelInfoDialog()
                true
            }
        }
        modelCategory.addPreference(modelInfo)

        // category: text clean-up — everything TranscriptProcessor applies before a dictation is inserted
        val textCategory = PreferenceCategory(context).apply {
            title = getString(R.string.pref_text_category_title)
        }
        screen.addPreference(textCategory)

        val fitInsertion = SwitchPreferenceCompat(context).apply {
            key = Keys.PREF_FIT_INSERTION
            title = getString(R.string.pref_fit_insertion_title)
            summary = getString(R.string.pref_fit_insertion_summary)
            isIconSpaceReserved = true
            setDefaultValue(Keys.DEFAULT_FIT_INSERTION)
        }
        textCategory.addPreference(fitInsertion)

        val removeFillerWords = SwitchPreferenceCompat(context).apply {
            key = Keys.PREF_REMOVE_FILLER_WORDS
            title = getString(R.string.pref_remove_fillers_title)
            summary = getString(R.string.pref_remove_fillers_summary)
            isIconSpaceReserved = true
            setDefaultValue(Keys.DEFAULT_REMOVE_FILLER_WORDS)
        }
        textCategory.addPreference(removeFillerWords)

        // spelling: follow the device region, or force German (Germany/Austria) or Swiss spelling
        val systemIsSwiss: Boolean = GermanVariant.isSwiss(Locale.getDefault(), listOf(Locale.getDefault().toLanguageTag()))
        val germanVariant = ListPreference(context).apply {
            key = Keys.PREF_GERMAN_VARIANT
            title = getString(R.string.pref_german_variant_title)
            isIconSpaceReserved = true
            entries = arrayOf(
                getString(if (systemIsSwiss) R.string.pref_german_variant_automatic_swiss else R.string.pref_german_variant_automatic_standard),
                getString(R.string.pref_german_variant_standard),
                getString(R.string.pref_german_variant_swiss)
            )
            entryValues = GermanVariant.entries.map { it.rawValue }.toTypedArray()
            setDefaultValue(GermanVariant.AUTOMATIC.rawValue)
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        }
        textCategory.addPreference(germanVariant)

        // dictionary: custom terms, one per line
        val customTerms = EditTextPreference(context).apply {
            key = Keys.PREF_CUSTOM_TERMS
            title = getString(R.string.pref_custom_terms_title)
            dialogTitle = getString(R.string.pref_custom_terms_title)
            dialogMessage = getString(R.string.pref_custom_terms_dialog_message)
            isIconSpaceReserved = true
            setDefaultValue("")
            setOnBindEditTextListener { editText -> configureDictionaryEditor(editText) }
            summaryProvider = Preference.SummaryProvider<EditTextPreference> { preference ->
                val count: Int = DictionaryText.parseTerms(preference.text ?: "").size
                if (count == 0) getString(R.string.pref_custom_terms_summary_none)
                else resources.getQuantityString(R.plurals.pref_custom_terms_summary_count, count, count)
            }
        }
        textCategory.addPreference(customTerms)

        // fuzzy correction towards the custom terms can be switched off; exact replacements below always apply
        val correctCustomTerms = SwitchPreferenceCompat(context).apply {
            key = Keys.PREF_CORRECT_CUSTOM_TERMS
            title = getString(R.string.pref_correct_terms_title)
            summary = getString(R.string.pref_correct_terms_summary)
            isIconSpaceReserved = true
            setDefaultValue(Keys.DEFAULT_CORRECT_CUSTOM_TERMS)
        }
        textCategory.addPreference(correctCustomTerms)

        // dictionary: fixed replacements, one "spoken = written" rule per line
        val replacements = EditTextPreference(context).apply {
            key = Keys.PREF_REPLACEMENTS
            title = getString(R.string.pref_replacements_title)
            dialogTitle = getString(R.string.pref_replacements_title)
            dialogMessage = getString(R.string.pref_replacements_dialog_message)
            isIconSpaceReserved = true
            setDefaultValue("")
            setOnBindEditTextListener { editText -> configureDictionaryEditor(editText) }
            summaryProvider = Preference.SummaryProvider<EditTextPreference> { preference ->
                val count: Int = DictionaryText.parseReplacements(preference.text ?: "").size
                if (count == 0) getString(R.string.pref_replacements_summary_none)
                else resources.getQuantityString(R.plurals.pref_replacements_summary_count, count, count)
            }
        }
        textCategory.addPreference(replacements)

        // category: writing modes — the local language model that rewrites a dictation
        val writingCategory = PreferenceCategory(context).apply {
            title = getString(R.string.pref_writing_category_title)
        }
        screen.addPreference(writingCategory)

        // language-model picker: a GGUF file, opened where it lies (never copied, never downloaded)
        llmModelFilePreference = Preference(context).apply {
            title = getString(R.string.pref_llm_model_file_title)
            setIcon(R.drawable.ic_file_24)
            isPersistent = false
            setOnPreferenceClickListener {
                llmModelPickerLauncher.launch(arrayOf("*/*"))
                true
            }
        }
        writingCategory.addPreference(llmModelFilePreference)

        // which model fits: measured memory of this device and the recommendation from docs/modelltest
        val llmInfo = Preference(context).apply {
            title = getString(R.string.pref_llm_info_title)
            val gigabytes: Double = LlmBridge.totalMemory(context) / (1024.0 * 1024.0 * 1024.0)
            summary = getString(
                if (!LlmNative.isSupportedCpu()) R.string.pref_llm_info_summary_unsupported
                else if (gigabytes >= 9.0) R.string.pref_llm_info_summary_large
                else R.string.pref_llm_info_summary_small,
                String.format(Locale.getDefault(), "%.0f", gigabytes)
            )
            setIcon(R.drawable.ic_dialog_24)
            isPersistent = false
            // tapping offers the download link — opened in the browser; the app itself never downloads
            isSelectable = LlmNative.isSupportedCpu()
            setOnPreferenceClickListener {
                showLlmDownloadDialog(null as String?)
                true
            }
        }
        writingCategory.addPreference(llmInfo)

        // trial run: sends a fixed sentence through the "clean text" mode and shows result and speed
        llmTrialPreference = Preference(context).apply {
            title = getString(R.string.pref_llm_trial_title)
            summary = getString(R.string.pref_llm_trial_summary)
            setIcon(R.drawable.ic_robot_24)
            isPersistent = false
            setOnPreferenceClickListener {
                runLlmTrial()
                true
            }
        }
        writingCategory.addPreference(llmTrialPreference)
        updateLlmModelSummary()
        checkLlmModelFile()

        // category: setup — enable DictateDroid and switch to it
        val setupCategory = PreferenceCategory(context).apply {
            title = getString(R.string.pref_setup_category_title)
        }
        screen.addPreference(setupCategory)

        // enable keyboard: opens the system on-screen keyboard settings so the user can turn DictateDroid on
        val enableKeyboard = Preference(context).apply {
            title = getString(R.string.pref_enable_keyboard_title)
            summary = getString(R.string.pref_enable_keyboard_summary)
            setIcon(R.drawable.ic_settings_24)
            isPersistent = false
            setOnPreferenceClickListener {
                runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
                true
            }
        }
        setupCategory.addPreference(enableKeyboard)

        // switch keyboard: shows the system input-method picker to select DictateDroid as the active keyboard
        val switchKeyboard = Preference(context).apply {
            title = getString(R.string.pref_switch_keyboard_title)
            summary = getString(R.string.pref_switch_keyboard_summary)
            setIcon(R.drawable.ic_keyboard_24)
            isPersistent = false
            setOnPreferenceClickListener {
                val inputMethodManager =
                    requireContext().getSystemService(InputMethodManager::class.java)
                inputMethodManager?.showInputMethodPicker()
                true
            }
        }
        setupCategory.addPreference(switchKeyboard)

        // microphone permission: opens this app's system settings page (App info → Permissions) so the user
        // can grant RECORD_AUDIO — the same target the input-panel trampoline uses on a permanent denial
        val microphonePermission = Preference(context).apply {
            title = getString(R.string.pref_microphone_permission_title)
            summary = getString(R.string.pref_microphone_permission_summary)
            setIcon(R.drawable.ic_mic_24)
            isPersistent = false
            setOnPreferenceClickListener {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", requireContext().packageName, null)
                )
                runCatching { startActivity(intent) }
                true
            }
        }
        setupCategory.addPreference(microphonePermission)

        // category: about
        val aboutCategory = PreferenceCategory(context).apply {
            title = getString(R.string.pref_about_category_title)
        }
        screen.addPreference(aboutCategory)

        // app version: tap the row to copy the version string to the clipboard
        val appVersion = Preference(context).apply {
            title = getString(R.string.pref_app_version_title)
            setIcon(R.drawable.ic_info_24)
            summary = "${getString(R.string.pref_app_version_summary)} ${getAppVersion()} (${getString(R.string.app_version_name)})"
            setOnPreferenceClickListener {
                val clipData: ClipData = ClipData.newPlainText(getString(R.string.pref_app_version_title), summary)
                val clipboardManager: ClipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboardManager.setPrimaryClip(clipData)
                // Android 13+ shows its own copy confirmation, so only toast on older versions
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, R.string.toast_message_copied_to_clipboard, Toast.LENGTH_LONG).show()
                }
                true
            }
        }
        aboutCategory.addPreference(appVersion)

        // last dictations: figures only (durations, engine, model, CPU variant), never text — tap to copy
        dictationTimings = Preference(context).apply {
            title = getString(R.string.pref_dictation_timings_title)
            setIcon(R.drawable.ic_info_24)
            isPersistent = false
            setOnPreferenceClickListener { preference ->
                val clipData: ClipData = ClipData.newPlainText(preference.title, preference.summary)
                val clipboardManager: ClipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboardManager.setPrimaryClip(clipData)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, R.string.toast_message_copied_to_clipboard, Toast.LENGTH_LONG).show()
                }
                true
            }
        }
        aboutCategory.addPreference(dictationTimings!!)
        refreshDictationTimings()

        // last error: only there when something went wrong — lets a tester read and copy it without adb
        val lastError = Preference(context).apply {
            title = getString(R.string.pref_last_error_title)
            summary = getString(R.string.pref_last_error_summary)
            setIcon(R.drawable.ic_warning_24)
            isPersistent = false
            isVisible = CrashLogHelper.read() != null
            setOnPreferenceClickListener { preference ->
                showLastErrorDialog(preference)
                true
            }
        }
        aboutCategory.addPreference(lastError)


        preferenceScreen = screen
    }

    /* Overrides onViewCreated — caches the activity's warning-banner views and wires its action button */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val activity = requireActivity()
        warningBanner = activity.findViewById(R.id.model_warning_banner)
        warningText = activity.findViewById(R.id.model_warning_text)
        activity.findViewById<View>(R.id.model_warning_button).setOnClickListener {
            modelPickerLauncher.launch(arrayOf("*/*"))
        }
    }

    /* Overrides onDestroyView — drops references to the activity's banner views */
    override fun onDestroyView() {
        warningBanner = null
        warningText = null
        super.onDestroyView()
    }

    /* Re-checks model validity whenever settings become visible — surfaces a model deleted or moved behind the app's back */
    override fun onResume() {
        super.onResume()
        refreshModelState()
        refreshDictationTimings()
    }

    /* Shows the figures of the last dictations (they change while the keyboard is used) */
    private fun refreshDictationTimings() {
        val preference: Preference = dictationTimings ?: return
        val lines: String = DictationLog.describe(requireContext())
        val cpu: String = DictationLog.lastCpu()
        preference.summary = when {
            lines.isEmpty() -> getString(R.string.pref_dictation_timings_none)
            cpu.isEmpty() -> lines
            else -> lines + "\n" + getString(R.string.pref_dictation_timings_cpu, cpu)
        }
    }

    /* Checks the stored model off the main thread and updates the warning banner with the result */
    private fun refreshModelState() {
        val context = requireContext().applicationContext
        Thread {
            val state: ModelHelper.ModelState = ModelHelper.checkModel(context)
            mainHandler.post {
                if (isAdded) applyModelState(state)
            }
        }.start()
    }

    /* Shows or hides the warning banner and sets a message matching the model's problem */
    private fun applyModelState(state: ModelHelper.ModelState) {
        val message: Int? = when (state) {
            ModelHelper.ModelState.VALID -> null
            ModelHelper.ModelState.NOT_SELECTED -> R.string.banner_model_missing
            ModelHelper.ModelState.UNREADABLE -> R.string.banner_model_unreadable
            ModelHelper.ModelState.INVALID_FORMAT -> R.string.banner_model_invalid
        }
        warningBanner?.visibility = if (message != null) View.VISIBLE else View.GONE
        if (message != null) warningText?.setText(message)
        // keep the model-file summary honest on re-entry: a stored-but-unusable model (e.g. its file was deleted) must not keep showing its name
        when (state) {
            ModelHelper.ModelState.UNREADABLE, ModelHelper.ModelState.INVALID_FORMAT ->
                modelFilePreference.summary = getString(R.string.pref_model_file_summary_invalid)
            else -> updateModelSummary()
        }
    }

    /* Makes a dictionary editor a plain multi-line field: no auto-correction or suggestions, which would
       "fix" the very spellings the user is entering */
    private fun configureDictionaryEditor(editText: EditText) {
        editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        editText.minLines = 4
        editText.setHorizontallyScrolling(false)
        editText.setSelection(editText.text.length)
    }


    /* Validates a freshly picked language-model file off the main thread, then stores it or reports why not */
    private fun onLlmModelPicked(uri: Uri) {
        val context = requireContext().applicationContext
        Thread {
            val kind: GgufHeader.Kind? = LlmBridge.checkGguf(context, uri)
            mainHandler.post {
                if (!isAdded) return@post
                if (kind == GgufHeader.Kind.GGUF) {
                    val resolver = requireContext().contentResolver
                    // release the previous model's persistable grant so it does not leak (SAF caps persisted grants)
                    val previousUri: String = PreferencesHelper.loadLlmModelUri()
                    if (previousUri.isNotEmpty() && previousUri != uri.toString()) {
                        runCatching { resolver.releasePersistableUriPermission(Uri.parse(previousUri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    }
                    runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    PreferencesHelper.saveLlmModel(uri.toString(), queryDisplayName(uri) ?: uri.lastPathSegment.orEmpty())
                    // the read instructions belong to the previous model file
                    LlmBridge.forgetInstructions(requireContext())
                    // picking a file again always checks it anew, also when name and size are unchanged
                    PreferencesHelper.forgetLlmModelChecksum()
                    checkLlmModelFile()
                } else {
                    showLlmDownloadDialog(
                        when (kind) {
                            null -> R.string.llm_refused_unreadable
                            GgufHeader.Kind.WEB_PAGE -> R.string.llm_refused_web_page
                            GgufHeader.Kind.SPEECH_MODEL -> R.string.llm_refused_speech_model
                            else -> R.string.toast_llm_model_invalid
                        }
                    )
                }
                updateLlmModelSummary()
            }
        }.start()
    }


    /* Reflects the stored language-model name and, once known, whether the file is one the app knows; the
       trial run needs a model */
    private fun updateLlmModelSummary(checking: Boolean = false) {
        val displayName: String = PreferencesHelper.loadLlmModelDisplayName()
        llmTrialPreference.isEnabled = displayName.isNotEmpty()
        if (displayName.isEmpty()) {
            llmModelFilePreference.summary = getString(R.string.pref_llm_model_file_summary_none)
            return
        }
        val checksum: String? = llmModelChecksum
        llmModelFilePreference.summary = when {
            checking -> getString(R.string.pref_llm_model_file_summary_checking, displayName)
            checksum == null -> displayName
            else -> "$displayName\n" + describeModelFile(llmModelVerdict ?: ModelFileCheck.Verdict.Unknown, short = true)
        }
    }


    /* Computes the checksum of the selected language-model file in the background (several seconds, once per
       file) and shows whether it is a file the app knows — a damaged download shows right here, not as
       nonsense later */
    private fun checkLlmModelFile() {
        if (PreferencesHelper.loadLlmModelUri().isEmpty()) return
        val context = requireContext().applicationContext
        llmModelChecksum = null
        updateLlmModelSummary(checking = true)
        lifecycleScope.launch {
            val checksum: String? = LlmBridge.modelChecksum(context)
            val verdict: ModelFileCheck.Verdict = withContext(Dispatchers.IO) { LlmBridge.judgeModelFile(context, checksum) }
            if (!isAdded) return@launch
            llmModelChecksum = checksum
            llmModelVerdict = verdict
            updateLlmModelSummary()
            // a broken download is said right away, with the link to fetch it again
            if (verdict is ModelFileCheck.Verdict.Damaged || verdict is ModelFileCheck.Verdict.Incomplete) {
                showLlmDownloadDialog(describeModelFile(verdict, short = false))
            }
        }
    }


    /* The trial run. First a self-check: the checksum of the model file and a control question with a known
       answer, so a model that computes wrongly on this device is called that instead of being shown as a
       result. Only then the fixed sample sentence goes through the "clean text" mode, with timings. If the
       self-check fails, the control question is repeated with other ways of loading to narrow the cause down. */
    private fun runLlmTrial() {
        val context = requireContext()
        val sample: String = getString(R.string.llm_trial_sample)
        val progress = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.pref_llm_trial_title)
            .setMessage(R.string.llm_trial_step_checksum)
            .setCancelable(false)
            .show()
        viewLifecycleOwner.lifecycleScope.launch {
            val report = StringBuilder()
            val header: String = "DictateDroid ${getAppVersion()}\n${PreferencesHelper.loadLlmModelDisplayName()}\n${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n\n"

            // 1. is the file what was published?
            val checksum: String? = LlmBridge.modelChecksum(context)
            val knownAs: String? = checksum?.let { LlmBridge.KNOWN_MODEL_CHECKSUMS[it] }
            val verdict: ModelFileCheck.Verdict = withContext(Dispatchers.IO) { LlmBridge.judgeModelFile(context, checksum) }
            val broken: Boolean = verdict is ModelFileCheck.Verdict.Damaged || verdict is ModelFileCheck.Verdict.Incomplete
            report.append(
                when {
                    checksum == null -> getString(R.string.llm_trial_checksum_unreadable)
                    knownAs != null -> getString(R.string.llm_trial_checksum_known, checksum.take(16), knownAs)
                    broken -> getString(R.string.llm_trial_checksum_unknown, checksum.take(16)) + "\n" + describeModelFile(verdict, short = false)
                    else -> getString(R.string.llm_trial_checksum_unknown, checksum.take(16))
                }
            ).append("\n\n")

            // 2. does the model compute correctly here?
            progress.setMessage(getString(R.string.llm_trial_step_control))
            val threads: Int = LlmBridge.defaultThreads()
            val steps = mutableListOf(LlmBridge.controlCheck(context, getString(R.string.llm_trial_variant_normal, threads), threads))
            if (!steps.first().passed) {
                // narrow it down: one thread, weights not repacked, file not mapped. Each state is saved first — should
                // Android end the app for lack of memory, the report so far is under "Last error".
                CrashLogHelper.recordText("Trial run, control question failed", header + report + describe(steps))
                progress.setMessage(getString(R.string.llm_trial_step_variants))
                steps += LlmBridge.controlCheck(context, getString(R.string.llm_trial_variant_single), threads = 1)
                CrashLogHelper.recordText("Trial run, control question failed", header + report + describe(steps))
                steps += LlmBridge.controlCheck(context, getString(R.string.llm_trial_variant_no_repack, threads), threads, useRepack = false)
                CrashLogHelper.recordText("Trial run, control question failed", header + report + describe(steps))
                steps += LlmBridge.controlCheck(context, getString(R.string.llm_trial_variant_no_mmap, threads), threads, useMmap = false)
                CrashLogHelper.recordText("Trial run, control question failed", header + report + describe(steps))
            }
            report.append(describe(steps))

            // 3. two dictations and a comparison of speeds, only with a model that passed
            if (steps.first().passed) {
                val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                val thermalBefore: Int = powerManager.currentThermalStatus
                var diagnostics: LlmBridge.Diagnostics? = null

                // the first dictation after a pause: the model is loaded and the whole instruction is read — also
                // without a file of it from earlier
                progress.setMessage(getString(R.string.llm_trial_running))
                LlmBridge.release()
                LlmBridge.forgetInstructions(context)
                val first: TrialRun = trialRun(context, sample)
                diagnostics = first.outcome.diagnostics
                report.append("\n").append(getString(R.string.llm_trial_first_title)).append("\n").append(describe(first, sample))

                if (first.outcome.failure == null) {
                    // the second one: the model is still there and so is the instruction
                    CrashLogHelper.recordText("Trial run, interrupted", header + report)
                    progress.setMessage(getString(R.string.llm_trial_step_second))
                    val secondSample: String = getString(R.string.llm_trial_sample_2)
                    val second: TrialRun = trialRun(context, secondSample)
                    report.append("\n\n").append(getString(R.string.llm_trial_second_title)).append("\n").append(describe(second, secondSample))

                    // the third one after the model was released for idling: the instruction comes from its file
                    CrashLogHelper.recordText("Trial run, interrupted", header + report)
                    progress.setMessage(getString(R.string.llm_trial_step_third))
                    LlmBridge.prepare(context, WritingMode.CLEAN, swissSpelling = false)
                    LlmBridge.release()
                    val third: TrialRun = trialRun(context, sample)
                    report.append("\n\n").append(getString(R.string.llm_trial_third_title)).append("\n").append(describe(third, sample))
                    report.append("\n").append(getString(
                        R.string.llm_trial_instruction_source,
                        getString(
                            when (LlmBridge.lastInstructionSource) {
                                LlmBridge.InstructionSource.FILE -> R.string.pref_dictation_timings_instruction_file
                                LlmBridge.InstructionSource.RESUMED -> R.string.pref_dictation_timings_instruction_resumed
                                LlmBridge.InstructionSource.READ -> R.string.pref_dictation_timings_instruction_read
                            }
                        )
                    )).append("\n")
                    val fastCores: List<Int> = LlmBridge.fastCores()
                    // the interim record has served its purpose
                    if (CrashLogHelper.read()?.contains("Trial run, interrupted") == true) CrashLogHelper.clear()

                    val frequencies: String = LlmBridge.coreFrequencies().joinToString(" ") { frequency -> frequency?.let { (it / 1000).toString() } ?: "?" }
                    report.append("\n").append(getString(
                        R.string.llm_trial_cores,
                        frequencies,
                        if (fastCores.isEmpty()) getString(R.string.llm_trial_cores_no_choice) else fastCores.joinToString(" ")
                    ))
                    report.append("\n").append(getString(R.string.llm_trial_thermal, thermalBefore, powerManager.currentThermalStatus))
                }
                diagnostics?.let { device ->
                    val gigabyte = 1024.0 * 1024.0 * 1024.0
                    report.append("\n").append(getString(
                        R.string.llm_trial_device,
                        String.format(Locale.getDefault(), "%.1f", device.modelBytes / gigabyte),
                        String.format(Locale.getDefault(), "%.1f", device.totalBytes / gigabyte),
                        String.format(Locale.getDefault(), "%.1f", device.availableBytes / gigabyte),
                        device.cores,
                        device.threads
                    ))
                }
            } else {
                // a damaged download computes nonsense on every phone: say so instead of blaming the device
                report.append("\n").append(getString(if (broken) R.string.llm_trial_file_damaged else R.string.llm_trial_computes_wrongly))
            }

            progress.dismiss()
            if (!isAdded) return@launch
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.pref_llm_trial_title)
                .setMessage(report)
                .setPositiveButton(R.string.last_error_copy_button) { _, _ ->
                    val clipboardManager: ClipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboardManager.setPrimaryClip(ClipData.newPlainText(getString(R.string.pref_llm_trial_title), header + report))
                }
                .setNegativeButton(R.string.dialog_button_close, null)
                .show()
        }
    }


    /* One rewrite of the trial run with the time it took as a whole */
    /* input: the sentence after the text logic, as a real dictation reaches the model */
    private data class TrialRun(val outcome: LlmBridge.Outcome, val totalMillis: Long, val input: String)

    private suspend fun trialRun(context: Context, sentence: String, tuning: LlmBridge.Tuning = LlmBridge.defaultTuning()): TrialRun {
        // like a dictation: hesitation sounds, dictionary and times are handled before the model sees the text
        val input: String = runCatching { TranscriptProcessor.process(sentence, null) }.getOrDefault(sentence).ifBlank { sentence }
        val start: Long = SystemClock.elapsedRealtime()
        val outcome: LlmBridge.Outcome = LlmBridge.rewrite(context, WritingMode.CLEAN, input, fallback = input, swissSpelling = false, tuning = tuning)
        return TrialRun(outcome, SystemClock.elapsedRealtime() - start, input)
    }


    /* A dictation of the trial run as text: sentence, result and timings — or only the reason it failed, so
       nothing that looks like an answer and no rows of zeros */
    private fun describe(run: TrialRun, sentence: String): String {
        val failure: LlmBridge.Failure? = run.outcome.failure
        if (failure != null) return getString(R.string.llm_trial_failed, failureText(failure))
        val stats = run.outcome.stats
        return getString(R.string.llm_trial_input, sentence) + "\n" +
            (if (run.input != sentence) getString(R.string.llm_trial_after_text_logic, run.input) + "\n" else "") +
            getString(R.string.llm_trial_output, run.outcome.text) + "\n" +
            getString(
                R.string.llm_trial_numbers,
                String.format(Locale.getDefault(), "%.1f", run.outcome.loadMillis / 1000.0),
                String.format(Locale.getDefault(), "%.1f", (stats?.promptMillis ?: 0L) / 1000.0),
                stats?.readTokens ?: 0,
                stats?.reusedTokens ?: 0,
                String.format(Locale.getDefault(), "%.1f", stats?.tokensPerSecond ?: 0.0),
                stats?.generatedTokens ?: 0,
                String.format(Locale.getDefault(), "%.1f", run.totalMillis / 1000.0)
            )
    }


    /* The steps of the self-check as text: how the model was loaded, whether the control question was answered
       correctly, the answer itself (shortened) and the first token ids of the request */
    private fun describe(steps: List<LlmBridge.CheckStep>): String {
        val text = StringBuilder()
        for (step in steps) {
            val verdict: String = getString(
                when {
                    !step.loaded -> R.string.llm_trial_control_not_loaded
                    step.passed -> R.string.llm_trial_control_passed
                    else -> R.string.llm_trial_control_failed
                }
            )
            text.append(getString(R.string.llm_trial_control_line, step.label, verdict)).append("\n")
            if (step.loaded) {
                text.append("  ").append((step.answer ?: "–").replace("\n", " ").take(160)).append("\n")
                text.append("  ").append(getString(
                    R.string.llm_trial_control_details,
                    String.format(Locale.getDefault(), "%.1f", step.loadMillis / 1000.0),
                    String.format(Locale.getDefault(), "%.1f", step.stats?.tokensPerSecond ?: 0.0),
                    step.firstTokens.joinToString(" ")
                )).append("\n")
            }
        }
        return text.toString()
    }


    /* A sentence for each reason a writing mode can fall back to the verbatim text */
    private fun failureText(failure: LlmBridge.Failure): String = LlmBridge.failureText(requireContext(), failure)


    /* Shows the last recorded error with actions to copy or delete it */
    private fun showLastErrorDialog(preference: Preference) {
        val context = requireContext()
        val errorText: String = CrashLogHelper.read() ?: return
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.pref_last_error_title)
            .setMessage(errorText)
            .setPositiveButton(R.string.last_error_copy_button) { _, _ ->
                val clipboardManager: ClipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboardManager.setPrimaryClip(ClipData.newPlainText(getString(R.string.pref_last_error_title), errorText))
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, R.string.toast_message_copied_to_clipboard, Toast.LENGTH_LONG).show()
                }
            }
            .setNeutralButton(R.string.last_error_delete_button) { _, _ ->
                CrashLogHelper.clear()
                preference.isVisible = false
            }
            .setNegativeButton(R.string.dialog_button_close, null)
            .show()
    }


    /* Where to get the recommended language model, with a button that opens the direct download link in the
       browser. [refusal] says first why a picked file was refused. The app itself never downloads anything:
       the file comes in only through the file picker. */
    private fun showLlmDownloadDialog(refusal: Int?) = showLlmDownloadDialog(refusal?.let { getString(it) })

    private fun showLlmDownloadDialog(refusal: String?) {
        if (!isAdded) return
        val message: String = getString(R.string.llm_download_message)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (refusal != null) R.string.llm_refused_title else R.string.llm_download_title)
            .setMessage(if (refusal != null) refusal + "\n\n" + message else message)
            .setPositiveButton(R.string.llm_download_button) { _, _ ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.llm_download_url)))
                runCatching { startActivity(intent) }
            }
            .setNegativeButton(R.string.dialog_button_close, null)
            .show()
    }


    /* What the judged model file is, in words; short for the summary line */
    private fun describeModelFile(verdict: ModelFileCheck.Verdict, short: Boolean): String {
        val gigabyte = 1_000_000_000.0
        fun gb(bytes: Long): String = String.format(Locale.getDefault(), "%.2f", bytes / gigabyte)
        return when (verdict) {
            is ModelFileCheck.Verdict.Ok -> getString(R.string.pref_llm_model_file_summary_known_short, verdict.model.label)
            is ModelFileCheck.Verdict.Incomplete -> getString(
                R.string.llm_file_incomplete, gb(verdict.bytes), gb(verdict.model.bytes), verdict.bytes, verdict.model.bytes
            )
            is ModelFileCheck.Verdict.Damaged -> getString(R.string.llm_file_damaged, verdict.model.fileName, verdict.model.bytes)
            ModelFileCheck.Verdict.Unknown -> getString(R.string.pref_llm_model_file_summary_unknown_short)
        }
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

    /* Handles a model file picked via SAF: validates it off the main thread, then either stores it or rejects it (keeping the previous model) */
    private fun onModelPicked(uri: Uri) {
        val context = requireContext().applicationContext
        Thread {
            val state: ModelHelper.ModelState = ModelHelper.checkModel(context, uri)
            mainHandler.post {
                if (!isAdded) return@post
                if (state == ModelHelper.ModelState.VALID) {
                    storeModel(uri)
                } else {
                    // a non-model file is never saved — the previously selected model (if any) stays put
                    Toast.makeText(context, R.string.toast_model_invalid, Toast.LENGTH_SHORT).show()
                }
                refreshModelState()
            }
        }.start()
    }

    /* Persists read access to a validated model file and stores its URI + display name */
    private fun storeModel(uri: Uri) {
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

    /* Retrieves the app version name from the package manager */
    private fun getAppVersion(): String {
        val context = preferenceManager.context
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        return packageInfo.versionName ?: ""
    }

}
