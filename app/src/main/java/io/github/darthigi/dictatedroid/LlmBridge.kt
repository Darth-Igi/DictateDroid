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
import java.io.File
import io.github.darthigi.dictatedroid.helpers.CrashLogHelper
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper
import io.github.darthigi.dictatedroid.llm.LlmNative
import io.github.darthigi.dictatedroid.llm.LlmStats
import io.github.darthigi.dictatedroid.text.CoreSelection
import io.github.darthigi.dictatedroid.text.GgufHeader
import io.github.darthigi.dictatedroid.text.InstructionCache
import io.github.darthigi.dictatedroid.text.ModelFileCheck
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
    data class Outcome(val text: String, val failure: Failure?, val stats: LlmStats?, val loadMillis: Long, val diagnostics: Diagnostics? = null, val waitMillis: Long = 0L)

    /* What the device looked like when the model was (to be) loaded — shown in the trial run, so a failure can be understood from afar */
    data class Diagnostics(val modelBytes: Long, val totalBytes: Long, val availableBytes: Long, val lowMemory: Boolean, val cores: Int, val threads: Int)

    /* How the model computes: number of threads, whether the worker threads are kept between tokens, and the
       cores they are bound to (empty: wherever the system puts them) */
    data class Tuning(val threads: Int, val pooled: Boolean, val cores: List<Int>)

    private val TAG: String = LlmBridge::class.java.simpleName

    /* GGUF files start with the ASCII bytes "GGUF" */

    /* Tokens the model may look at: instruction (about 500) + a dictation of up to 2 minutes (about 450, measured
       with Gemma 3 4B: 945 tokens of request, 458 of answer for 324 spoken words) + the answer */
    private const val CONTEXT_TOKENS: Int = 2048
    private const val TEMPERATURE: Float = 0.2f
    /* A 2-minute dictation takes about a minute on a phone writing 8 tokens a second */
    private const val GENERATION_TIMEOUT_MILLIS: Long = 150_000L

    /* Below the app's cache directory: the read instructions of the writing modes, see InstructionCache */
    private const val INSTRUCTION_DIRECTORY: String = "llm-instructions"

    /* How long an unused model stays in memory before it is released */
    private const val IDLE_RELEASE_MILLIS: Long = 60_000L
    /* The time in effect; only the device test shortens it */
    @Volatile internal var idleReleaseMillis: Long = IDLE_RELEASE_MILLIS

    /* All native access runs here, one task at a time */
    private val llmDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val engineScope: CoroutineScope = CoroutineScope(SupervisorJob() + llmDispatcher)

    /* Only touched on llmDispatcher */
    private var handle: Long = 0L
    private var loadedModelUri: String? = null
    private var idleReleaseJob: Job? = null
    /* The dictation that needs the model kept, from the start of its recording until its text is inserted; null
       when there is none. Speaking for longer than the idle time must not release the model prepared for it. */
    private var heldFor: Any? = null
    private var lastDiagnostics: Diagnostics? = null
    private var appliedTuning: Tuning? = null
    /* The instruction (system text) the model's context holds right now; null when empty or unknown. Another
       instruction is taken from its file instead of being read — also when switching writing modes. */
    private var contextInstruction: String? = null
    /* true when the context took its instruction from a file for the coming request (also through the read-ahead) */
    private var restoredSinceLoad: Boolean = false

    /* Where the instruction of the last request came from — for the trial run and the last dictations */
    enum class InstructionSource { READ, RESUMED, FILE }
    @Volatile var lastInstructionSource: InstructionSource = InstructionSource.READ
        private set


    /* Rewrites a transcript in the given mode. Never throws and never loses the dictation: on any
       failure the outcome carries the fallback text and the reason. */
    suspend fun rewrite(context: Context, mode: WritingMode, transcript: String, fallback: String, swissSpelling: Boolean, tuning: Tuning = defaultTuning(), protectedTerms: List<String> = emptyList()): Outcome {
        val request: RewriteRequest = Rewrite.request(mode, transcript, protectedTerms = protectedTerms, swissSpelling = swissSpelling)
            ?: return Outcome(fallback, null, null, 0L)
        val called: Long = SystemClock.elapsedRealtime()
        return try {
            withContext(llmDispatcher) {
                // the time spent waiting for a read-ahead still running
                val waitMillis: Long = SystemClock.elapsedRealtime() - called
                rewriteOnDispatcher(context.applicationContext, request, transcript, fallback, swissSpelling, tuning).copy(waitMillis = waitMillis)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            CrashLogHelper.record("Writing mode failed, used the verbatim text", exception)
            Outcome(fallback, Failure.GENERATION_FAILED, null, 0L)
        }
    }


    /* Gets a writing mode ready while the user is still speaking: loads the model and lets it read the
       instruction of the mode, so the dictation that follows only has to be read itself. Never throws; when it
       cannot prepare (no model, too little memory), the rewrite that follows reports why. */
    suspend fun prepare(context: Context, mode: WritingMode, swissSpelling: Boolean, protectedTerms: List<String> = emptyList()) {
        // the request of an empty dictation: instruction and frame are those of the real one
        val request: RewriteRequest = Rewrite.request(mode, "", protectedTerms = protectedTerms, swissSpelling = swissSpelling) ?: return
        try {
            withContext(llmDispatcher) {
                idleReleaseJob?.cancel()
                if (ensureModelLoaded(context.applicationContext) == null) {
                    applyTuning(defaultTuning())
                    val activeHandle: Long = handle
                    val canceller = coroutineContext.job.invokeOnCompletion { cause -> if (cause != null) LlmNative.cancel(activeHandle) }
                    try {
                        // a fresh model takes the instruction from the file written last time, if there is one
                        val file: File? = instructionFile(context.applicationContext, request.system)
                        val restored: Boolean = restoreInstruction(file, request.system)
                        // no tokens to write: the model only reads (after a restore only the last token)
                        val read: Boolean = LlmNative.generate(activeHandle, request.system, request.user, 0, 0.0f) != null
                        contextInstruction = if (read) request.system else null
                        // the rewrite that follows reports where this read-ahead took the instruction from
                        restoredSinceLoad = restored
                        // request.user is the frame of an EMPTY dictation: the context holds no dictation
                        if (read && !restored && file != null && !file.exists()) saveInstruction(context.applicationContext, request, file)
                    } finally {
                        canceller.dispose()
                    }
                    scheduleIdleRelease()
                }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            CrashLogHelper.record("Preparing the writing mode failed", exception)
        }
    }


    /* Applies thread settings to the loaded model unless they are in effect already */
    private fun applyTuning(tuning: Tuning) {
        if (tuning == appliedTuning) return
        // a refused binding is no failure: the model then computes unbound
        if (!LlmNative.configure(handle, tuning.threads, tuning.pooled, tuning.cores)) Log.w(TAG, "The system refused to bind the model to cores ${tuning.cores}.")
        appliedTuning = tuning
    }


    private suspend fun rewriteOnDispatcher(context: Context, request: RewriteRequest, transcript: String, fallback: String, swissSpelling: Boolean, tuning: Tuning): Outcome {
        idleReleaseJob?.cancel()
        val loadStart: Long = SystemClock.elapsedRealtime()
        val failure: Failure? = ensureModelLoaded(context)
        val loadMillis: Long = SystemClock.elapsedRealtime() - loadStart
        if (failure != null) return Outcome(fallback, failure, null, loadMillis, lastDiagnostics)
        applyTuning(tuning)

        // an answer is about as long as the dictation; leave room for a longer rewording, never the whole context
        val maxTokens: Int = (transcript.length / 2 + 120).coerceIn(160, 900)
        val activeHandle: Long = handle
        // stop the native loop when the caller goes away (field left, keyboard closed) or after the timeout
        val canceller = coroutineContext.job.invokeOnCompletion { cause -> if (cause != null) LlmNative.cancel(activeHandle) }
        val watchdog: Job = engineScope.launch(Dispatchers.Default) {
            delay(GENERATION_TIMEOUT_MILLIS)
            LlmNative.cancel(activeHandle)
        }
        // no read-ahead since loading (it was cancelled or the user was quick): take the instruction from its file
        val restored: Boolean = restoreInstruction(instructionFile(context, request.system), request.system)
        val answer: String? = try {
            LlmNative.generate(activeHandle, request.system, request.user, maxTokens, TEMPERATURE)
        } finally {
            watchdog.cancel()
            canceller.dispose()
        }
        val stats: LlmStats = LlmNative.stats(activeHandle)
        contextInstruction = if (answer != null) request.system else null
        lastInstructionSource = when {
            restored || (stats.reusedTokens > 0 && restoredSinceLoad) -> InstructionSource.FILE
            stats.reusedTokens > 0 -> InstructionSource.RESUMED
            else -> InstructionSource.READ
        }
        restoredSinceLoad = false
        scheduleIdleRelease()
        Log.i(TAG, "Generated ${stats.generatedTokens} tokens in ${stats.generationMillis} ms (prompt ${stats.promptTokens} tokens, ${stats.promptMillis} ms).")
        if (answer == null) return Outcome(fallback, Failure.GENERATION_FAILED, stats, loadMillis, lastDiagnostics)

        val result = Rewrite.result(withoutThinking(answer), transcript, fallback, swissSpelling, ended = stats.ended)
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
        val threads: Int = defaultThreads()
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
        contextInstruction = null
        restoredSinceLoad = false
        appliedTuning = Tuning(threads, pooled = false, cores = emptyList())
        loadedModelUri = storedUri
        return null
    }


    /* One step of the self-check: how the model was loaded and what it answered to the control question */
    data class CheckStep(val label: String, val loaded: Boolean, val answer: String?, val passed: Boolean, val firstTokens: List<Int>, val stats: LlmStats?, val loadMillis: Long)

    /* The control question of the self-check. Any working model answers it with a sentence that names the
       city; the app's own request format is used, with greedy decoding so the answer does not vary. */
    const val CONTROL_QUESTION: String = "Schreibe einen kurzen Satz über Berlin."
    const val CONTROL_EXPECTED_WORD: String = "Berlin"


    /* Loads the selected model in the given way and asks the control question. Leaves no model loaded. */
    suspend fun controlCheck(context: Context, label: String, threads: Int, useMmap: Boolean = true, useRepack: Boolean = true): CheckStep = withContext(llmDispatcher) {
        idleReleaseJob?.cancel()
        releaseHandle()
        val failed = CheckStep(label, false, null, false, emptyList(), null, 0L)
        if (!LlmNative.ensureLibrary()) return@withContext failed
        val uri: Uri = Uri.parse(PreferencesHelper.loadLlmModelUri())
        val fileDescriptor: ParcelFileDescriptor = try {
            context.applicationContext.contentResolver.openFileDescriptor(uri, "r")
        } catch (exception: Exception) {
            null
        } ?: return@withContext failed
        val loadStart: Long = SystemClock.elapsedRealtime()
        val checkHandle: Long = LlmNative.load(fileDescriptor.detachFd(), 512, threads, useMmap, useRepack)
        val loadMillis: Long = SystemClock.elapsedRealtime() - loadStart
        if (checkHandle == 0L) return@withContext failed.copy(loadMillis = loadMillis)
        try {
            val tokens: List<Int> = LlmNative.promptTokens(checkHandle, "", CONTROL_QUESTION).take(16)
            val answer: String? = LlmNative.generate(checkHandle, "", CONTROL_QUESTION, 40, 0.0f)
            val stats: LlmStats = LlmNative.stats(checkHandle)
            val passed: Boolean = answer != null && stats.ended && answer.contains(CONTROL_EXPECTED_WORD, ignoreCase = true)
            CheckStep(label, true, answer, passed, tokens, stats, loadMillis)
        } finally {
            LlmNative.release(checkHandle)
        }
    }


    /* SHA-256 of the selected model file as lowercase hex, or null when it cannot be read. Takes several
       seconds for a file of a few gigabytes, so the result is kept until another file is selected. */
    suspend fun modelChecksum(context: Context): String? = withContext(Dispatchers.IO) {
        val storedUri: String = PreferencesHelper.loadLlmModelUri()
        val identity: String = modelIdentity(context.applicationContext, Uri.parse(storedUri)) ?: return@withContext null
        PreferencesHelper.loadLlmModelChecksum(storedUri, identity)?.let { return@withContext it }
        try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            context.applicationContext.contentResolver.openInputStream(Uri.parse(storedUri))?.use { stream ->
                val buffer = ByteArray(1 shl 20)
                while (true) {
                    val count: Int = stream.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            } ?: return@withContext null
            val checksum: String = digest.digest().joinToString("") { "%02x".format(it) }
            // only if the same file is still selected
            if (PreferencesHelper.loadLlmModelUri() == storedUri) PreferencesHelper.saveLlmModelChecksum(storedUri, identity, checksum)
            checksum
        } catch (exception: Exception) {
            null
        }
    }


    /* Checksums of model files as published, to tell a damaged download from a computing problem */
    val KNOWN_MODELS: List<ModelFileCheck.KnownModel> = listOf(
        ModelFileCheck.KnownModel(
            "882e8d2db44dc554fb0ea5077cb7e4bc49e7342a1f0da57901c0802ea21a0863", "gemma-3-4b-it-Q4_K_M.gguf", 2_489_757_856L,
            "gemma-3-4b-it-Q4_K_M.gguf (ggml-org)"
        )
    )
    val KNOWN_MODEL_CHECKSUMS: Map<String, String> = KNOWN_MODELS.associate { it.checksum to it.label }


    /* The selected file judged by name, size and checksum: damaged and incomplete downloads named as such */
    fun judgeModelFile(context: Context, checksum: String?): ModelFileCheck.Verdict {
        val storedUri: String = PreferencesHelper.loadLlmModelUri()
        if (storedUri.isEmpty()) return ModelFileCheck.Verdict.Unknown
        val bytes: Long? = modelSize(context, Uri.parse(storedUri))
        return ModelFileCheck.judge(PreferencesHelper.loadLlmModelDisplayName(), bytes, checksum, KNOWN_MODELS)
    }


    /* A sentence for each reason a writing mode can fall back to the verbatim text */
    fun failureText(context: Context, failure: Failure): String = context.getString(
        when (failure) {
            Failure.UNSUPPORTED_CPU -> R.string.llm_failure_unsupported_cpu
            Failure.NO_MODEL -> R.string.llm_failure_no_model
            Failure.MODEL_UNREADABLE -> R.string.llm_failure_model_unreadable
            Failure.NOT_ENOUGH_MEMORY -> R.string.llm_failure_not_enough_memory
            Failure.LOAD_FAILED -> R.string.llm_failure_load_failed
            Failure.GENERATION_FAILED -> R.string.llm_failure_generation_failed
            Failure.NOT_AN_EDIT -> R.string.llm_failure_not_an_edit
        }
    )


    /* The number of threads a normal run uses on this device */
    fun defaultThreads(): Int = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 4)


    /* How a normal run computes: worker threads kept between tokens, not bound to cores. Measured on a
       Pixel 8 Pro (0.2.3): 9.7 tokens/s with kept threads against 5.5 to 6.8 with threads started for every
       token; binding to the fast cores gained nothing on top. */
    fun defaultTuning(): Tuning = Tuning(defaultThreads(), pooled = true, cores = emptyList())


    /* Whether the writing modes can be offered at all: a model is selected and the processor can run it */
    fun isAvailable(): Boolean = PreferencesHelper.loadLlmModelUri().isNotEmpty() && LlmNative.isSupportedCpu()


    /* The maximum frequency of each core in kHz as the kernel reports it, null where it cannot be read */
    fun coreFrequencies(): List<Long?> = List(Runtime.getRuntime().availableProcessors()) { index ->
        try {
            java.io.File("/sys/devices/system/cpu/cpu$index/cpufreq/cpuinfo_max_freq").readText().trim().toLongOrNull()
        } catch (exception: Exception) {
            null
        }
    }


    /* The fast cores of this device, empty when there is nothing to choose or the frequencies are unreadable */
    fun fastCores(): List<Int> = CoreSelection.fastCores(coreFrequencies())


    /* True when the file starts with the GGUF magic — blocking I/O */
    /* What a picked file is (language model, saved web page, speech model, …); null when it cannot be opened,
       e.g. while the browser is still downloading it — blocking I/O */
    fun checkGguf(context: Context, uri: Uri): GgufHeader.Kind? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(GgufHeader.LENGTH)
                var offset = 0
                while (offset < header.size) {
                    val count: Int = stream.read(header, offset, header.size - offset)
                    if (count < 0) break
                    offset += count
                }
                GgufHeader.classify(header.copyOf(offset))
            }
        } catch (exception: Exception) {
            null
        }
    }


    fun isGguf(context: Context, uri: Uri): Boolean = checkGguf(context, uri) == GgufHeader.Kind.GGUF


    /* Size of the model file in bytes, or null when it cannot be opened — blocking I/O */
    /* Size and modification time of the model file: a new download under the same name (same URI, often the
       same size) is another file and gets its own checksum — 0.5.2 showed the checksum of a damaged earlier
       download for a good new one. Null when the file cannot be opened. */
    fun modelIdentity(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                val stat = android.system.Os.fstat(descriptor.fileDescriptor)
                if (stat.st_size > 0) "${stat.st_size} ${stat.st_mtime}" else null
            }
        } catch (exception: Exception) {
            null
        }
    }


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


    /* The file for this instruction of the selected model — null while the model's checksum is not known yet
       (it is computed when the file is selected in the settings) */
    private fun instructionFile(context: Context, system: String): File? {
        val storedUri: String = PreferencesHelper.loadLlmModelUri()
        val identity: String = modelIdentity(context, Uri.parse(storedUri)) ?: return null
        val checksum: String = PreferencesHelper.loadLlmModelChecksum(storedUri, identity) ?: return null
        return File(File(context.cacheDir, INSTRUCTION_DIRECTORY), InstructionCache.fileName(checksum, system))
    }


    /* Restores the instruction from its file unless the context holds it already — after loading and after
       another writing mode; false when there is nothing to restore. A failed restore leaves an empty context:
       the model then simply reads the instruction. */
    private fun restoreInstruction(file: File?, system: String): Boolean {
        if (file == null || contextInstruction == system || !file.exists()) return false
        val restored: Boolean = LlmNative.restorePrefix(handle, file.path)
        contextInstruction = if (restored) system else null
        if (restored) {
            restoredSinceLoad = true
            Log.i(TAG, "Instruction restored from its file.")
        } else {
            // damaged or from another build of the library: write it anew next time
            file.delete()
        }
        return restored
    }


    /* Writes the instruction just read ahead to its file and tidies the directory. request must be the request
       of an empty dictation; the native side refuses anything else in the context. */
    private fun saveInstruction(context: Context, request: RewriteRequest, file: File) {
        val directory: File = file.parentFile ?: return
        if (!directory.exists() && !directory.mkdirs()) return
        if (!LlmNative.savePrefix(handle, request.system, request.user, file.path)) return
        val names: Map<String, Long> = directory.listFiles()?.associate { it.name to it.lastModified() } ?: emptyMap()
        InstructionCache.toDelete(names, file.name).forEach { File(directory, it).delete() }
        Log.i(TAG, "Instruction written to its file (${file.length() / 1024} KB).")
    }


    /* Deletes every saved instruction — when another model file is selected */
    fun forgetInstructions(context: Context) {
        File(context.cacheDir, INSTRUCTION_DIRECTORY).listFiles()?.forEach { it.delete() }
    }


    /* Keeps the model in memory for a dictation; a later dictation takes over the hold */
    fun hold(dictation: Any) {
        engineScope.launch {
            heldFor = dictation
            idleReleaseJob?.cancel()
        }
    }


    /* The dictation is over, whatever became of it: from now on the model counts as idle. Ignored when a newer
       dictation holds the model already. */
    fun endHold(dictation: Any) {
        engineScope.launch {
            if (heldFor !== dictation) return@launch
            heldFor = null
            if (handle != 0L) scheduleIdleRelease()
        }
    }


    /* Whether a model is in memory right now (device test) */
    internal suspend fun isModelLoaded(): Boolean = withContext(llmDispatcher) { handle != 0L }


    /* Releases the model after the idle time — only call while on llmDispatcher. Does nothing while a dictation
       holds the model: endHold starts the clock then. */
    private fun scheduleIdleRelease() {
        idleReleaseJob?.cancel()
        if (heldFor != null) return
        idleReleaseJob = engineScope.launch {
            delay(idleReleaseMillis)
            releaseHandle()
            Log.i(TAG, "Language model released after idling.")
        }
    }


    /* Releases the model and waits until it is gone (trial run) */
    suspend fun release() = withContext(llmDispatcher) {
        idleReleaseJob?.cancel()
        releaseHandle()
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
            appliedTuning = null
            contextInstruction = null
            restoredSinceLoad = false
        }
    }

}
