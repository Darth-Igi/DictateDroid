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

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.util.Log
import android.view.View
import androidx.core.content.ContextCompat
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
        // the warning banner currently carries only the mic-permission prompt; tapping it requests the
        // permission. P7.2 adds the invalid-model case to this same banner and P7.3 arbitrates them
        // (one warning at a time, permission before model) — make this click state-aware then.
        layoutHolder.modelWarningView.setOnClickListener { launchPermissionActivity() }
        layoutHolder.recordButton.setOnClickListener {
            // the mic is disabled without the permission, but re-check at action time: a mid-session
            // revoke while the panel stays shown is not caught by onWindowShown
            if (!hasRecordAudioPermission()) {
                launchPermissionActivity()
                return@setOnClickListener
            }
            // TEMPORARY (P6.2 verification): tapping the mic button loads the model and
            // transcribes two seconds of silence — replaced by the real push-to-talk wiring in P6.3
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


    /* Overrides onWindowShown from InputMethodService */
    override fun onWindowShown() {
        super.onWindowShown()
        // re-evaluate on every show, so granting via the trampoline (or system settings) clears the
        // warning and re-enables the mic without restarting the IME
        refreshPermissionState()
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


    /* Reflects the RECORD_AUDIO permission state on the panel: mic enabled when granted, warning banner when not */
    private fun refreshPermissionState() {
        if (!::layoutHolder.isInitialized) return
        val granted: Boolean = hasRecordAudioPermission()
        layoutHolder.recordButton.isEnabled = granted
        if (granted) {
            layoutHolder.modelWarningView.visibility = View.GONE
        } else {
            layoutHolder.modelWarningText.setText(R.string.input_view_permission_denied)
            layoutHolder.modelWarningView.visibility = View.VISIBLE
        }
    }


    /* Returns whether the RECORD_AUDIO runtime permission is currently granted */
    private fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED


    /* Launches the transparent trampoline that requests RECORD_AUDIO (an IME cannot request it directly) */
    private fun launchPermissionActivity() {
        val intent: Intent = Intent(this, PermissionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

}
