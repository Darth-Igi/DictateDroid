/*
 * WhisperBridge.kt
 * Implements the WhisperBridge object
 * A WhisperBridge provides serialized access to the native whisper.cpp transcription engine
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.darthigi.dictatedroid.helpers.ModelHelper
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper


/*
 * WhisperBridge object
 */
object WhisperBridge {

    /* Define log tag */
    private val TAG: String = WhisperBridge::class.java.simpleName


    /* All native access runs here — whisper contexts are not thread-safe, one task at a time serializes them */
    private val whisperDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)


    /* Pointer to the native whisper context — 0 while no model is loaded; only touched on whisperDispatcher */
    private var contextPtr: Long = 0L


    /* The stored model URI the resident context was loaded from — decides reuse vs. reload; only touched on whisperDispatcher */
    private var loadedModelUri: String? = null


    /* Engine-lifetime scope for teardown that must outlive a single service (a service's serviceScope is cancelled in onDestroy) */
    private val engineScope: CoroutineScope = CoroutineScope(SupervisorJob() + whisperDispatcher)


    init {
        System.loadLibrary("whisper_jni")
    }


    /* Ensures a native context for the stored model: reuses the resident one, reloads when the picked model changed, loads lazily on first use */
    suspend fun ensureModelLoaded(context: Context): Boolean = withContext(whisperDispatcher) {
        val storedUri: String = PreferencesHelper.loadModelUri()
        if (storedUri.isEmpty()) {
            // no model selected — drop any resident context and report failure
            releaseContext()
            return@withContext false
        }
        if (contextPtr != 0L && storedUri == loadedModelUri) {
            // the same model is still resident — reuse it and skip the (seconds-long) load
            Log.i(TAG, "Reusing the loaded model.")
            return@withContext true
        }
        // no context yet, or the picked model changed — drop the old one and load fresh
        releaseContext()
        val startTime: Long = SystemClock.elapsedRealtime()
        val fileDescriptor: ParcelFileDescriptor? = ModelHelper.openModelFileDescriptor(context)
        if (fileDescriptor == null) {
            Log.e(TAG, "Unable to load the model: the stored model file cannot be opened.")
            return@withContext false
        }
        // the native side reads the model straight from the file descriptor (loader
        // callbacks) — a path-based load via /proc/self/fd/<fd> is denied by the FUSE
        // layer on current Android; detachFd hands ownership to native, which closes it
        contextPtr = nativeInit(fileDescriptor.detachFd())
        if (contextPtr != 0L) {
            loadedModelUri = storedUri
            Log.i(TAG, "Model loaded in ${SystemClock.elapsedRealtime() - startTime} ms.")
            true
        } else {
            Log.e(TAG, "Unable to load the model: not a usable ggml model file.")
            false
        }
    }


    /* Transcribes the given 16 kHz mono samples — language is an ISO 639-1 code, null or "auto" enables auto-detection */
    suspend fun transcribe(samples: FloatArray, language: String?): String? = withContext(whisperDispatcher) {
        if (contextPtr == 0L) {
            Log.e(TAG, "Unable to transcribe: no model loaded.")
            return@withContext null
        }
        val startTime: Long = SystemClock.elapsedRealtime()
        val transcriptBytes: ByteArray? = nativeTranscribe(contextPtr, samples, if (language == "auto") null else language)
        if (transcriptBytes == null) {
            Log.e(TAG, "Transcription failed.")
            return@withContext null
        }
        Log.i(TAG, "Transcribed ${samples.size} samples in ${SystemClock.elapsedRealtime() - startTime} ms.")
        // whisper prefixes segments with a space (tokenizer artifact); it also wraps non-speech (silence,
        // music, applause, …) in square brackets — "[BLANK_AUDIO]", "[Musik]", "[Applaus]" — in whatever
        // language it detected. Strip every "[...]" annotation, collapse the whitespace it leaves behind
        // (runs left mid-sentence and segment newlines) to single spaces, then trim; a pure-annotation clip becomes ""
        String(transcriptBytes, Charsets.UTF_8)
            .replace(Regex("\\[[^\\]]*\\]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }


    /* Releases the native whisper context (suspend — resumes on whisperDispatcher) */
    suspend fun release() = withContext(whisperDispatcher) {
        if (contextPtr != 0L) {
            releaseContext()
            Log.i(TAG, "Model released.")
        }
    }


    /* Releases the native context from a service's onDestroy — queued on whisperDispatcher after any in-flight work, so it never frees a context mid-transcription */
    fun releaseAsync() {
        engineScope.launch { release() }
    }


    /* Frees the native context and forgets the loaded model — only call while on whisperDispatcher */
    private fun releaseContext() {
        if (contextPtr != 0L) {
            nativeRelease(contextPtr)
            contextPtr = 0L
            loadedModelUri = null
        }
    }


    /* Native functions implemented in whisper_jni.cpp */
    private external fun nativeInit(fd: Int): Long
    private external fun nativeTranscribe(contextPtr: Long, samples: FloatArray, language: String?): ByteArray?
    private external fun nativeRelease(contextPtr: Long)

}
