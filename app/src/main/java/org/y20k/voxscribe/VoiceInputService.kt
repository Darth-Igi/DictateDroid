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
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.y20k.voxscribe.helpers.ModelHelper
import org.y20k.voxscribe.helpers.PreferencesHelper
import org.y20k.voxscribe.helpers.RecorderHelper
import org.y20k.voxscribe.ui.InputViewLayoutHolder


/*
 * VoiceInputService class
 */
class VoiceInputService: InputMethodService () {

    /* Define log tag */
    private val TAG: String = VoiceInputService::class.java.simpleName

    /* Holds the inflated input view and its controls */
    private lateinit var layoutHolder: InputViewLayoutHolder

    /* Theme + dynamic-colors signature the current input view was inflated with; a change triggers a rebuild */
    private var inputViewThemeSignature: String? = null

    /* Coroutine scope for service-lifetime background work */
    private val serviceScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /* Counts down the recording cap and stops at zero; cancelled on early release */
    private var countdownJob: Job? = null

    /* Favourite-language selection state (favourite-languages mode) */
    private var favouriteLanguageOne: String = Keys.DEFAULT_LANGUAGE_ONE
    private var favouriteLanguageTwo: String = Keys.DEFAULT_LANGUAGE_TWO

    /* Active favourite (ISO code) chosen on the panel; held in the service so it survives IME show/hide */
    private var activeLanguageCode: String? = null


    /* Overrides onCreateInputView from InputMethodService */
    override fun onCreateInputView(): View {
        Log.v(TAG, "Creating input view.")
        layoutHolder = InputViewLayoutHolder(this)
        inputViewThemeSignature = currentThemeSignature()
        layoutHolder.settingsButton.setOnClickListener { openSettings() }
        layoutHolder.keyboardButton.setOnClickListener { switchToPreviousInputMethod() }
        // the warning banner's click target is state-dependent (permission vs. model) and is set per state
        // in refreshPermissionState()/refreshModelState() — permission takes priority, then the model
        // favourite-languages mode: tapping a language button makes it the active transcription language
        layoutHolder.languageSwitcher.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                activeLanguageCode = when (checkedId) {
                    layoutHolder.languageButtonOne.id -> favouriteLanguageOne
                    layoutHolder.languageButtonTwo.id -> favouriteLanguageTwo
                    else -> activeLanguageCode
                }
            }
        }
        // push-to-talk: hold the mic to record, release to stop and hand the samples off
        layoutHolder.recordButton.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // the mic is disabled without the permission, but re-check at action time: a mid-session
                    // revoke while the panel stays shown is not caught by onWindowShown
                    if (hasRecordAudioPermission()) {
                        startRecording()
                    } else {
                        launchPermissionActivity()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.performClick() // accompany the touch handling with the accessibility click
                    stopRecording()
                    true
                }
                else -> false
            }
        }
        return layoutHolder.rootView
    }


    /* Overrides onWindowShown from InputMethodService */
    override fun onWindowShown() {
        super.onWindowShown()
        // the input view is cached; if the theme or dynamic-colors setting changed in settings, rebuild it so the change shows
        if (inputViewThemeSignature != currentThemeSignature()) {
            setInputView(onCreateInputView())
        }
        // re-evaluate on every show, so granting via the trampoline (or system settings) clears the
        // warning and re-enables the mic without restarting the IME
        refreshPermissionState()
        // permission takes priority; when granted, also verify the model and warn (disabling the mic) if it is unusable
        refreshModelState()
        // re-read the language mode/favourites (settings may have changed) and reflect them on the panel
        configureLanguageSwitcher()
    }


    /* Overrides onFinishInputView from InputMethodService */
    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        // leaving the input view mid-hold: drop the capture and release the recorder
        if (RecorderHelper.isRecording) {
            cancelCountdown()
            RecorderHelper.cancel()
            showRecordingState(false)
        }
    }


    /* Overrides onDestroy from InputMethodService */
    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        // free the resident native model — releaseAsync queues on the whisper dispatcher, so it waits out any in-flight transcription
        WhisperBridge.releaseAsync()
    }


    /* Opens the app's settings screen from the input view */
    private fun openSettings() {
        val intent: Intent = Intent(this, MainActivity::class.java).apply {
            // an IME service has no activity task of its own; CLEAR_TOP avoids stacking duplicate settings screens
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }


    /* Builds a signature of the theme-affecting preferences; onWindowShown compares it to detect a settings change */
    private fun currentThemeSignature(): String =
        "${PreferencesHelper.loadThemeSelection()}|${PreferencesHelper.loadDynamicColorsEnabled()}"


    /* Starts push-to-talk capture, shows the recording indicator, and starts the cap countdown */
    private fun startRecording() {
        if (RecorderHelper.start()) {
            showRecordingState(true)
            startCountdown()
        }
    }


    /* Stops capture, cancels the countdown, hides the indicator, then transcribes the samples off the main thread */
    private fun stopRecording() {
        if (!RecorderHelper.isRecording) return
        cancelCountdown()
        showRecordingState(false)
        serviceScope.launch {
            val samples: FloatArray = RecorderHelper.stop()
            Log.i(TAG, "Push-to-talk captured ${samples.size} samples.")
            // skip the phantom zero-sample capture (the cap+release double-stop edge, → P7.3) — no point loading the model for it
            if (samples.isNotEmpty()) {
                transcribe(samples)
            }
        }
    }


    /* Ensures the model is loaded, transcribes the captured samples, and commits the result to the focused field */
    private suspend fun transcribe(samples: FloatArray) {
        showBusyState(true)
        try {
            // loads lazily on first use, reuses the resident model, reloads if the picked model changed;
            // false means no usable model (none selected / unreadable) — skip quietly, the panel warning is P7.2
            if (WhisperBridge.ensureModelLoaded(this)) {
                // null (auto mode) enables whisper's auto-detection; otherwise the active favourite ISO code
                val transcript: String? = WhisperBridge.transcribe(samples, resolveTranscriptionLanguage())
                if (transcript != null) {
                    Log.i(TAG, "Transcript: $transcript")
                    commitTranscript(transcript)
                }
            }
        } finally {
            showBusyState(false)
        }
    }


    /* Resolves the transcription language: null (auto-detect) in auto mode, else the active favourite ISO code */
    private fun resolveTranscriptionLanguage(): String? {
        if (PreferencesHelper.loadAutoDetectLanguage()) return null
        return activeLanguageCode ?: PreferencesHelper.loadLanguageOne()
    }


    /* Runs the transcript through the V2 processor seam and commits it into the focused field at the cursor */
    private fun commitTranscript(transcript: String) {
        val text: String = TranscriptProcessor.process(transcript)
        // empty result commits nothing; the "nothing recognized" feedback for this case arrives in P7.3
        if (text.isEmpty()) return
        // currentInputConnection is null when the field is gone (e.g. the user left mid-transcription) — commits nothing
        // append a trailing space so consecutive dictations don't run together
        currentInputConnection?.commitText("$text ", 1)
    }


    /* Ticks the remaining seconds on the panel and hard-stops at the cap, exactly like a release */
    private fun startCountdown() {
        countdownJob = serviceScope.launch {
            for (remaining in Keys.MAX_RECORDING_SECONDS downTo 1) {
                layoutHolder.countdownText.text = remaining.toString()
                delay(1000L)
            }
            // cap reached — clear first so stopRecording's cancel is a no-op, then stop exactly like a release
            countdownJob = null
            stopRecording()
        }
    }


    /* Cancels the running cap countdown (early release or leaving the input view) */
    private fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
    }


    /* Shows or hides the recording indicator on the panel */
    private fun showRecordingState(recording: Boolean) {
        if (!::layoutHolder.isInitialized) return
        layoutHolder.recordingIndicator.visibility = if (recording) View.VISIBLE else View.INVISIBLE
    }


    /* Shows or hides the transcribing busy state: spinner in the slot, countdown text view relabelled "Transcribing…" and disabled */
    private fun showBusyState(busy: Boolean) {
        if (!::layoutHolder.isInitialized) return
        layoutHolder.recordButton.isEnabled = !busy
        if (busy) {
            // reuse the countdown text view
            layoutHolder.countdownText.setText(R.string.input_view_transcribing)
            layoutHolder.recordingIndicator.visibility = View.VISIBLE
         } else {
            layoutHolder.recordingIndicator.visibility = View.INVISIBLE
            layoutHolder.countdownText.text = ""
        }
    }


    /* Reflects the language mode on the panel: hides the selector in auto mode, otherwise labels the two
       favourite-language buttons and keeps the active choice checked across IME show/hide */
    private fun configureLanguageSwitcher() {
        if (!::layoutHolder.isInitialized) return
        // auto-detect mode: no per-utterance choice — hide the selector; transcribe resolves to auto
        if (PreferencesHelper.loadAutoDetectLanguage()) {
            layoutHolder.languageSwitcher.visibility = View.GONE
            return
        }
        // settings may have changed the favourites since the last show — relabel from the current prefs
        favouriteLanguageOne = PreferencesHelper.loadLanguageOne()
        favouriteLanguageTwo = PreferencesHelper.loadLanguageTwo()
        layoutHolder.languageButtonOne.text = favouriteLanguageOne.uppercase()
        layoutHolder.languageButtonTwo.text = favouriteLanguageTwo.uppercase()
        layoutHolder.languageSwitcher.visibility = View.VISIBLE
        // keep the active choice across show/hide; fall back to the first favourite when unset or no longer offered
        if (activeLanguageCode == favouriteLanguageTwo) {
            layoutHolder.languageSwitcher.check(layoutHolder.languageButtonTwo.id)
        } else {
            activeLanguageCode = favouriteLanguageOne
            layoutHolder.languageSwitcher.check(layoutHolder.languageButtonOne.id)
        }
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
            layoutHolder.modelWarningView.setOnClickListener { launchPermissionActivity() }
            layoutHolder.modelWarningView.visibility = View.VISIBLE
        }
    }


    /* Reflects the stored model's validity on the panel while the mic permission is held: warns and disables the
       mic when the shared ModelHelper check reports the model unusable, clears the warning when it is valid */
    private fun refreshModelState() {
        if (!::layoutHolder.isInitialized) return
        // permission has priority and owns the banner; only check the model once the mic permission is granted
        if (!hasRecordAudioPermission()) return
        serviceScope.launch {
            val state: ModelHelper.ModelState = withContext(Dispatchers.IO) { ModelHelper.checkModel(this@VoiceInputService) }
            // a permission revoke during the off-main check hands the banner back to permission handling
            if (!hasRecordAudioPermission()) return@launch
            if (state == ModelHelper.ModelState.VALID) {
                layoutHolder.modelWarningView.visibility = View.GONE
                layoutHolder.recordButton.isEnabled = true
            } else {
                layoutHolder.modelWarningText.setText(R.string.input_view_model_warning)
                layoutHolder.modelWarningView.setOnClickListener { openSettings() }
                layoutHolder.modelWarningView.visibility = View.VISIBLE
                layoutHolder.recordButton.isEnabled = false
            }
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
