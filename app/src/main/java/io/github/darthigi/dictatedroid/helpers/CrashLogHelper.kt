/*
 * CrashLogHelper.kt
 * Implements the CrashLogHelper object
 * A CrashLogHelper keeps the last error in an app-private file, so it can be read without adb
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

package io.github.darthigi.dictatedroid.helpers

import android.content.Context
import android.os.Build
import android.util.Log
import io.github.darthigi.dictatedroid.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


/*
 * CrashLogHelper object
 */
object CrashLogHelper {

    private val TAG: String = CrashLogHelper::class.java.simpleName
    private const val FILE_NAME: String = "last-error.txt"
    private const val MAX_MESSAGE_CHARS: Int = 300
    private const val MAX_FILE_CHARS: Int = 12_000

    private var logFile: File? = null


    /* Remembers where the log lives and records every uncaught exception before the process dies.
       The file stays in the app's private storage: no backup, no network, nothing leaves the device. */
    fun install(context: Context) {
        logFile = File(context.filesDir, FILE_NAME)
        val previousHandler: Thread.UncaughtExceptionHandler? = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            record("Uncaught exception on thread ${thread.name}", throwable)
            previousHandler?.uncaughtException(thread, throwable)
        }
    }


    /* Writes one error: time, versions, device, and the stack trace. Never dictated text — only exception
       types, their (shortened) messages and code locations. Replaces the previous entry. */
    fun record(where: String, throwable: Throwable) {
        Log.e(TAG, where, throwable)
        val file: File = logFile ?: return
        try {
            val text = StringBuilder()
            text.append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())).append('\n')
            text.append("DictateDroid ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(", ").append(BuildConfig.BUILD_TYPE).append(")\n")
            text.append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append("), ")
            text.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(", ").append(Build.SUPPORTED_ABIS.joinToString("/")).append('\n')
            text.append(where).append("\n\n")
            var current: Throwable? = throwable
            var depth = 0
            while (current != null && depth < 5) {
                if (depth > 0) text.append("Caused by: ")
                text.append(current.javaClass.name)
                current.message?.let { text.append(": ").append(it.take(MAX_MESSAGE_CHARS)) }
                text.append('\n')
                for (frame in current.stackTrace.take(40)) text.append("    at ").append(frame).append('\n')
                current = current.cause
                depth++
            }
            file.writeText(text.toString().take(MAX_FILE_CHARS))
        } catch (exception: Exception) {
            Log.e(TAG, "Unable to write the error log.", exception)
        }
    }


    /* Keeps a plain report (e.g. the state of a diagnosis before a risky step) as the last entry */
    fun recordText(where: String, text: String) {
        val file: File = logFile ?: return
        try {
            val head: String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()) + "\n" + where + "\n\n"
            file.writeText((head + text).take(MAX_FILE_CHARS))
        } catch (exception: Exception) {
            Log.e(TAG, "Unable to write the report.", exception)
        }
    }


    /* Returns the last recorded error, or null when there is none */
    fun read(): String? {
        val file: File = logFile ?: return null
        return try {
            if (file.exists()) file.readText().takeIf { it.isNotBlank() } else null
        } catch (exception: Exception) {
            null
        }
    }


    /* Deletes the recorded error */
    fun clear() {
        try {
            logFile?.delete()
        } catch (exception: Exception) {
            Log.e(TAG, "Unable to delete the error log.", exception)
        }
    }

}
