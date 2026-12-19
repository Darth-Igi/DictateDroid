/*
 * InputViewLayoutHolder.kt
 * Implements the InputViewLayoutHolder class
 * An InputViewLayoutHolder inflates the IME input view and holds references to its controls
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.constraintlayout.widget.Group
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import io.github.darthigi.dictatedroid.R
import io.github.darthigi.dictatedroid.helpers.AppThemeHelper


/*
 * InputViewLayoutHolder class
 */
class InputViewLayoutHolder(context: Context) {

    /* Main views */
    val rootView: View
    val recordButton: ExtendedFloatingActionButton
    val settingsButton: MaterialButton
    val keyboardButton: MaterialButton
    val spaceBarButton: ImageButton
    val backspaceButton: ImageButton
    val punctuationRow: LinearLayout
    val punctuationCommaKey: TextView
    val punctuationPeriodKey: TextView
    val punctuationQuestionKey: TextView
    val punctuationExclamationKey: TextView
    val languageSwitcher: MaterialButtonToggleGroup
    val languageButtonOne: MaterialButton
    val languageButtonTwo: MaterialButton
    val modeRowVerbatim: MaterialButtonToggleGroup
    val modeSwitcher: MaterialButtonToggleGroup
    val modeButtonVerbatim: MaterialButton
    val modeButtonClean: MaterialButton
    val modeButtonCalm: MaterialButton
    val modeButtonCalmInformal: MaterialButton
    val modeButtonEmoji: MaterialButton
    val statusGroup: Group
    val statusText: TextView
    val noSpeechText: TextView
    val modelWarningView: LinearLayout
    val modelWarningText: TextView


    /* Init: inflate through the themed input-view context and wire the views */
    init {
        // inflate through AppThemeHelper's themed context: the app's Material theme plus the selected
        // light / dark mode and (if enabled) dynamic colors — the IME's own context carries none of these
        val themedContext: Context = AppThemeHelper.createInputViewContext(context)
        rootView = LayoutInflater.from(themedContext).inflate(R.layout.input_view, null)
        recordButton = rootView.findViewById(R.id.record_button)
        settingsButton = rootView.findViewById(R.id.settings_button)
        keyboardButton = rootView.findViewById(R.id.keyboard_button)
        spaceBarButton = rootView.findViewById(R.id.space_bar_button)
        backspaceButton = rootView.findViewById(R.id.backspace_button)
        punctuationRow = rootView.findViewById(R.id.punctuation_row)
        punctuationCommaKey = rootView.findViewById(R.id.punctuation_comma_key)
        punctuationPeriodKey = rootView.findViewById(R.id.punctuation_period_key)
        punctuationQuestionKey = rootView.findViewById(R.id.punctuation_question_key)
        punctuationExclamationKey = rootView.findViewById(R.id.punctuation_exclamation_key)
        languageSwitcher = rootView.findViewById(R.id.language_switcher)
        languageButtonOne = rootView.findViewById(R.id.language_button_one)
        languageButtonTwo = rootView.findViewById(R.id.language_button_two)
        modeRowVerbatim = rootView.findViewById(R.id.mode_row_verbatim)
        modeSwitcher = rootView.findViewById(R.id.mode_switcher)
        modeButtonVerbatim = rootView.findViewById(R.id.mode_button_verbatim)
        modeButtonClean = rootView.findViewById(R.id.mode_button_clean)
        modeButtonCalm = rootView.findViewById(R.id.mode_button_calm)
        modeButtonCalmInformal = rootView.findViewById(R.id.mode_button_calm_informal)
        modeButtonEmoji = rootView.findViewById(R.id.mode_button_emoji)
        statusGroup = rootView.findViewById(R.id.status_group)
        statusText = rootView.findViewById(R.id.status_text)
        noSpeechText = rootView.findViewById(R.id.no_speech_text)
        modelWarningView = rootView.findViewById(R.id.model_warning_view)
        modelWarningText = rootView.findViewById(R.id.model_warning_text)
        // low on the screen the Extended-FAB's default elevation animator projects an oversized drop
        // shadow — clear it and keep the elevation flat (any lift also leaves a grey fill when disabled)
        recordButton.stateListAnimator = null
        recordButton.elevation = 0f
    }

}
