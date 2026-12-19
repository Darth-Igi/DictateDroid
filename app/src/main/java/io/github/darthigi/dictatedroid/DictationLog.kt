/*
 * DictationLog.kt
 * Keeps the figures of the last dictations for Settings → About: how long was spoken, how long
 * loading and recognition took, which engine and model. Never any text.
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

package io.github.darthigi.dictatedroid

import android.content.Context
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper
import io.github.darthigi.dictatedroid.text.DictationTimings
import java.util.Locale


object DictationLog {

    fun add(entry: DictationTimings.Entry) {
        PreferencesHelper.saveDictationTimings(DictationTimings.add(PreferencesHelper.loadDictationTimings(), entry))
    }

    /* One line per dictation, newest first; empty when there was none yet */
    fun describe(context: Context): String =
        DictationTimings.read(PreferencesHelper.loadDictationTimings()).joinToString("\n") { e ->
            val line = context.getString(
                R.string.pref_dictation_timings_line,
                seconds(e.audioMillis), seconds(e.recognitionMillis), e.engine, e.model
            )
            val load = if (e.loadMillis > 0) context.getString(R.string.pref_dictation_timings_load, seconds(e.loadMillis)) else ""
            val failed = if (e.failed) context.getString(R.string.pref_dictation_timings_failed) else ""
            val rewrite = e.rewrite?.let { r ->
                val source = context.getString(
                    when (r.instruction) {
                        "FILE" -> R.string.pref_dictation_timings_instruction_file
                        "RESUMED" -> R.string.pref_dictation_timings_instruction_resumed
                        else -> R.string.pref_dictation_timings_instruction_read
                    }
                )
                "\n  " + context.getString(
                    R.string.pref_dictation_timings_rewrite,
                    r.mode, seconds(r.totalMillis), seconds(r.loadMillis), source, seconds(r.readMillis), seconds(r.writeMillis)
                ) +
                    (if (r.waitMillis > 100) context.getString(R.string.pref_dictation_timings_wait, seconds(r.waitMillis)) else "") +
                    (if (r.failed) context.getString(R.string.pref_dictation_timings_failed) else "")
            } ?: ""
            line + load + failed + rewrite
        }

    /* The CPU backend of the most recent dictation ("CPU NEON DOTPROD …"), empty when none */
    fun lastCpu(): String = DictationTimings.read(PreferencesHelper.loadDictationTimings()).firstOrNull()?.cpu ?: ""

    private fun seconds(millis: Long): String = String.format(Locale.getDefault(), "%.1f s", millis / 1000.0)
}
