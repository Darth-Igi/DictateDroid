/*
 * TranscriptParagraphService.kt
 * Ported from Blitztext (BlitztextMac/Services/TranscriptParagraphService.swift)
 * Copyright (c) 2026 Blitztext contributors — MIT License, see licenses/BLITZTEXT-LICENSE
 *
 * Deviation from the original: Blitztext finds sentences with Apple's NLTokenizer. Here a
 * small rule-based splitter does it, so the result is the same on the build machine and on
 * every Android version (java.text.BreakIterator behaves differently on the JVM and on
 * Android, where it is backed by ICU).
 */
package io.github.darthigi.dictatedroid.text

/**
 * Breaks a long transcript into paragraphs: after four substantial sentences (four words or
 * more) or 45 words, and only where a sentence really ends. Existing paragraphs stay exactly
 * as they are.
 */
object TranscriptParagraphService {
    private val paragraphSeparator = Regex("""\r?\n[\t ]*\r?\n(?:[\t ]*\r?\n)*""")

    fun format(text: String, language: String = ""): String {
        if (text.isEmpty()) return text
        // Keep existing paragraph separators exactly, and restart counting after each one.
        val result = StringBuilder()
        var start = 0
        for (match in paragraphSeparator.findAll(text)) {
            result.append(formatParagraph(text.substring(start, match.range.first)))
            result.append(match.value)
            start = match.range.last + 1
        }
        result.append(formatParagraph(text.substring(start)))
        return result.toString()
    }

    private const val CLOSING_MARKS = "\"'“”„«»‹›‘’)]}"
    private const val SENTENCE_ENDS = ".!?…。！？"

    private fun formatParagraph(text: String): String {
        val ranges = SentenceSplitter.sentences(text)
        if (ranges.size <= 1) return text

        val result = StringBuilder()
        var copyStart = 0
        var wordCount = 0
        var substantialSentences = 0
        for (index in 0 until ranges.size - 1) {
            val range = ranges[index]
            val sentenceWords = SentenceSplitter.wordCount(text, range.first, range.last + 1)
            wordCount += sentenceWords
            if (sentenceWords >= 4) substantialSentences++
            if (!(wordCount >= 45 || substantialSentences >= 4)) continue

            var end = range.last + 1
            while (end > range.first && text[end - 1].isWhitespace()) end--
            // A boundary at a newline alone must not split an unfinished sentence.
            val ending = text.substring(range.first, end).trim { it in CLOSING_MARKS }
            val last = ending.lastOrNull() ?: continue
            if (last !in SENTENCE_ENDS) continue

            var next = ranges[index + 1].first
            while (next < text.length && text[next].isWhitespace()) next++
            if (next < end || !text.substring(end, next).all { it.isWhitespace() }) continue
            result.append(text, copyStart, end)
            result.append("\n\n")
            copyStart = next
            wordCount = 0
            substantialSentences = 0
        }
        result.append(text, copyStart, text.length)
        return result.toString()
    }
}

/**
 * Splits text into sentences by rule: a sentence ends at ".", "!", "?" or "…" (plus closing
 * quotes or brackets) followed by whitespace, unless the dot belongs to an abbreviation, an
 * initial or an ordinal number ("Dr. Müller", "z. B.", "am 3. Mai"); a line break ends one too.
 * Each range covers the sentence and the whitespace after it, like NLTokenizer's ranges.
 */
object SentenceSplitter {
    private val abbreviations: Set<String> = setOf(
        // German
        "dr", "prof", "dipl", "ing", "hr", "fr", "nr", "str", "tel", "abs", "art", "bzw", "ca", "evtl", "ggf",
        "inkl", "exkl", "max", "min", "mind", "sog", "usw", "vgl", "zzgl", "bspw", "etc", "geb", "gez", "ua", "zb",
        "st", "mio", "mrd", "jh", "chr", "co",
        // English
        "mr", "mrs", "ms", "jr", "sr", "vs", "no", "inc", "ltd", "eg", "ie", "approx",
    )

    fun sentences(text: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var start = 0
        var index = 0
        while (index < text.length) {
            val character = text[index]
            var boundary = -1
            if (character == '\n' || character == '\r' || character == ' ' || character == ' ') {
                boundary = index + 1
            } else if (character in ".!?…。！？") {
                var end = index + 1
                while (end < text.length && text[end] in ".!?…。！？") end++
                while (end < text.length && text[end] in "\"'“”„«»‹›‘’)]}") end++
                val followedBySpace = end < text.length && text[end].isWhitespace()
                if (followedBySpace && !(character == '.' && end == index + 1 && isAbbreviationDot(text, index))) {
                    boundary = end
                } else {
                    index = end
                    continue
                }
            }
            if (boundary < 0) {
                index++
                continue
            }
            // the whitespace after a sentence belongs to it
            while (boundary < text.length && text[boundary].isWhitespace()) boundary++
            if (boundary > start) ranges += start until boundary
            start = boundary
            index = boundary
        }
        if (start < text.length) ranges += start until text.length
        return ranges
    }

    /** Words in text[start, end): pieces between whitespace that hold a letter or digit. */
    fun wordCount(text: String, start: Int, end: Int): Int {
        var count = 0
        var inWord = false
        var hasAlphanumeric = false
        for (index in start until end) {
            val character = text[index]
            if (character.isWhitespace()) {
                if (inWord && hasAlphanumeric) count++
                inWord = false
                hasAlphanumeric = false
            } else {
                inWord = true
                if (character.isLetterOrDigit()) hasAlphanumeric = true
            }
        }
        if (inWord && hasAlphanumeric) count++
        return count
    }

    /* The dot at dotIndex ends an abbreviation, a single letter or a number, and the sentence goes on. */
    private fun isAbbreviationDot(text: String, dotIndex: Int): Boolean {
        var wordStart = dotIndex
        while (wordStart > 0 && text[wordStart - 1].isLetterOrDigit()) wordStart--
        val word = text.substring(wordStart, dotIndex)
        if (word.isEmpty()) return false
        // "3. Mai", "am 12. kommt er": an ordinal when a lowercase word or a month-like word follows
        if (word.all { it.isDigit() }) {
            var next = dotIndex + 1
            while (next < text.length && text[next] == ' ') next++
            return next < text.length && text[next].isLetter() && word.length <= 2
        }
        if (word.length == 1 && word[0].isLetter()) return true // initials, "z. B."
        return word.lowercase() in abbreviations
    }
}
