/*
 * InstructionCache.kt
 * Names and tidies the files that keep a writing mode's read instruction between model loads.
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

package io.github.darthigi.dictatedroid.text

import java.security.MessageDigest


/*
 * InstructionCache object
 * Reading the instruction of a writing mode takes the language model about 11 seconds on a
 * phone; after the model was released for idling it had to read it again. The state of the read
 * instruction is written to a file instead. A file belongs to one model file (by its checksum)
 * and one instruction text (mode, spelling, the user's own terms — all part of the text), so a
 * changed model or dictionary can never pick up a stale state. Only instructions are kept, never
 * a dictation (see LlmNative.savePrefix).
 */
object InstructionCache {

    const val SUFFIX: String = ".state"

    /* The four writing modes. A file of Gemma 3 4B holds 50–80 MB, so not more: an older one (another
       dictionary, the other spelling) is simply read again once. */
    const val KEEP: Int = 4

    private const val PART: Int = 16

    /** The file name for [system] read by the model with checksum [modelChecksum] */
    fun fileName(modelChecksum: String, system: String): String =
        modelChecksum.lowercase().take(PART) + "-" + sha256(system).take(PART) + SUFFIX

    /**
     * Which of the files in the directory ([names], with their last-modified times) to delete
     * once [current] has been written: every file of another model, and the oldest beyond [KEEP].
     * Anything not named like a state file is left alone; so is [current].
     */
    fun toDelete(names: Map<String, Long>, current: String): List<String> {
        val model: String = current.substringBefore('-')
        val states = names.filterKeys { it.endsWith(SUFFIX) && it.contains('-') && it != current }
        val otherModel = states.keys.filter { it.substringBefore('-') != model }
        val sameModel = states.filterKeys { it.substringBefore('-') == model }
            .entries.sortedByDescending { it.value }.map { it.key }
        return otherModel + sameModel.drop(KEEP - 1)
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
