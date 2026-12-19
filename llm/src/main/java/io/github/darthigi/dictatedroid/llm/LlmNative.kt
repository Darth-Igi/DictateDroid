/*
 * LlmNative.kt
 * Implements the LlmNative object
 * LlmNative is the Kotlin side of the JNI bridge to llama.cpp (llm_jni.cpp)
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

package io.github.darthigi.dictatedroid.llm

import java.io.File


/* Timings of one generation */
data class LlmStats(
    val promptTokens: Int,
    val generatedTokens: Int,
    val promptMillis: Long,
    val generationMillis: Long,
    /* true when the model ended its answer itself; false when it ran into the token limit */
    val ended: Boolean = true,
    /* how many of the prompt tokens were still in the context from the request before and not read again */
    val reusedTokens: Int = 0
) {
    val tokensPerSecond: Double get() = if (generationMillis > 0) generatedTokens * 1000.0 / generationMillis else 0.0
    val readTokens: Int get() = promptTokens - reusedTokens
    val readTokensPerSecond: Double get() = if (promptMillis > 0) readTokens * 1000.0 / promptMillis else 0.0
}


/*
 * LlmNative object
 * Not thread-safe by itself: load, generate and release must be serialized by the caller.
 * cancel may be called from any thread.
 */
object LlmNative {

    @Volatile private var libraryLoaded: Boolean = false


    /* The arm64 library is built for ARMv8.2 with dot-product instructions; x86_64 (emulator) always works.
       Checked before the library is loaded, so an older phone gets a clear "not supported" instead of a crash. */
    fun isSupportedCpu(): Boolean = supportedCpu

    private val supportedCpu: Boolean by lazy { readSupportedCpu() }

    private fun readSupportedCpu(): Boolean {
        val abi: String = android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: return false
        if (abi == "x86_64") return true
        if (abi != "arm64-v8a") return false
        return try {
            File("/proc/cpuinfo").readLines().any { line ->
                line.startsWith("Features") && line.substringAfter(':').split(' ').contains("asimddp")
            }
        } catch (exception: Exception) {
            false
        }
    }


    /* Loads the native library on first use; false when this CPU is not supported or loading fails */
    @Synchronized
    fun ensureLibrary(): Boolean {
        if (libraryLoaded) return true
        if (!isSupportedCpu()) return false
        return try {
            System.loadLibrary("llm_jni")
            libraryLoaded = true
            true
        } catch (error: UnsatisfiedLinkError) {
            false
        }
    }


    /* Loads a GGUF model from an open file descriptor — native takes ownership and closes it. Returns 0 on failure. */
    fun load(fd: Int, contextTokens: Int, threads: Int, useMmap: Boolean = true, useRepack: Boolean = true): Long =
        nativeLoad(fd, contextTokens, threads, useMmap, useRepack)


    /* The token ids of the request as the model receives it — for diagnosis */
    fun promptTokens(handle: Long, system: String, user: String): IntArray =
        nativePromptTokens(handle, system.toByteArray(Charsets.UTF_8), user.toByteArray(Charsets.UTF_8)) ?: IntArray(0)


    /* Generates the answer to a system instruction and a user message; null on failure or cancellation */
    fun generate(handle: Long, system: String, user: String, maxTokens: Int, temperature: Float): String? {
        val answer: ByteArray = nativeGenerate(handle, system.toByteArray(Charsets.UTF_8), user.toByteArray(Charsets.UTF_8), maxTokens, temperature) ?: return null
        return String(answer, Charsets.UTF_8)
    }


    /* Timings of the last generation on this handle */
    fun stats(handle: Long): LlmStats {
        val values: LongArray = nativeStats(handle) ?: return LlmStats(0, 0, 0, 0, false)
        return LlmStats(values[0].toInt(), values[1].toInt(), values[2], values[3], values[4] == 1L, values[5].toInt())
    }


    /* Sets how the model computes from now on: the number of threads, whether the worker threads are kept
       between calls (pooled), and the CPU numbers they are bound to (empty: wherever the system puts them;
       binding implies pooled, and never more threads than CPUs). False when the system refused the binding. */
    fun configure(handle: Long, threads: Int, pooled: Boolean, cpus: List<Int>): Boolean =
        nativeConfigure(handle, threads, pooled, cpus.toIntArray())


    /* Writes the read instruction to a file, so a later load of the same model skips reading it. Only right
       after generate(handle, system, frame, 0, …) with the frame of an empty dictation: the context then holds
       the instruction and no dictation — anything else is refused (false). */
    fun savePrefix(handle: Long, system: String, frame: String, path: String): Boolean =
        nativeSavePrefix(handle, system.toByteArray(Charsets.UTF_8), frame.toByteArray(Charsets.UTF_8), path)


    /* Loads what savePrefix wrote into a freshly loaded model; false (and an empty context) on any problem */
    fun restorePrefix(handle: Long, path: String): Boolean = nativeRestorePrefix(handle, path)


    /* Asks a running generation to stop — callable from any thread */
    fun cancel(handle: Long) = nativeCancel(handle)


    /* Frees the model and its context */
    fun release(handle: Long) = nativeRelease(handle)


    /* Native functions implemented in llm_jni.cpp */
    private external fun nativeLoad(fd: Int, contextTokens: Int, threads: Int, useMmap: Boolean, useRepack: Boolean): Long
    private external fun nativePromptTokens(handle: Long, system: ByteArray, user: ByteArray): IntArray?
    private external fun nativeGenerate(handle: Long, system: ByteArray, user: ByteArray, maxTokens: Int, temperature: Float): ByteArray?
    private external fun nativeStats(handle: Long): LongArray?
    private external fun nativeConfigure(handle: Long, threads: Int, pooled: Boolean, cpus: IntArray): Boolean
    private external fun nativeSavePrefix(handle: Long, system: ByteArray, frame: ByteArray, path: String): Boolean
    private external fun nativeRestorePrefix(handle: Long, path: String): Boolean
    private external fun nativeCancel(handle: Long)
    private external fun nativeRelease(handle: Long)
}
