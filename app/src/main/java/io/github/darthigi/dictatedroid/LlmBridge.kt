/*
 * LlmBridge.kt
 * Implements the LlmBridge object
 * LlmBridge runs the writing modes on the local language model: load on demand, release after use
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

package io.github.darthigi.dictatedroid

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import io.github.darthigi.dictatedroid.helpers.CrashLogHelper
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper
import io.github.darthigi.dictatedroid.llm.LlmNative
import io.github.darthigi.dictatedroid.llm.LlmStats
import io.github.darthigi.dictatedroid.text.ModelMemory
import io.github.darthigi.dictatedroid.text.Rewrite
import io.github.darthigi.dictatedroid.text.RewriteRequest
import io.github.darthigi.dictatedroid.text.WritingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext


/*
 * LlmBridge object
 */
object LlmBridge {

    /* Why a rewrite did not produce the model's text — the verbatim text is used instead */
    enum class Failure {
        UNSUPPORTED_CPU,     // the phone's processor lacks the instructions the library is built for
        NO_MODEL,            // no model file selected
        MODEL_UNREADABLE,    // the file is gone or not a GGUF model
        NOT_ENOUGH_MEMORY,   // the model would not fit into the free memory
        LOAD_FAILED,         // llama.cpp rejected the file
        GENERATION_FAILED,   // generation failed, was cancelled, timed out, or the text was too long
        NOT_AN_EDIT          // the model answered or refused instead of editing (RewriteGuard)
    }

    /* The outcome of a rewrite: text is always safe to insert (the model's edit, or the fallback) */
    data class Outcome(val text: String, val failure: Failure?, val stats: LlmStats?, val loadMillis: Long, val diagnostics: Diagnostics? = null)

    /* What the device looked like when the model was (to be) loaded — shown in the trial run, so a failure can be understood from afar */
    data class Diagnostics(val modelBytes: Long, val totalBytes: Long, val availableBytes: Long, val lowMemory: Boolean, val cores: Int, val threads: Int)

    private val TAG: String = LlmBridge::class.java.simpleName

    /* GGUF files start with the ASCII bytes "GGUF" */
    private val GGUF_MAGIC: ByteArray = byteArrayOf(0x47, 0x47, 0x55, 0x46)

    /* Tokens the model may look at: instruction (about 500) + a 30-second dictation + the answer */
    private const val CONTEXT_TOKENS: Int = 2048
    private const val TEMPERATURE: Float = 0.2f
    private const val GENERATION_TIMEOUT_MILLIS: Long = 90_000L

    /* How long an unused model stays in memory before it is released */
    private const val IDLE_RELEASE_MILLIS: Long = 60_000L

    /* All native access runs here, one task at a time */
    private val llmDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val engineScope: CoroutineScope = CoroutineScope(SupervisorJob() + llmDispatcher)

    /* Only touched on llmDispatcher */
    private var handle: Long = 0L
    private var loadedModelUri: String? = null
    private var idleReleaseJob: Job? = null
    private var lastDiagnostics: Diagnostics? = null


    /* Rewrites a transcript in the given mode. Never throws and never loses the dictation: on any
       failure the outcome carries the fallback text and the reason. */
    suspend fun rewrite(context: Context, mode: WritingMode, transcript: String, fallback: String, swissSpelling: Boolean): Outcome {
        val request: RewriteRequest = Rewrite.request(mode, transcript, swissSpelling = swissSpelling)
            ?: return Outcome(fallback, null, null, 0L)
        return try {
            withContext(llmDispatcher) { rewriteOnDispatcher(context.applicationContext, request, transcript, fallback, swissSpelling) }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            CrashLogHelper.record("Writing mode failed, used the verbatim text", exception)
            Outcome(fallback, Failure.GENERATION_FAILED, null, 0L)
        }
    }


    private suspend fun rewriteOnDispatcher(context: Context, request: RewriteRequest, transcript: String, fallback: String, swissSpelling: Boolean): Outcome {
        idleReleaseJob?.cancel()
        val loadStart: Long = SystemClock.elapsedRealtime()
        val failure: Failure? = ensureModelLoaded(context)
        val loadMillis: Long = SystemClock.elapsedRealtime() - loadStart
        if (failure != null) return Outcome(fallback, failure, null, loadMillis, lastDiagnostics)

        // an answer is about as long as the dictation; leave room for a longer rewording, never the whole context
        val maxTokens: Int = (transcript.length / 2 + 120).coerceIn(160, 700)
        val activeHandle: Long = handle
        // stop the native loop when the caller goes away (field left, keyboard closed) or after the timeout
        val canceller = coroutineContext.job.invokeOnCompletion { cause -> if (cause != null) LlmNative.cancel(activeHandle) }
        val watchdog: Job = engineScope.launch(Dispatchers.Default) {
            delay(GENERATION_TIMEOUT_MILLIS)
            LlmNative.cancel(activeHandle)
        }
        val answer: String? = try {
            LlmNative.generate(activeHandle, request.system, request.user, maxTokens, TEMPERATURE)
        } finally {
            watchdog.cancel()
            canceller.dispose()
        }
        val stats: LlmStats = LlmNative.stats(activeHandle)
        scheduleIdleRelease()
        Log.i(TAG, "Generated ${stats.generatedTokens} tokens in ${stats.generationMillis} ms (prompt ${stats.promptTokens} tokens, ${stats.promptMillis} ms).")
        if (answer == null) return Outcome(fallback, Failure.GENERATION_FAILED, stats, loadMillis, lastDiagnostics)

        val result = Rewrite.result(withoutThinking(answer), transcript, fallback, swissSpelling)
        return Outcome(result.text, if (result.problem != null) Failure.NOT_AN_EDIT else null, stats, loadMillis, lastDiagnostics)
    }


    /* Loads the selected model unless it is already resident; returns why it could not */
    private suspend fun ensureModelLoaded(context: Context): Failure? {
        if (!LlmNative.ensureLibrary()) return Failure.UNSUPPORTED_CPU
        val storedUri: String = PreferencesHelper.loadLlmModelUri()
        if (storedUri.isEmpty()) {
            releaseHandle()
            return Failure.NO_MODEL
        }
        if (handle != 0L && storedUri == loadedModelUri) return null
        releaseHandle()
        lastDiagnostics = null

        val uri: Uri = Uri.parse(storedUri)
        val modelBytes: Long = modelSize(context, uri) ?: return Failure.MODEL_UNREADABLE
        if (!isGguf(context, uri)) return Failure.MODEL_UNREADABLE
        val threads: Int = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 4)
        var memory: ActivityManager.MemoryInfo = memoryInfo(context)
        if (memory.lowMemory) {
            // the speech model is idle while a writing mode runs — give its memory back and look again
            WhisperBridge.release()
            memory = memoryInfo(context)
        }
        lastDiagnostics = Diagnostics(modelBytes, memory.totalMem, memory.availMem, memory.lowMemory, Runtime.getRuntime().availableProcessors(), threads)
        // judged by the size of the device, not by the momentary "available" figure — see ModelMemory
        if (!ModelMemory.canLoad(modelBytes, memory.totalMem, memory.lowMemory)) return Failure.NOT_ENOUGH_MEMORY
        val fileDescriptor: ParcelFileDescriptor = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (exception: Exception) {
            null
        } ?: return Failure.MODEL_UNREADABLE

        // native takes ownership of the descriptor and closes it
        handle = LlmNative.load(fileDescriptor.detachFd(), CONTEXT_TOKENS, threads)
        if (handle == 0L) return Failure.LOAD_FAILED
        loadedModelUri = storedUri
        return null
    }


    /* True when the file starts with the GGUF magic — blocking I/O */
    fun isGguf(context: Context, uri: Uri): Boolean {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(4)
                var offset = 0
                while (offset < header.size) {
                    val count: Int = stream.read(header, offset, header.size - offset)
                    if (count < 0) break
                    offset += count
                }
                offset == header.size && header.contentEquals(GGUF_MAGIC)
            } ?: false
        } catch (exception: Exception) {
            false
        }
    }


    /* Size of the model file in bytes, or null when it cannot be opened — blocking I/O */
    fun modelSize(context: Context, uri: Uri): Long? {
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor -> descriptor.statSize.takeIf { it > 0 } }
        } catch (exception: Exception) {
            null
        }
    }


    /* The device's total memory in bytes, as Android reports it */
    fun totalMemory(context: Context): Long = memoryInfo(context).totalMem


    private fun memoryInfo(context: Context): ActivityManager.MemoryInfo {
        val info = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return info
    }


    /* Some models put their reasoning in front of the answer; only the answer is text */
    private fun withoutThinking(answer: String): String {
        val end: Int = answer.indexOf("</think>")
        return if (end >= 0) answer.substring(end + "</think>".length).trim() else answer
    }


    private fun scheduleIdleRelease() {
        idleReleaseJob?.cancel()
        idleReleaseJob = engineScope.launch {
            delay(IDLE_RELEASE_MILLIS)
            releaseHandle()
            Log.i(TAG, "Language model released after idling.")
        }
    }


    /* Releases the model now — when memory runs low or the keyboard goes away. Waits for a running generation. */
    fun releaseAsync() {
        engineScope.launch {
            idleReleaseJob?.cancel()
            releaseHandle()
        }
    }


    /* Frees the native model — only call while on llmDispatcher */
    private fun releaseHandle() {
        if (handle != 0L) {
            LlmNative.release(handle)
            handle = 0L
            loadedModelUri = null
        }
    }

}
