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


package io.github.darthigi.dictatedroid

import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.util.Log
import android.util.TypedValue
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.Window
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.darthigi.dictatedroid.helpers.AppThemeHelper
import io.github.darthigi.dictatedroid.helpers.CrashLogHelper
import io.github.darthigi.dictatedroid.helpers.ModelHelper
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper
import io.github.darthigi.dictatedroid.helpers.RecorderHelper
import io.github.darthigi.dictatedroid.text.DictationTimings
import io.github.darthigi.dictatedroid.text.HallucinationFilter
import io.github.darthigi.dictatedroid.text.InsertionFitter
import io.github.darthigi.dictatedroid.text.SensitiveField
import io.github.darthigi.dictatedroid.text.SpeechSections
import io.github.darthigi.dictatedroid.text.SpeechEngine
import io.github.darthigi.dictatedroid.text.UndoInsertion
import io.github.darthigi.dictatedroid.text.WritingMode
import io.github.darthigi.dictatedroid.ui.InputViewLayoutHolder


/* How long the transient "nothing recognized" hint stays on the panel */
private const val NO_SPEECH_FEEDBACK_MILLIS: Long = 1500L

/* How long the reason stays on screen when a writing mode fell back to the word-for-word text */
private const val REWRITE_HINT_MILLIS: Long = 5000L

/* Pause between word deletions while backspace stays held */
private const val WORD_DELETE_REPEAT_MILLIS: Long = 750L

/* How much text around the cursor a dictation is fitted to (spaces, capitals, final period) */
private const val INSERTION_CONTEXT_CHARS: Int = 64

/* How far before the cursor a word delete looks for the word boundary */
private const val WORD_DELETE_LOOKBACK_CHARS: Int = 256

/* How far the finger travels for each cursor step of a background swipe — a feel value, roughly the
   key width AOSP-descended keyboards step by on a space-bar slide, not a derived one */
private const val CURSOR_SWIPE_STEP_DP: Float = 32f

/* Swiping this far up from the mic while holding it locks the recording */
private const val RECORDING_LOCK_DP: Float = 56f

/* How often a running recording is looked at for a section that can be recognized already */
private const val SECTION_POLL_MILLIS: Long = 500L

/* Past the writing-mode limit by this much the recording surely counts as too long, and the model can go */
private const val REWRITE_LIMIT_MARGIN_SECONDS: Int = 5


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

    /* Auto-hides the transient "nothing recognized" hint after a short delay; cancelled when a new recording starts */
    private var noSpeechJob: Job? = null

    /* The in-flight transcription coroutine; cancelled when the user leaves the input view so it can't commit into another field */
    private var transcriptionJob: Job? = null

    /* Stands for the running dictation towards LlmBridge, which keeps its model loaded until the dictation ends */
    private var dictation: Any = Any()

    /* Locked by swiping up while holding the mic: releasing no longer stops the recording, a tap does */
    private var recordingLocked: Boolean = false

    /* Where the finger went down on the mic, and whether this touch ends a locked recording */
    private var recordTouchStartY: Float = 0f
    private var touchEndsLockedRecording: Boolean = false

    /* The seconds left, as last shown, so locking can relabel at once */
    private var recordingSecondsLeft: Int = Keys.MAX_RECORDING_SECONDS

    /* A long dictation is recognized in sections while it is still being recorded (SpeechSections): the job,
       the texts so far, where the next section starts in the recording, and whether a section failed */
    private var sectionJob: Job? = null
    private val sectionTexts: MutableList<String> = mutableListOf()
    private var sectionStart: Int = 0
    private var sectionFailed: Boolean = false

    /* Gets the language model ready while the user is still speaking */
    private var prepareJob: Job? = null

    /* After a rewritten dictation: the text that was inserted and the word-for-word text that can take its place */
    private var undoInserted: String? = null
    private var undoVerbatim: String? = null

    /* Why the last dictation went in word for word although a writing mode was chosen; shown once the busy state clears */
    private var rewriteHint: String? = null


    /* The label of a writing mode as on its button */
    private fun modeLabel(mode: WritingMode): Int = when (mode) {
        WritingMode.VERBATIM -> R.string.input_view_mode_verbatim
        WritingMode.CLEAN -> R.string.input_view_mode_clean
        WritingMode.CALM -> R.string.input_view_mode_calm
        WritingMode.EMOJI -> R.string.input_view_mode_emoji
    }


    /* The writing mode's figures of the dictation being committed — numbers only, for DictationLog */
    private var lastRewriteTiming: DictationTimings.Rewrite? = null

    /* Repeats word deletions while backspace stays held; cancelled on release */
    private var wordDeleteJob: Job? = null

    /* Favourite-language selection state (favourite-languages mode) */
    private var favouriteLanguageOne: String = Keys.DEFAULT_LANGUAGE_ONE
    private var favouriteLanguageTwo: String = Keys.DEFAULT_LANGUAGE_TWO

    /* Active favourite (ISO code) chosen on the panel; held in the service so it survives IME show/hide */
    private var activeLanguageCode: String? = null


    /* Engine of the selected speech model file, from its header — null until checked or for no usable file */
    private var modelEngine: SpeechEngine? = null

    /* Cached result of the last model validity check; the mic stays disabled until a usable model is confirmed */
    private var modelUsable: Boolean = false

    /* True while a transcription is running; the mic is disabled for its duration */
    private var transcribing: Boolean = false

    /* Set while the recording indicator shows (push-to-talk held) */
    private var recordingShown: Boolean = false

    /* The punctuation popup's keys in row order; refreshed with the input view */
    private var punctuationKeys: List<TextView> = emptyList()

    /* The punctuation key under the finger while the space key is held; null while the finger is off the row */
    private var selectedPunctuationKey: TextView? = null

    /* The system's stray-touch threshold; a drag on the panel background has to clear it to count as a cursor swipe */
    private val touchSlop: Int by lazy { ViewConfiguration.get(this).scaledTouchSlop }

    /* CURSOR_SWIPE_STEP_DP in pixels, resolved at use so a density change is picked up */
    private val cursorSwipeStepPixels: Float
        get() = CURSOR_SWIPE_STEP_DP * resources.displayMetrics.density

    /* The pointer that started the current background drag; only that finger drives the cursor */
    private var cursorSwipePointerId: Int = MotionEvent.INVALID_POINTER_ID

    /* The point the next cursor step is measured from; it advances by the steps sent, never snaps to the finger */
    private var cursorSwipeAnchorX: Float = 0f

    /* Where the current background drag started vertically, and whether it has committed to being a cursor swipe */
    private var cursorSwipeStartY: Float = 0f
    private var cursorSwipeActive: Boolean = false

    /* Whether the panel background takes gestures (cursor swipe, double tap); re-read from settings on every show */
    private var panelGesturesEnabled: Boolean = Keys.DEFAULT_PANEL_GESTURES

    /* Spots a double tap on the panel background; it only reads the stream, so the drag handling keeps the gesture */
    private val backgroundTapDetector: GestureDetector by lazy {
        GestureDetector(this, object: GestureDetector.SimpleOnGestureListener () {
            override fun onDoubleTap(event: MotionEvent): Boolean {
                insertLineBreak()
                return true
            }
        })
    }


    /* Overrides onCreateInputView from InputMethodService */
    override fun onCreateInputView(): View {
        Log.v(TAG, "Creating input view.")
        // a recreation mid-hold (e.g. rotation) orphans the capture from its old view — abandon it so the fresh panel is clean
        abandonRecording()
        // the service outlives the input view, so a rebuild would otherwise inherit a drag left in flight
        resetCursorSwipe()
        layoutHolder = InputViewLayoutHolder(this)
        // the popup keys are hit-tested by hand while the space key is held — keep them in the order they sit in the row
        punctuationKeys = listOf(
            layoutHolder.punctuationCommaKey,
            layoutHolder.punctuationPeriodKey,
            layoutHolder.punctuationQuestionKey,
            layoutHolder.punctuationExclamationKey
        )
        // the panel draws edge-to-edge under the navigation bar; pad the content up out of the bars
        // (the background still flows underneath) so the controls are not obscured
        ViewCompat.setOnApplyWindowInsetsListener(layoutHolder.rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        // a rebuilt view (theme change in settings or a system theme switch) joins an already-attached window
        // whose insets pass has run — request a fresh dispatch on attach so the listener above fires
        layoutHolder.rootView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) { ViewCompat.requestApplyInsets(view) }
            override fun onViewDetachedFromWindow(view: View) { }
        })
        inputViewThemeSignature = currentThemeSignature()
        layoutHolder.settingsButton.setOnClickListener { openSettings() }
        layoutHolder.keyboardButton.setOnClickListener { switchBackToKeyboard() }
        // space: a tap acts like a hardware space key
        layoutHolder.spaceBarButton.setOnClickListener {
            clearUndo()
            sendDownUpKeyEvents(KeyEvent.KEYCODE_SPACE)
        }
        // holding space opens the punctuation popup; returning true also swallows the pending click,
        // so a hold never types a space on release — only a plain tap does
        layoutHolder.spaceBarButton.setOnLongClickListener {
            showPunctuationRow()
            true
        }
        // watch the moves that pick a punctuation key and the release that ends a hold — not consuming
        // keeps the key's own touch handling intact
        layoutHolder.spaceBarButton.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> selectPunctuationKey(punctuationKeyAt(view, event))
                // the selection has to be read before hiding — hidePunctuationRow clears it
                MotionEvent.ACTION_UP -> {
                    commitPunctuation(selectedPunctuationKey)
                    hidePunctuationRow()
                }
                // a cancelled gesture was taken away rather than finished: abandon it, commit nothing
                MotionEvent.ACTION_CANCEL -> hidePunctuationRow()
            }
            false
        }
        // backspace: a tap acts like a hardware backspace, holding deletes word by word until release
        layoutHolder.backspaceButton.setOnClickListener {
            clearUndo()
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
        layoutHolder.backspaceButton.setOnLongClickListener {
            startWordDelete()
            true
        }
        // watch only for the release that ends a hold — not consuming keeps the button's own touch handling intact
        layoutHolder.backspaceButton.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> stopWordDelete()
            }
            false
        }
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
        // the chosen writing mode is kept across sessions
        // two rows, one choice: a check in one row clears the other; unchecking the chosen button checks it again
        val onModeChecked = MaterialButtonToggleGroup.OnButtonCheckedListener { _, checkedId, isChecked ->
            if (updatingModeButtons) return@OnButtonCheckedListener
            val mode: WritingMode = modeOfButton(checkedId)
            if (isChecked) {
                if (mode == WritingMode.VERBATIM) {
                    // word for word right after a rewrite: put back what was said
                    if (undoInserted != null) undoRewrite()
                }
                PreferencesHelper.saveWritingMode(mode.rawValue)
                showWritingMode(mode)
            } else if (mode.rawValue == PreferencesHelper.loadWritingMode()) {
                showWritingMode(mode)
            }
        }
        layoutHolder.modeRowVerbatim.addOnButtonCheckedListener(onModeChecked)
        layoutHolder.modeSwitcher.addOnButtonCheckedListener(onModeChecked)
        layoutHolder.recordButton.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // consuming the event skips the button's own onTouchEvent, so drive its pressed/ripple visual by hand
                    view.drawableHotspotChanged(event.x, event.y)
                    view.isPressed = true
                    recordTouchStartY = event.rawY
                    if (recordingLocked && RecorderHelper.isRecording) {
                        // a locked recording ends with this tap, on release
                        touchEndsLockedRecording = true
                    }
                    // the mic is disabled without the permission, but re-check at action time: a mid-session
                    // revoke while the panel stays shown is not caught by onWindowShown
                    else if (hasRecordAudioPermission()) {
                        startRecording()
                    } else {
                        launchPermissionActivity()
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    // swiping up while holding locks the recording, so a long dictation needs no held finger
                    val lockDistance: Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, RECORDING_LOCK_DP, resources.displayMetrics)
                    if (RecorderHelper.isRecording && !recordingLocked && recordTouchStartY - event.rawY > lockDistance) lockRecording()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    view.performClick() // accompany the touch handling with the accessibility click
                    // a locked recording goes on after the swipe's release and stops on the next tap
                    if (!recordingLocked || touchEndsLockedRecording) stopRecording()
                    touchEndsLockedRecording = false
                    true
                }
                else -> false
            }
        }
        // cursor swipe: a horizontal drag across the panel's free background moves the insertion point,
        // the way sliding along a soft keyboard's space bar does. The root only ever sees touches no
        // control consumed, so every key keeps its own gesture untouched.
        layoutHolder.rootView.setOnTouchListener { _, event ->
            // gestures switched off in settings: claim nothing, so neither a swipe nor a double tap can start
            if (!panelGesturesEnabled) {
                false
            } else {
                // double tap: a line break where the field takes one. The detector reports, it never consumes —
                // the branches below still decide the gesture, so a tap that turns into a drag stays a cursor swipe.
                backgroundTapDetector.onTouchEvent(event)
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        cursorSwipePointerId = event.getPointerId(0)
                        cursorSwipeAnchorX = event.x
                        cursorSwipeStartY = event.y
                        cursorSwipeActive = false
                        // a non-clickable ConstraintLayout returns false from its own onTouchEvent, so the
                        // listener has to claim the gesture here or none of the moves ever arrive
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        stepCursorOnSwipe(event)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        resetCursorSwipe()
                        true
                    }
                    // any further finger is ignored: it neither starts a drag nor takes over one in flight
                    else -> false
                }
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
        // tint the IME's navigation-bar controls (dismiss chevron + IME switcher) to match the panel background
        applyNavigationBarAppearance()
        // re-evaluate on every show, so granting via the trampoline (or system settings) clears the
        // warning and re-enables the mic without restarting the IME
        refreshPermissionState()
        // permission takes priority; when granted, also verify the model and warn (disabling the mic) if it is unusable
        refreshModelState()
        // re-read the language mode/favourites (settings may have changed) and reflect them on the panel
        configureLanguageSwitcher()
        // a language model may have been selected or removed, and the field may be a password field
        configureModeSwitcher()
        // settings may have switched the panel gestures on or off since the last show
        panelGesturesEnabled = PreferencesHelper.loadPanelGesturesEnabled()
    }


    /* Overrides onStartInputView from InputMethodService */
    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        // another field: no writing modes in a password field, and nothing left to undo from the field before
        if (::layoutHolder.isInitialized) configureModeSwitcher()
        if (!restarting) clearUndo()
    }


    /* Overrides onFinishInputView from InputMethodService */
    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        clearUndo()
        // leaving the panel: abandon any in-flight capture, cancel a running transcription so it can't commit into
        // another field, and drop the transient hint — a later return starts from a clean baseline
        abandonRecording()
        transcriptionJob?.cancel()
        stopWordDelete()
        hidePunctuationRow()
        resetCursorSwipe()
        hideNoSpeechFeedback()
    }


    /* Overrides onDestroy from InputMethodService */
    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        // free the resident native model — releaseAsync queues on the whisper dispatcher, so it waits out any in-flight transcription
        WhisperBridge.releaseAsync()
        LlmBridge.releaseAsync()
    }


    /* Overrides onTrimMemory from InputMethodService — the language model is the largest thing this app holds */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) LlmBridge.releaseAsync()
    }


    /* Opens the app's settings screen from the input view */
    private fun openSettings() {
        val intent: Intent = Intent(this, MainActivity::class.java).apply {
            // an IME service has no activity task of its own; CLEAR_TOP avoids stacking duplicate settings screens
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }


    /* Returns to a regular keyboard: the previous IME when the system remembers one, otherwise the next
       enabled IME; as a last resort (nothing to rotate to) the system keyboard picker */
    private fun switchBackToKeyboard() {
        // no previous IME is recorded when DictateDroid was selected directly (picker/settings) or after a reboot
        if (switchToPreviousInputMethod()) return
        if (switchToNextInputMethod(false)) return
        // nothing to switch to (e.g. DictateDroid is the only enabled keyboard) — let the user pick
        getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }


    /* Builds a signature of the theme-affecting preferences; onWindowShown compares it to detect a settings change */
    private fun currentThemeSignature(): String =
        "${PreferencesHelper.loadThemeSelection()}|${PreferencesHelper.loadDynamicColorsEnabled()}"


    /* Matches the IME window's navigation-bar icon tint to the panel: dark icons on a light panel, light on a dark one.
       Without this the system keeps its default light icons, which vanish on the light theme's light panel. */
    private fun applyNavigationBarAppearance() {
        val imeWindow: Window = window?.window ?: return
        val lightPanel: Boolean = AppThemeHelper.resolveNightMode(this) == Configuration.UI_MODE_NIGHT_NO
        WindowCompat.getInsetsController(imeWindow, imeWindow.decorView).isAppearanceLightNavigationBars = lightPanel
    }


    /* Starts push-to-talk capture, shows the recording indicator, and starts the cap countdown */
    private fun startRecording() {
        if (RecorderHelper.start()) {
            // clear any lingering "nothing recognized" hint before the recording indicator reclaims the same slot
            hideNoSpeechFeedback()
            clearUndo()
            showRecordingState(true)
            startCountdown()
            startSectionRecognition()
            dictation = Any()
            LlmBridge.hold(dictation)
            prepareWritingMode()
        }
    }


    /* While the user speaks, the speech model is idle: let the language model load and read the instruction of
       the chosen writing mode now, so the wait after the dictation is short */
    private fun prepareWritingMode() {
        val mode: WritingMode = activeWritingMode()
        if (mode == WritingMode.VERBATIM) return
        prepareJob?.cancel()
        prepareJob = serviceScope.launch {
            LlmBridge.prepare(this@VoiceInputService, mode, TranscriptProcessor.usesSwissSpelling(), TranscriptProcessor.customTerms())
        }
    }


    /* The writing mode a dictation goes through now: the one chosen on the panel, or word for word when the
       writing modes are not on offer (no language model, a password field) */
    private fun activeWritingMode(): WritingMode {
        if (!LlmBridge.isAvailable() || isSensitiveField()) return WritingMode.VERBATIM
        return WritingMode.entries.firstOrNull { it.rawValue == PreferencesHelper.loadWritingMode() } ?: WritingMode.VERBATIM
    }


    /* Shows the row of writing modes when they are on offer and marks the chosen one */
    private fun configureModeSwitcher() {
        val offered: Boolean = LlmBridge.isAvailable() && !isSensitiveField()
        layoutHolder.modeRowVerbatim.visibility = if (offered) View.VISIBLE else View.GONE
        layoutHolder.modeSwitcher.visibility = if (offered) View.VISIBLE else View.GONE
        if (!offered) return
        showWritingMode(WritingMode.fromRawValue(PreferencesHelper.loadWritingMode()))
        applyModeButtonState()
    }


    /* Set while the service itself checks mode buttons, so the listener does not take it for a tap */
    private var updatingModeButtons: Boolean = false

    private fun buttonOfMode(mode: WritingMode): MaterialButton = when (mode) {
        WritingMode.VERBATIM -> layoutHolder.modeButtonVerbatim
        WritingMode.CLEAN -> layoutHolder.modeButtonClean
        WritingMode.CALM -> layoutHolder.modeButtonCalm
        WritingMode.EMOJI -> layoutHolder.modeButtonEmoji
    }

    private fun modeOfButton(id: Int): WritingMode =
        WritingMode.entries.firstOrNull { buttonOfMode(it).id == id } ?: WritingMode.VERBATIM


    /* Checks exactly the button of [mode] across both rows */
    private fun showWritingMode(mode: WritingMode) {
        updatingModeButtons = true
        try {
            if (mode == WritingMode.VERBATIM) {
                layoutHolder.modeSwitcher.clearChecked()
                layoutHolder.modeRowVerbatim.check(layoutHolder.modeButtonVerbatim.id)
            } else {
                layoutHolder.modeRowVerbatim.clearChecked()
                layoutHolder.modeSwitcher.check(buttonOfMode(mode).id)
            }
        } finally {
            updatingModeButtons = false
        }
    }


    /* Offers to put the word-for-word text in place of the rewritten one just inserted */
    private fun offerUndo(inserted: String, verbatim: String) {
        if (inserted == verbatim) return
        undoInserted = inserted
        undoVerbatim = verbatim
    }


    /* Withdraws the offer: another key was used, another dictation started, or the field changed */
    private fun clearUndo() {
        undoInserted = null
        undoVerbatim = null
        // the hint on how to undo is void with the offer
        if (::layoutHolder.isInitialized && layoutHolder.noSpeechText.text == getString(R.string.input_view_undo_hint)) hideNoSpeechFeedback()
    }


    /* Replaces the rewritten text with what was said — only while it still stands right before the cursor */
    private fun undoRewrite() {
        val inserted: String = undoInserted ?: return clearUndo()
        val verbatim: String = undoVerbatim ?: return clearUndo()
        clearUndo()
        val inputConnection: InputConnection = currentInputConnection ?: return
        if (isSensitiveField()) return
        if (!UndoInsertion.canReplace(inputConnection.getTextBeforeCursor(inserted.length, 0), inserted)) return
        // one edit, so the editor never sees the field without either text
        inputConnection.beginBatchEdit()
        inputConnection.deleteSurroundingText(inserted.length, 0)
        inputConnection.commitText(verbatim, 1)
        inputConnection.endBatchEdit()
    }


    /* Stops capture, cancels the countdown, hides the indicator, then transcribes the samples off the main thread */
    private fun stopRecording() {
        if (!RecorderHelper.isRecording) return
        cancelCountdown()
        showRecordingState(false)
        val ending: Any = dictation
        val job: Job = serviceScope.launch {
            val samples: FloatArray = RecorderHelper.stop()
            Log.i(TAG, "Push-to-talk captured ${samples.size} samples.")
            // skip the phantom zero-sample capture (the cap+release double-stop edge) — no point loading the model for it
            if (samples.isNotEmpty()) {
                transcribe(samples)
            }
        }
        transcriptionJob = job
        // also when nothing was recognized or the field was left
        job.invokeOnCompletion { LlmBridge.endHold(ending) }
    }


    /* Ensures the model is loaded, transcribes the captured samples, and commits the result to the focused field */
    private suspend fun transcribe(samples: FloatArray) {
        showBusyState(true)
        // set when inference ran but produced no usable text — the hint is shown once the busy state clears
        var recognizedNothing = false
        rewriteHint = null
        try {
            // an accidental tap: a short recording without a stretch of speech — skip the model, whisper would
            // only invent a "Thank you." for it
            if (HallucinationFilter.isAccidentalRecording(samples)) {
                recognizedNothing = true
            }
            // loads lazily on first use, reuses the resident model, reloads if the picked model changed;
            // false means the model is no longer usable — handled in the else branch below
            else if (WhisperBridge.ensureModelLoaded(this)) {
                val engine: SpeechEngine = WhisperBridge.loadedEngine ?: SpeechEngine.WHISPER
                // null (auto mode) enables whisper's auto-detection; otherwise the active favourite ISO code.
                // Parakeet detects the language itself: the clean-up then guesses it from the text
                val language: String? = if (engine == SpeechEngine.PARAKEET) null else resolveTranscriptionLanguage()
                val startTime: Long = SystemClock.elapsedRealtime()
                // beyond one section the dictation is recognized in sections, most of them already while recording
                val transcript: String? =
                    if (samples.size > SpeechSections.LONGEST_SECONDS * SpeechSections.SAMPLE_RATE) recognizeInSections(samples)
                    else WhisperBridge.transcribe(samples, language)
                val recognitionMillis: Long = SystemClock.elapsedRealtime() - startTime
                lastRewriteTiming = null
                if (transcript != null) {
                    // never log dictated text: logcat is readable by adb and by apps holding READ_LOGS
                    Log.i(TAG, "Transcript produced (${transcript.length} chars).")
                    recognizedNothing = !commitTranscript(transcript, samples, language, engine)
                }
                // numbers only, never text: shown under Settings → About so a slow phone can be reported with figures
                DictationLog.add(
                    DictationTimings.Entry(
                        audioMillis = samples.size / 16L, loadMillis = WhisperBridge.lastLoadMillis,
                        recognitionMillis = recognitionMillis,
                        engine = engine.label, model = PreferencesHelper.loadModelDisplayName(),
                        cpu = WhisperBridge.cpuFeatures ?: "", failed = transcript == null,
                        rewrite = lastRewriteTiming
                    )
                )
            } else {
                // the model became unusable since the panel last checked (e.g. the file vanished) — warn and drop the
                // mic gate so the panel stays consistent; the finally re-applies the mic state, onWindowShown re-checks
                modelUsable = false
                showModelWarning()
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            // an unexpected failure must not take the keyboard down with it — record it for the settings screen
            CrashLogHelper.record("Transcription failed", exception)
            recognizedNothing = true
        } finally {
            showBusyState(false)
        }
        // showBusyState(false) clears the shared indicator slot, so surface the hint only afterwards
        if (recognizedNothing) showNoSpeechFeedback()
        else rewriteHint?.let { hint -> showNoSpeechFeedback(hint, REWRITE_HINT_MILLIS) }
            // a rewritten text: tell once how to get back what was said
            ?: undoInserted?.let { showNoSpeechFeedback(getString(R.string.input_view_undo_hint), REWRITE_HINT_MILLIS) }
        rewriteHint = null
    }


    /* Resolves the transcription language: null (auto-detect) in auto mode, else the active favourite ISO code */
    private fun resolveTranscriptionLanguage(): String? {
        if (PreferencesHelper.loadAutoDetectLanguage()) return null
        return activeLanguageCode ?: PreferencesHelper.loadLanguageOne()
    }


    /* Starts hold-to-delete: removes the word before the cursor, then repeats until release or nothing is left */
    private fun startWordDelete() {
        wordDeleteJob?.cancel()
        wordDeleteJob = serviceScope.launch {
            while (deletePreviousWord()) {
                delay(WORD_DELETE_REPEAT_MILLIS)
            }
        }
    }


    /* Stops the hold-to-delete repeat (backspace released or input view left) */
    private fun stopWordDelete() {
        wordDeleteJob?.cancel()
        wordDeleteJob = null
    }


    /* Deletes the word before the cursor including surplus whitespace, keeping exactly one separator character
       (space or newline) between the remaining text and the cursor; returns whether anything was deleted */
    private fun deletePreviousWord(): Boolean {
        clearUndo()
        val inputConnection = currentInputConnection ?: return false
        // a password field is never read: delete one character per repeat instead of a word
        if (isSensitiveField()) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            return true
        }
        val before: CharSequence = inputConnection.getTextBeforeCursor(WORD_DELETE_LOOKBACK_CHARS, 0) ?: return false
        // walk back over the trailing whitespace, the word, then the separator run before the word
        var index: Int = before.length
        while (index > 0 && before[index - 1].isWhitespace()) index--
        while (index > 0 && !before[index - 1].isWhitespace()) index--
        val wordStart: Int = index
        while (index > 0 && before[index - 1].isWhitespace()) index--
        // keep the last separator character so the cursor lands one space after the remaining text;
        // a word at the very start has no separator — delete everything, no stray leading space
        val keepUpTo: Int = if (index < wordStart) index + 1 else index
        val deleteLength: Int = before.length - keepUpTo
        if (deleteLength <= 0) return false
        inputConnection.deleteSurroundingText(deleteLength, 0)
        return true
    }


    /* True when the focused field must not be read: a password field, or one whose app asks keyboards not to
       learn from it (incognito tabs). Then nothing before or after the cursor is ever requested. */
    private fun isSensitiveField(): Boolean {
        val editorInfo = currentInputEditorInfo ?: return true
        return SensitiveField.isSensitive(editorInfo.inputType, editorInfo.imeOptions)
    }


    /* Cleans the transcript (invented text, fillers, dictionary, e-mail addresses, times), sends it through the
       chosen writing mode and commits it at the cursor, fitted to the text around it; returns whether anything
       was committed. A dictation is never lost: whatever fails, the text goes in as it was said. */
    private suspend fun commitTranscript(transcript: String, samples: FloatArray, language: String?, engine: SpeechEngine): Boolean {
        val sensitive: Boolean = isSensitiveField()
        val verbatim: String = try {
            val spoken: String = TranscriptProcessor.withoutHallucinations(transcript, samples, engine)
            // empty or whitespace-only means nothing was recognized — commit nothing; the caller shows a subtle hint instead
            if (spoken.isBlank()) return false
            // a password field gets exactly what was said: no clean-up
            if (sensitive) spoken.trim() else TranscriptProcessor.process(spoken, language)
        } catch (exception: Exception) {
            CrashLogHelper.record("Text clean-up failed, inserted the plain transcript", exception)
            transcript.trim()
        }
        if (verbatim.isBlank()) return false
        if (sensitive) {
            // a password field is never read and gets no added space
            currentInputConnection?.commitText(verbatim, 1)
            return true
        }

        var rewritten: String? = null
        val mode: WritingMode = activeWritingMode()
        if (mode != WritingMode.VERBATIM && samples.size > Keys.MAX_REWRITE_SECONDS * SpeechSections.SAMPLE_RATE) {
            // a writing mode would take minutes for this and outgrow the language model's context
            rewriteHint = getString(R.string.input_view_rewrite_too_long)
        } else if (mode != WritingMode.VERBATIM) {
            showRewritingState()
            val rewriteStart: Long = SystemClock.elapsedRealtime()
            // never throws except when cancelled (the user left the field): then nothing is committed anywhere
            val outcome: LlmBridge.Outcome = LlmBridge.rewrite(
                this, mode, verbatim, fallback = verbatim,
                swissSpelling = TranscriptProcessor.usesSwissSpelling(),
                protectedTerms = TranscriptProcessor.customTerms()
            )
            lastRewriteTiming = DictationTimings.Rewrite(
                mode = getString(modeLabel(mode)), totalMillis = SystemClock.elapsedRealtime() - rewriteStart,
                loadMillis = outcome.loadMillis, instruction = LlmBridge.lastInstructionSource.name,
                readMillis = outcome.stats?.promptMillis ?: 0L, writeMillis = outcome.stats?.generationMillis ?: 0L,
                failed = outcome.failure != null, waitMillis = outcome.waitMillis
            )
            if (outcome.failure != null) {
                rewriteHint = getString(R.string.input_view_rewrite_failed, LlmBridge.failureText(this, outcome.failure))
            } else {
                rewritten = outcome.text
            }
        }
        insertDictation(verbatim, rewritten)
        return true
    }


    /* Commits a dictation at the cursor: the rewritten text if there is one, else the word-for-word text. With
       a rewritten text the word-for-word one is kept at hand for the undo button. */
    private fun insertDictation(verbatim: String, rewritten: String?) {
        // currentInputConnection is null when the field is gone (e.g. the user left mid-transcription) — commits nothing
        val inputConnection: InputConnection = currentInputConnection ?: return
        // spaces, capitals and the final period follow the text around the cursor; without fitting, a trailing
        // space keeps consecutive dictations from running together
        var before = ""
        var after = ""
        val fitting: Boolean = PreferencesHelper.loadFitInsertion()
        if (fitting) {
            before = inputConnection.getTextBeforeCursor(INSERTION_CONTEXT_CHARS, 0)?.toString() ?: ""
            after = inputConnection.getTextAfterCursor(INSERTION_CONTEXT_CHARS, 0)?.toString() ?: ""
        }
        fun fitted(text: String): String = try {
            if (fitting) InsertionFitter.fit(text, before, after) else "$text "
        } catch (exception: Exception) {
            CrashLogHelper.record("Fitting the text failed, inserted it plainly", exception)
            "$text "
        }
        // compute first, commit once
        val inserted: String = fitted(rewritten ?: verbatim)
        val alternative: String? = if (rewritten != null) fitted(verbatim) else null
        inputConnection.commitText(inserted, 1)
        if (alternative != null) offerUndo(inserted, alternative)
    }


    /* Ticks the remaining seconds on the panel and hard-stops at the cap, exactly like a release */
    private fun startCountdown() {
        countdownJob = serviceScope.launch {
            for (remaining in Keys.MAX_RECORDING_SECONDS downTo 1) {
                recordingSecondsLeft = remaining
                showRecordingTime()
                // too long for a writing mode by now: give the language model's memory back to the recognition
                if (Keys.MAX_RECORDING_SECONDS - remaining == Keys.MAX_REWRITE_SECONDS + REWRITE_LIMIT_MARGIN_SECONDS) LlmBridge.releaseAsync()
                delay(1000L)
            }
            // cap reached — clear first so stopRecording's cancel is a no-op, then stop exactly like a release
            countdownJob = null
            stopRecording()
        }
    }


    /* Shows the time left as m:ss with what the mic does now: swipe up to lock, or tap to stop once locked */
    private fun showRecordingTime() {
        if (!::layoutHolder.isInitialized) return
        val time: String = String.format(Locale.ROOT, "%d:%02d", recordingSecondsLeft / 60, recordingSecondsLeft % 60)
        layoutHolder.statusText.text =
            getString(if (recordingLocked) R.string.input_view_recording_locked else R.string.input_view_recording_lock_hint, time)
    }


    /* Locks the running recording: the mic turns into a stop button */
    private fun lockRecording() {
        recordingLocked = true
        layoutHolder.recordButton.setText(R.string.record_button_stop)
        layoutHolder.recordButton.setIconResource(R.drawable.ic_stop_24)
        layoutHolder.recordButton.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        showRecordingTime()
    }


    /* Back to push-to-talk after a recording ends */
    private fun unlockRecording() {
        if (!recordingLocked) return
        recordingLocked = false
        touchEndsLockedRecording = false
        if (!::layoutHolder.isInitialized) return
        layoutHolder.recordButton.setText(R.string.record_button_label)
        layoutHolder.recordButton.setIconResource(R.drawable.ic_mic_24)
    }


    /* Starts looking at the running recording for sections that can be recognized already */
    private fun startSectionRecognition() {
        sectionJob?.cancel()
        sectionTexts.clear()
        sectionStart = 0
        sectionFailed = false
        val longest: Int = (SpeechSections.LONGEST_SECONDS * SpeechSections.SAMPLE_RATE).toInt()
        sectionJob = serviceScope.launch {
            while (RecorderHelper.isRecording) {
                delay(SECTION_POLL_MILLIS)
                val count: Int = RecorderHelper.sampleCount
                if (count - sectionStart <= longest) continue
                val audio: FloatArray = RecorderHelper.samples(sectionStart, count)
                val cut: Int = SpeechSections.nextCut(audio, 0, audio.size, final = false) ?: continue
                // a model that is not usable is reported once the recording ends
                if (!recognizeSection(audio.copyOf(cut))) break
                sectionStart += cut
            }
        }
    }


    /* Recognizes one section and keeps its text; false when the speech model cannot be used */
    private suspend fun recognizeSection(samples: FloatArray): Boolean {
        if (!WhisperBridge.ensureModelLoaded(this)) return false
        val engine: SpeechEngine = WhisperBridge.loadedEngine ?: SpeechEngine.WHISPER
        val language: String? = if (engine == SpeechEngine.PARAKEET) null else resolveTranscriptionLanguage()
        val text: String? = WhisperBridge.transcribe(samples, language)
        if (text == null) {
            sectionFailed = true
            return true
        }
        // a section with only a pause or noise must not add an invented "Thank you."
        val kept: String = TranscriptProcessor.withoutHallucinations(text, samples, engine).trim()
        if (kept.isNotEmpty()) sectionTexts.add(kept)
        return true
    }


    /* The text of a long dictation: the sections recognized while recording, then the rest. Null when nothing
       could be recognized because every section failed */
    private suspend fun recognizeInSections(samples: FloatArray): String? {
        // the job ends with the recording, after the section it may be on
        sectionJob?.join()
        sectionJob = null
        for (cut in SpeechSections.cuts(samples, sectionStart)) {
            recognizeSection(samples.copyOfRange(sectionStart, cut))
            sectionStart = cut
        }
        if (sectionTexts.isEmpty() && sectionFailed) return null
        return sectionTexts.joinToString(" ")
    }


    /* Cancels the running cap countdown (early release or leaving the input view) */
    private fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
    }


    /* Abandons an in-flight push-to-talk capture and its countdown (input view torn down or recreated mid-hold) */
    private fun abandonRecording() {
        if (!RecorderHelper.isRecording) return
        cancelCountdown()
        RecorderHelper.cancel()
        sectionJob?.cancel()
        sectionJob = null
        LlmBridge.endHold(dictation)
        showRecordingState(false)
    }


    /* Shows or hides the recording indicator on the panel */
    private fun showRecordingState(recording: Boolean) {
        if (!::layoutHolder.isInitialized) return
        recordingShown = recording
        if (!recording) unlockRecording()
        layoutHolder.statusGroup.visibility = if (recording) View.VISIBLE else View.INVISIBLE
        applyModeButtonState()
    }


    /* Shows or hides the transcribing busy state: spinner in the slot, countdown text view relabelled "Transcribing…" */
    private fun showBusyState(busy: Boolean) {
        if (!::layoutHolder.isInitialized) return
        transcribing = busy
        if (busy) {
            // reuse the countdown text view
            layoutHolder.statusText.setText(R.string.input_view_transcribing)
            layoutHolder.statusGroup.visibility = View.VISIBLE
        } else {
            layoutHolder.statusGroup.visibility = View.INVISIBLE
            layoutHolder.statusText.text = ""
        }
        applyRecordButtonState()
        applyModeButtonState()
    }


    /* Locks the writing-mode buttons during a dictation (recording, recognition, rewriting): a mode chosen
       halfway would not apply to it, and they show greyed out. Otherwise every mode can be tapped */
    private fun applyModeButtonState() {
        if (!::layoutHolder.isInitialized) return
        val enabled: Boolean = !recordingShown && !transcribing
        listOf(layoutHolder.modeButtonVerbatim, layoutHolder.modeButtonClean, layoutHolder.modeButtonCalm, layoutHolder.modeButtonEmoji)
            .forEach { it.isEnabled = enabled }
    }


    /* Relabels the busy state for the writing step that follows the transcription */
    private fun showRewritingState() {
        if (!::layoutHolder.isInitialized) return
        layoutHolder.statusText.setText(R.string.input_view_rewriting)
    }


    /* Briefly shows a centered hint in the status band, then auto-hides it: "nothing recognized" by default,
       or why a writing mode fell back to the word-for-word text */
    private fun showNoSpeechFeedback(text: String = getString(R.string.input_view_no_speech), millis: Long = NO_SPEECH_FEEDBACK_MILLIS) {
        if (!::layoutHolder.isInitialized) return
        noSpeechJob?.cancel()
        layoutHolder.noSpeechText.text = text
        layoutHolder.noSpeechText.visibility = View.VISIBLE
        noSpeechJob = serviceScope.launch {
            delay(millis)
            layoutHolder.noSpeechText.visibility = View.GONE
            noSpeechJob = null
        }
    }


    /* Hides the "nothing recognized" hint and cancels its pending auto-hide */
    private fun hideNoSpeechFeedback() {
        noSpeechJob?.cancel()
        noSpeechJob = null
        if (::layoutHolder.isInitialized) layoutHolder.noSpeechText.visibility = View.GONE
    }


    /* Shows the punctuation popup above the space key (space held down) */
    private fun showPunctuationRow() {
        if (!::layoutHolder.isInitialized) return
        layoutHolder.punctuationRow.visibility = View.VISIBLE
    }


    /* Hides the punctuation popup (space released or input view left) */
    private fun hidePunctuationRow() {
        selectPunctuationKey(null)
        if (::layoutHolder.isInitialized) layoutHolder.punctuationRow.visibility = View.GONE
    }


    /* Finds the punctuation key under the finger. The touch arrives on the space key, a sibling of the row, so
       the point converts through their shared parent into the row's coordinates. The band reaches down to the
       space key's top edge and the nearest key wins, so neither the gap below nor the margins are dead zones. */
    private fun punctuationKeyAt(spaceBarButton: View, event: MotionEvent): TextView? {
        val row: LinearLayout = layoutHolder.punctuationRow
        if (row.visibility != View.VISIBLE) return null
        val x: Float = event.x + spaceBarButton.left - row.left
        val y: Float = event.y + spaceBarButton.top - row.top
        if (x < 0f || x > row.width) return null
        if (y < 0f || y > spaceBarButton.top - row.top) return null
        return punctuationKeys.minByOrNull { key -> abs(x - (key.left + key.right) / 2f) }
    }


    /* Marks one punctuation key as the selection and clears the previous one, so only ever one is highlighted.
       The keys are not clickable, so their pressed state is driven by hand, as the record button drives its own. */
    private fun selectPunctuationKey(key: TextView?) {
        if (key === selectedPunctuationKey) return
        selectedPunctuationKey?.isPressed = false
        key?.isPressed = true
        selectedPunctuationKey = key
    }


    /* Commits the selected key's character, swallowing one space before the cursor and leaving one after
       it, so "hello " becomes "hello. " — the trailing-space convention commitTranscript follows. The
       character comes from the key itself, so popup and field can never disagree. No selection, no commit. */
    private fun commitPunctuation(key: TextView?) {
        if (key == null) return
        clearUndo()
        val inputConnection = currentInputConnection ?: return
        // a password field is never read and gets the bare character, without the space that follows elsewhere
        if (isSensitiveField()) {
            inputConnection.commitText(key.text, 1)
            return
        }
        // one plain space only: a newline, any other whitespace, or an empty field is left alone
        val before: CharSequence? = inputConnection.getTextBeforeCursor(1, 0)
        val swallowSpace: Boolean = before?.length == 1 && before[0] == ' '
        // the delete and the insert are one edit, so the editor never sees the text without its space
        inputConnection.beginBatchEdit()
        if (swallowSpace) inputConnection.deleteSurroundingText(1, 0)
        inputConnection.commitText("${key.text} ", 1)
        inputConnection.endBatchEdit()
    }


    /* Walks the insertion point along a horizontal drag on the panel background, one character per
       CURSOR_SWIPE_STEP_DP — a space-bar slide. It commits once the travel clears the slop running more
       sideways than vertically, then steps from an anchor that advances rather than snapping to the finger. */
    private fun stepCursorOnSwipe(event: MotionEvent) {
        // follow the pointer by id, not by index: indices shift as fingers come and go, so reading index 0
        // would hand the drag to a second finger the moment the first one lifts
        val pointer: Int = event.findPointerIndex(cursorSwipePointerId)
        if (pointer < 0) return
        val travel: Float = event.getX(pointer) - cursorSwipeAnchorX
        // the vertical test only runs until the gesture commits, so an arcing slide does not stall
        if (!cursorSwipeActive) {
            if (abs(travel) < touchSlop || abs(travel) <= abs(event.getY(pointer) - cursorSwipeStartY)) return
            cursorSwipeActive = true
        }
        val stepPixels: Float = cursorSwipeStepPixels
        // a fast slide can cross several steps between two move events — send one arrow per step so the
        // cursor keeps up with the finger instead of falling behind it
        val steps: Int = (travel / stepPixels).toInt()
        if (steps == 0) return
        clearUndo()
        val keyCode: Int = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(abs(steps)) { sendDownUpKeyEvents(keyCode) }
        cursorSwipeAnchorX += steps * stepPixels
    }


    /* Breaks the line on a double tap of the panel background, but only in a field that takes multi-line
       text. A single-line field is left alone rather than given its editor action: one gesture may not both
       type and send, or a mistap posts a half-dictated message with no way back. */
    private fun insertLineBreak() {
        val inputType: Int = currentInputEditorInfo?.inputType ?: return
        if ((inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return
        if ((inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0) return
        // committed as text, not as a KEYCODE_ENTER event: a multi-line field can still carry a send action,
        // and the key event would fire that action instead of breaking the line
        clearUndo()
        currentInputConnection?.commitText("\n", 1)
    }


    /* Drops the cursor-swipe state, so the next touch down starts from a clean anchor */
    private fun resetCursorSwipe() {
        cursorSwipePointerId = MotionEvent.INVALID_POINTER_ID
        cursorSwipeActive = false
    }


    /* Reflects the language mode on the panel: hides the selector in auto mode, otherwise labels the two
       favourite-language buttons and keeps the active choice checked across IME show/hide */
    private fun configureLanguageSwitcher() {
        if (!::layoutHolder.isInitialized) return
        // auto-detect mode: no per-utterance choice — hide the selector; transcribe resolves to auto.
        // Parakeet always detects the language itself: no selector either
        if (PreferencesHelper.loadAutoDetectLanguage() || modelEngine == SpeechEngine.PARAKEET) {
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


    /* Reflects the RECORD_AUDIO permission state on the panel: permission-denied banner when not granted, cleared when granted */
    private fun refreshPermissionState() {
        if (!::layoutHolder.isInitialized) return
        if (hasRecordAudioPermission()) {
            // permission owns the banner; clear it here, then refreshModelState re-shows it if the model is unusable
            layoutHolder.modelWarningView.visibility = View.GONE
        } else {
            layoutHolder.modelWarningText.setText(R.string.input_view_permission_denied)
            setBannerClick { launchPermissionActivity() }
            layoutHolder.modelWarningView.visibility = View.VISIBLE
        }
        applyRecordButtonState()
    }


    /* Reflects the stored model's validity on the panel while the mic permission is held: warns when the shared
       ModelHelper check reports the model unusable, clears the warning when it is valid */
    private fun refreshModelState() {
        if (!::layoutHolder.isInitialized) return
        // permission has priority and owns the banner; only check the model once the mic permission is granted
        if (!hasRecordAudioPermission()) return
        serviceScope.launch {
            val state: ModelHelper.ModelState = withContext(Dispatchers.IO) { ModelHelper.checkModel(this@VoiceInputService) }
            val engine: SpeechEngine? = withContext(Dispatchers.IO) { ModelHelper.readEngine(this@VoiceInputService) }
            if (engine != modelEngine) {
                modelEngine = engine
                configureLanguageSwitcher()
            }
            // a permission revoke during the off-main check hands the banner back to permission handling
            if (!hasRecordAudioPermission()) return@launch
            modelUsable = state == ModelHelper.ModelState.VALID
            if (modelUsable) {
                layoutHolder.modelWarningView.visibility = View.GONE
            } else {
                showModelWarning()
            }
            applyRecordButtonState()
        }
    }


    /* Enables the mic only when recording is actually possible: permission granted, a usable model, and not mid-transcription */
    private fun applyRecordButtonState() {
        if (!::layoutHolder.isInitialized) return
        layoutHolder.recordButton.isEnabled = hasRecordAudioPermission() && modelUsable && !transcribing
    }


    /* Shows the invalid-model warning banner on the panel (tap opens settings) */
    private fun showModelWarning() {
        if (!::layoutHolder.isInitialized) return
        layoutHolder.modelWarningText.setText(R.string.input_view_model_warning)
        setBannerClick { openSettings() }
        layoutHolder.modelWarningView.visibility = View.VISIBLE
    }


    /* Sets the warning banner's tap action on the full-width banner container */
    private fun setBannerClick(action: () -> Unit) {
        layoutHolder.modelWarningView.setOnClickListener { action() }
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
