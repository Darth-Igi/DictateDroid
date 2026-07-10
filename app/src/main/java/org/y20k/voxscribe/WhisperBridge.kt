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


package org.y20k.voxscribe

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.y20k.voxscribe.helpers.ModelHelper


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


    init {
        System.loadLibrary("whisper_jni")
    }


    /* Loads the stored model file into a native whisper context — replaces a previously loaded model */
    suspend fun loadModel(context: Context): Boolean = withContext(whisperDispatcher) {
        // always release and load fresh — the model lifecycle (lazy load, reuse, reload on change) arrives in P6.5
        if (contextPtr != 0L) {
            nativeRelease(contextPtr)
            contextPtr = 0L
        }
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
        // whisper prefixes segments with a space (tokenizer artifact) — trim the edges
        String(transcriptBytes, Charsets.UTF_8).trim()
    }


    /* Releases the native whisper context */
    suspend fun release() = withContext(whisperDispatcher) {
        if (contextPtr != 0L) {
            nativeRelease(contextPtr)
            contextPtr = 0L
            Log.i(TAG, "Model released.")
        }
    }


    /* Native functions implemented in whisper_jni.cpp */
    private external fun nativeInit(fd: Int): Long
    private external fun nativeTranscribe(contextPtr: Long, samples: FloatArray, language: String?): ByteArray?
    private external fun nativeRelease(contextPtr: Long)

}
