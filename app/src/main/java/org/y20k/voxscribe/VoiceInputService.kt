/*
 * VoiceInputService.kt
 * Implements the VoiceInputService class
 * A VoiceInputService is the input method that provides on-device voice input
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
import android.inputmethodservice.InputMethodService
import android.util.Log
import android.view.View
import org.y20k.voxscribe.ui.InputViewLayoutHolder


/*
 * VoiceInputService class
 */
class VoiceInputService: InputMethodService () {

    /* Define log tag */
    private val TAG: String = VoiceInputService::class.java.simpleName

    /* Holds the inflated input view and its controls */
    private lateinit var layoutHolder: InputViewLayoutHolder


    /* Overrides onCreateInputView from InputMethodService */
    override fun onCreateInputView(): View {
        Log.v(TAG, "Creating input view.")
        layoutHolder = InputViewLayoutHolder(this)
        layoutHolder.settingsButton.setOnClickListener { openSettings() }
        layoutHolder.keyboardButton.setOnClickListener { switchToPreviousInputMethod() }
        return layoutHolder.rootView
    }


    /* Opens the app's settings screen from the input view */
    private fun openSettings() {
        val intent: Intent = Intent(this, MainActivity::class.java).apply {
            // an IME service has no activity task of its own; CLEAR_TOP avoids stacking duplicate settings screens
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

}
