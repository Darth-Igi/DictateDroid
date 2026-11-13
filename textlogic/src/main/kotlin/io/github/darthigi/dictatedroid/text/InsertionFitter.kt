/*
 * InsertionFitter.kt
 * Ported from Blitztext (BlitztextMac/Services/InsertionFitter.swift)
 * Copyright (c) 2026 Blitztext contributors — MIT License, see licenses/BLITZTEXT-LICENSE
 */
package io.github.darthigi.dictatedroid.text

/**
 * Fits a dictation into the text around the cursor: a space where words would touch, a
 * capital letter at a sentence start, a lowercase function word mid-sentence and no
 * period where the sentence goes on. Only the edges of the dictation change.
 *
 * Plain rules instead of the language model, so it also works for word-for-word dictation.
 */
object InsertionFitter {
    fun fit(text: String, before: String, after: String): String {
        var result = text.trim()
        if (result.isEmpty()) return text

        if (startsSentence(before)) {
            result = uppercasingFirstLetter(result)
        } else if (continuesSentence(before)) {
            result = lowercasingFunctionWord(result)
        }

        if (needsSpaceBefore(result, before)) {
            result = " $result"
        }

        val next = after.firstOrNull()
        if (next != null) {
            if (result.endsWith(".") && next in ".,;:!?") {
                result = result.dropLast(1)
            } else if (result.endsWith(".") && sentenceContinues(after) && endsWithWord(result)) {
                result = result.dropLast(1)
            }
            if (next.isLetterOrDigit() || next in "„(") {
                result += " "
            }
        }
        return result
    }

    // --- Sentence position ---

    /* Text before the cursor without trailing spaces; line breaks stay. */
    private fun trimmedBefore(before: String): String = before.trimEnd(' ', '\t', ' ')

    private fun isNewline(character: Char): Boolean =
        character == '\n' || character == '\r' || character == ' ' || character == ' '

    private fun startsSentence(before: String): Boolean {
        val last = trimmedBefore(before).lastOrNull() ?: return true
        return isNewline(last) || last in ".!?…"
    }

    private fun continuesSentence(before: String): Boolean {
        val last = trimmedBefore(before).lastOrNull() ?: return false
        return last.isLetterOrDigit() || last in ",;-–"
    }

    /* The text after the cursor goes on with a lowercase word on the same line. */
    private fun sentenceContinues(after: String): Boolean {
        val first = after.firstOrNull { it != ' ' && it != '\t' } ?: return false
        return first.isLetter() && first.isLowerCase()
    }

    /* The last word has at least four letters, so "usw." or "z. B." keep their period. */
    private fun endsWithWord(text: String): Boolean {
        val body = text.dropLast(1)
        val lastWord = body.takeLastWhile { it.isLetter() }
        return lastWord.length >= 4 && body.lastOrNull()?.isLetter() == true
    }

    // --- Spacing ---

    private fun needsSpaceBefore(text: String, before: String): Boolean {
        val previous = before.lastOrNull() ?: return false
        if (previous.isWhitespace()) return false
        val first = text.firstOrNull() ?: return false
        if (first in ",.;:!?)]}…") return false
        if (previous in "([{„‚@#_") return false
        val beforePrevious = before.dropLast(1).lastOrNull()
        val previousStandsAlone = beforePrevious == null || beforePrevious.isWhitespace() || beforePrevious in "([{"
        // "gut - und" is a dash and wants a space, "E-" or "und/" join the next word.
        if (previous in "-/–") return previousStandsAlone
        // A straight or curly quote opens when nothing or a space comes before it.
        if (previous in "\"'“‘«»") return !previousStandsAlone
        return true
    }

    // --- Capitalization ---

    private fun uppercasingFirstLetter(text: String): String {
        val first = text.firstOrNull() ?: return text
        if (!first.isLowerCase()) return text
        return first.uppercase() + text.substring(1)
    }

    /* "Und dann" becomes "und dann" after "Ich gehe heim". Nouns keep their capital,
       and so do "Sie", "Ihr" and "I", whose meaning depends on it. */
    private fun lowercasingFunctionWord(text: String): String {
        val word = text.takeWhile { it.isLetter() }
        val first = word.firstOrNull() ?: return text
        if (!first.isUpperCase() || !word.drop(1).all { it.isLowerCase() } || word.lowercase() !in functionWords) {
            return text
        }
        return first.lowercase() + text.substring(1)
    }

    val functionWords: Set<String> = setOf(
        // German
        "aber", "als", "also", "am", "an", "auch", "auf", "aus", "außerdem", "bei", "bin", "bis", "bitte",
        "da", "dabei", "dafür", "damit", "danach", "dann", "darum", "das", "dass", "dein", "deine", "dem",
        "den", "denn", "der", "des", "deshalb", "die", "dies", "diese", "diesem", "diesen", "dieser", "dieses",
        "doch", "du", "durch", "eigentlich", "ein", "eine", "einem", "einen", "einer", "eines", "er", "es",
        "etwa", "falls", "für", "gegen", "gerade", "gern", "gerne", "heute", "hier", "ich", "im", "in", "ins",
        "ist", "ja", "jetzt", "kein", "keine", "man", "mein", "meine", "mit", "nach", "natürlich", "nicht",
        "noch", "nun", "nur", "ob", "oder", "ohne", "schon", "sehr", "sind", "so", "sonst", "sowie", "statt",
        "trotzdem", "um", "und", "uns", "unser", "unsere", "unter", "vielleicht", "vom", "von", "vor", "war",
        "was", "weil", "wenn", "wer", "wie", "wir", "wo", "zu", "zum", "zur", "zwar",
        // English
        "a", "about", "after", "also", "and", "are", "as", "at", "be", "because", "but", "by", "for", "from",
        "if", "is", "it", "its", "just", "maybe", "my", "not", "of", "on", "or", "our", "than", "that", "the",
        "then", "there", "these", "they", "this", "those", "to", "we", "what", "when", "where", "which",
        "while", "who", "with", "you", "your",
    )
}
