/*
 * RecorderHelper.kt
 * Implements the RecorderHelper object
 * A RecorderHelper captures push-to-talk microphone audio as 16 kHz mono float samples for transcription
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid.helpers

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch


/*
 * RecorderHelper object
 */
object RecorderHelper {

    /* Define log tag */
    private val TAG: String = RecorderHelper::class.java.simpleName


    /* Capture format — whisper.cpp expects 16 kHz mono; PCM 16-bit is captured and converted to float on stop */
    private const val SAMPLE_RATE: Int = 16_000
    private const val CHANNEL_CONFIG: Int = AudioFormat.CHANNEL_IN_MONO
    private const val AUDIO_FORMAT: Int = AudioFormat.ENCODING_PCM_16BIT

    /* PCM 16-bit peak — normalizes captured shorts into whisper's expected [-1, 1] float range */
    private const val PCM_16_BIT_PEAK: Float = 32768.0f


    /* The blocking AudioRecord.read loop runs here, never on the main thread */
    private val recorderScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)


    /* Recorded PCM chunks, filled by the read loop and drained on stop; reset at the start of each recording */
    private var recordedChunks: MutableList<ShortArray> = mutableListOf()

    /* The running read loop; joined on stop */
    private var recordingJob: Job? = null

    /* Written by the main thread (start/stop/cancel) and read by the read loop — @Volatile publishes the stop signal */
    @Volatile private var recording: Boolean = false


    /* Whether a recording is currently in progress */
    val isRecording: Boolean get() = recording


    /* Starts capturing microphone audio — returns false if the recorder cannot be initialized */
    // callers must already hold RECORD_AUDIO (the mic button is gated on it); the recorder never requests the permission
    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (recording) return true
        val minBufferSize: Int = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
        if (minBufferSize <= 0) {
            Log.e(TAG, "Unable to start recording: invalid minimum buffer size ($minBufferSize).")
            return false
        }
        // VOICE_RECOGNITION keeps the platform's call-tuned processing (AGC, noise suppression) off the signal — better for ASR
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
            minBufferSize * 2 // headroom against buffer overrun
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "Unable to start recording: AudioRecord failed to initialize.")
            record.release()
            return false
        }
        recordedChunks = mutableListOf()
        recording = true
        record.startRecording()
        // read on the IO dispatcher; the loop owns the recorder and releases it when it exits (stop, cancel, or error)
        recordingJob = recorderScope.launch { readLoop(record, minBufferSize / 2) }
        return true
    }


    /* Reads PCM 16-bit samples into memory until recording stops, then releases the recorder */
    private fun readLoop(record: AudioRecord, chunkSize: Int) {
        val startTime: Long = SystemClock.elapsedRealtime()
        val buffer = ShortArray(chunkSize)
        try {
            while (recording) {
                val count: Int = record.read(buffer, 0, buffer.size)
                if (count > 0) {
                    recordedChunks.add(buffer.copyOf(count))
                } else if (count < 0) {
                    Log.e(TAG, "AudioRecord read error ($count) — stopping.")
                    recording = false
                }
            }
        } finally {
            record.stop()
            record.release()
            Log.v(TAG, "Recorder released after ${SystemClock.elapsedRealtime() - startTime} ms of capture.")
        }
    }


    /* Stops recording and returns the captured audio as 16 kHz mono float samples */
    suspend fun stop(): FloatArray {
        recording = false
        recordingJob?.join()
        recordingJob = null
        val samples: FloatArray = drainToFloatArray()
        Log.i(TAG, "Captured ${samples.size} samples.")
        return samples
    }


    /* Abandons an in-progress recording without returning samples (e.g. the input view is leaving) */
    fun cancel() {
        recording = false
        recordingJob = null
        // the read loop exits on the next iteration and releases the recorder; the chunks are reset by the next start
    }


    /* Concatenates the recorded PCM chunks into a single normalized float array — called after the read loop has stopped */
    private fun drainToFloatArray(): FloatArray {
        val total: Int = recordedChunks.sumOf { it.size }
        val samples = FloatArray(total)
        var index = 0
        for (chunk in recordedChunks) {
            for (sample in chunk) {
                samples[index++] = sample / PCM_16_BIT_PEAK
            }
        }
        recordedChunks = mutableListOf()
        return samples
    }

}
