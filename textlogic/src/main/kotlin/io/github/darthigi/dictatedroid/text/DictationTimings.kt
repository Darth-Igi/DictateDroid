/*
 * DictationTimings.kt
 * The figures of the last few dictations — durations, engine and model, never any text.
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

package io.github.darthigi.dictatedroid.text


/*
 * DictationTimings object
 * Kept so a user can send figures instead of a feeling when dictation is slow. Stored as one
 * line per dictation, newest first, at most [KEEP] lines.
 */
object DictationTimings {

    const val KEEP: Int = 5

    data class Entry(
        val audioMillis: Long,
        val loadMillis: Long,
        val recognitionMillis: Long,
        val engine: String,
        val model: String,
        val cpu: String,
        val failed: Boolean,
        val rewrite: Rewrite? = null
    )

    /** The writing mode's part of a dictation: how long the user waited for it in all ([totalMillis]),
     *  and of that loading the model, reading (the rest of) the request and writing the answer.
     *  [instruction]: READ, RESUMED (still in memory) or FILE (restored from its file). */
    data class Rewrite(
        val mode: String,
        val totalMillis: Long,
        val loadMillis: Long,
        val instruction: String,
        val readMillis: Long,
        val writeMillis: Long,
        val failed: Boolean,
        /** waited for the read-ahead still running when the dictation was recognized (0.5.1 on) */
        val waitMillis: Long = 0L
    )

    /** [stored] with [entry] put in front, cut to [KEEP] entries */
    fun add(stored: String, entry: Entry): String =
        (listOf(encode(entry)) + stored.lines().filter { decode(it) != null }).take(KEEP).joinToString("\n")

    /** The entries in [stored], newest first; lines that cannot be read are skipped */
    fun read(stored: String): List<Entry> = stored.lines().mapNotNull { decode(it) }

    private const val SEPARATOR = '|'

    private fun clean(text: String): String = text.replace(SEPARATOR, ' ').replace('\n', ' ').replace('\r', ' ')

    private fun encode(e: Entry): String {
        val parts = mutableListOf(
            e.audioMillis.toString(), e.loadMillis.toString(), e.recognitionMillis.toString(),
            clean(e.engine), clean(e.model), clean(e.cpu), if (e.failed) "1" else "0"
        )
        e.rewrite?.let { r ->
            parts += listOf(
                clean(r.mode), r.totalMillis.toString(), r.loadMillis.toString(), clean(r.instruction),
                r.readMillis.toString(), r.writeMillis.toString(), if (r.failed) "1" else "0", r.waitMillis.toString()
            )
        }
        return parts.joinToString(SEPARATOR.toString())
    }

    /* 7 fields, or 15 with a writing mode (lines written by 0.4.0 have 7, by 0.5.0 14: no waiting time) */
    private fun decode(line: String): Entry? {
        val parts = line.split(SEPARATOR)
        if (parts.size != 7 && parts.size != 14 && parts.size != 15) return null
        val rewrite: Rewrite? = if (parts.size >= 14) {
            Rewrite(
                mode = parts[7],
                totalMillis = parts[8].toLongOrNull() ?: return null,
                loadMillis = parts[9].toLongOrNull() ?: return null,
                instruction = parts[10],
                readMillis = parts[11].toLongOrNull() ?: return null,
                writeMillis = parts[12].toLongOrNull() ?: return null,
                failed = parts[13] == "1",
                waitMillis = if (parts.size == 15) parts[14].toLongOrNull() ?: return null else 0L
            )
        } else null
        return Entry(
            audioMillis = parts[0].toLongOrNull() ?: return null,
            loadMillis = parts[1].toLongOrNull() ?: return null,
            recognitionMillis = parts[2].toLongOrNull() ?: return null,
            engine = parts[3], model = parts[4], cpu = parts[5],
            failed = parts[6] == "1",
            rewrite = rewrite
        )
    }
}
