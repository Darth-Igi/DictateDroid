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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.y20k.voxscribe.ui.InputViewLayoutHolder


/*
 * VoiceInputService class
 */
class VoiceInputService: InputMethodService () {

    /* Define log tag */
    private val TAG: String = VoiceInputService::class.java.simpleName

    /* Holds the inflated input view and its controls */
    private lateinit var layoutHolder: InputViewLayoutHolder

    /* Coroutine scope for service-lifetime background work */
    private val serviceScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)


    /* Overrides onCreateInputView from InputMethodService */
    override fun onCreateInputView(): View {
        Log.v(TAG, "Creating input view.")
        layoutHolder = InputViewLayoutHolder(this)
        layoutHolder.settingsButton.setOnClickListener { openSettings() }
        layoutHolder.keyboardButton.setOnClickListener { switchToPreviousInputMethod() }
        // TEMPORARY (P6.2 verification): tapping the mic button loads the model and
        // transcribes two seconds of silence — replaced by the real push-to-talk wiring in P6.3
        layoutHolder.recordButton.setOnClickListener {
            serviceScope.launch {
                val loaded: Boolean = WhisperBridge.loadModel(this@VoiceInputService)
                if (loaded) {
                    val transcript: String? = WhisperBridge.transcribe(FloatArray(32_000), "en")
                    Log.i(TAG, "Smoke test transcript: $transcript")
                }
            }
        }
        return layoutHolder.rootView
    }


    /* Overrides onDestroy from InputMethodService */
    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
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
