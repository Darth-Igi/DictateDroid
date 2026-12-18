/*
 * ModelHelper.kt
 * Implements the ModelHelper object
 * A ModelHelper is the single source of truth for whether the selected model file is usable
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid.helpers

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import io.github.darthigi.dictatedroid.Keys
import io.github.darthigi.dictatedroid.text.SpeechEngine
import io.github.darthigi.dictatedroid.text.SpeechModelType


/*
 * ModelHelper object
 */
object ModelHelper {

    /* Define log tag */
    private val TAG: String = ModelHelper::class.java.simpleName


    /* Possible states of the selected model file — the single source of truth for settings (P3.3) and the input view (P7.2) */
    enum class ModelState {
        VALID,          // URI stored, readable, and starts with the ggml magic number
        NOT_SELECTED,   // no model URI stored yet
        UNREADABLE,     // URI stored but cannot be opened (moved, deleted, grant revoked)
        INVALID_FORMAT  // readable but not a ggml model (magic mismatch)
    }


    /* Checks the currently stored model file — performs blocking I/O on the ContentResolver, so call off the main thread */
    fun checkModel(context: Context): ModelState {
        val uriString: String = PreferencesHelper.loadModelUri()
        val state: ModelState = if (uriString.isEmpty()) {
            ModelState.NOT_SELECTED
        } else {
            readModelState(context, Uri.parse(uriString))
        }
        Log.v(TAG, "Model validity check result: $state")
        return state
    }


    /* Checks a specific model file URI (e.g. one just picked, before it is stored) — blocking I/O, so call off the main thread */
    fun checkModel(context: Context, uri: Uri): ModelState {
        val state: ModelState = readModelState(context, uri)
        Log.v(TAG, "Model validity check result for picked URI: $state")
        return state
    }


    /* Opens a fresh read-only file descriptor for the stored model file — blocking I/O, so call off the main thread */
    fun openModelFileDescriptor(context: Context): ParcelFileDescriptor? {
        val uriString: String = PreferencesHelper.loadModelUri()
        if (uriString.isEmpty()) {
            Log.w(TAG, "Unable to open the model file: no model selected.")
            return null
        }
        return try {
            context.contentResolver.openFileDescriptor(Uri.parse(uriString), "r")
        } catch (exception: Exception) {
            // moved/deleted file (FileNotFoundException), revoked grant (SecurityException), or other I/O error
            Log.w(TAG, "Unable to open the model file. ${exception.localizedMessage}")
            null
        }
    }


    /* Which engine the stored model file is for (by its header) — null when it is neither or cannot be read; blocking I/O */
    fun readEngine(context: Context): SpeechEngine? {
        val uriString: String = PreferencesHelper.loadModelUri()
        if (uriString.isEmpty()) return null
        return try {
            context.contentResolver.openInputStream(Uri.parse(uriString))?.use { stream ->
                SpeechModelType.detect(readFully(stream, SpeechModelType.HEADER_BYTES))
            }
        } catch (exception: Exception) {
            Log.w(TAG, "Unable to read the model header. ${exception.localizedMessage}")
            null
        }
    }


    /* Reads up to count bytes — fewer only at the end of the stream */
    private fun readFully(stream: java.io.InputStream, count: Int): ByteArray {
        val bytes = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read: Int = stream.read(bytes, offset, count - offset)
            if (read < 0) break
            offset += read
        }
        return if (offset == count) bytes else bytes.copyOf(offset)
    }


    /* Opens the model file and inspects its header for the ggml magic number */
    private fun readModelState(context: Context, uri: Uri): ModelState {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(4)
                var offset = 0
                while (offset < header.size) {
                    val count: Int = stream.read(header, offset, header.size - offset)
                    if (count < 0) break
                    offset += count
                }
                if (offset == header.size && littleEndianInt(header) == Keys.GGML_MODEL_MAGIC) {
                    ModelState.VALID
                } else {
                    ModelState.INVALID_FORMAT
                }
            } ?: ModelState.UNREADABLE
        } catch (exception: Exception) {
            // moved/deleted file (FileNotFoundException), revoked grant (SecurityException), or other I/O error
            ModelState.UNREADABLE
        }
    }


    /* Reads the first four bytes as a little-endian 32-bit int — matches how whisper.cpp's loader reads GGML_FILE_MAGIC */
    private fun littleEndianInt(bytes: ByteArray): Int {
        return (bytes[0].toInt() and 0xFF) or
            ((bytes[1].toInt() and 0xFF) shl 8) or
            ((bytes[2].toInt() and 0xFF) shl 16) or
            ((bytes[3].toInt() and 0xFF) shl 24)
    }

}
