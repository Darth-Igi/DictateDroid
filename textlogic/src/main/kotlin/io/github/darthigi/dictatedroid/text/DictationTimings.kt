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
        val failed: Boolean
    )

    /** [stored] with [entry] put in front, cut to [KEEP] entries */
    fun add(stored: String, entry: Entry): String =
        (listOf(encode(entry)) + stored.lines().filter { decode(it) != null }).take(KEEP).joinToString("\n")

    /** The entries in [stored], newest first; lines that cannot be read are skipped */
    fun read(stored: String): List<Entry> = stored.lines().mapNotNull { decode(it) }

    private const val SEPARATOR = '|'

    private fun clean(text: String): String = text.replace(SEPARATOR, ' ').replace('\n', ' ').replace('\r', ' ')

    private fun encode(e: Entry): String = listOf(
        e.audioMillis.toString(), e.loadMillis.toString(), e.recognitionMillis.toString(),
        clean(e.engine), clean(e.model), clean(e.cpu), if (e.failed) "1" else "0"
    ).joinToString(SEPARATOR.toString())

    private fun decode(line: String): Entry? {
        val parts = line.split(SEPARATOR)
        if (parts.size != 7) return null
        return Entry(
            audioMillis = parts[0].toLongOrNull() ?: return null,
            loadMillis = parts[1].toLongOrNull() ?: return null,
            recognitionMillis = parts[2].toLongOrNull() ?: return null,
            engine = parts[3], model = parts[4], cpu = parts[5],
            failed = parts[6] == "1"
        )
    }
}
