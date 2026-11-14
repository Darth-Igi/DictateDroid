/*
 * InventedDeadlineFilter.kt
 * Ported from Blitztext (BlitztextShared/AI/InventedDeadlineFilter.swift)
 * Copyright (c) 2026 Blitztext contributors — MIT License, see licenses/BLITZTEXT-LICENSE
 *
 * In Blitztext this runs on meeting summaries, which DictateDroid does not have. It is
 * ported with its tests as requested and is not called by any writing mode yet.
 */
package io.github.darthigi.dictatedroid.text

/**
 * Removes deadlines a language model added to the to-dos of a summary although the
 * transcript never mentions them. Small on-device models like to fill "(bis Freitag)" behind
 * a to-do even when nobody named a day. In doubt a deadline stays: when one of its words was
 * said, when it is only a number, or when the transcript is not German.
 */
object InventedDeadlineFilter {
    /* Words that carry no date of their own ("bis spätestens Ende ..."). */
    private val fillers: Set<String> = setOf(
        "bis", "zum", "zur", "am", "an", "im", "in", "der", "die", "das", "des", "dem", "den",
        "spätestens", "ca", "etwa", "frist", "termin",
    )

    /* A bullet ("- ", "* ", "• ", "– ", "1. ") ending in a parenthesis, maybe followed by
       punctuation. Group 1 is the bullet without the parenthesis, group 2 its content. */
    private val bulletWithParenthesis = icu("""^(\s*(?:[-*•–]|\d+[.)])\s+.*?)\s*\(([^()]*)\)[\s.,;!]*$""")

    private val notAlphanumeric = icu("""[^\p{L}\p{N}]+""")

    /**
     * @param transcriptIsGerman The summary is always German. Only a German transcript
     *   can be compared word by word; "by Friday" would otherwise lose its "(bis Freitag)".
     */
    fun filtered(summary: String, transcript: String, transcriptIsGerman: Boolean): String {
        if (!transcriptIsGerman) return summary
        val spoken = words(transcript).toSet()
        var inToDos = false
        return summary.split("\n").joinToString("\n") { line ->
            val heading = heading(line)
            if (heading != null) {
                inToDos = heading == "to-dos" || heading == "todos" || heading == "to-do"
                line
            } else if (inToDos) {
                keepingNamedDeadline(line, spoken)
            } else {
                line
            }
        }
    }

    private fun words(text: String): List<String> = text.lowercase().split(notAlphanumeric).filter { it.isNotEmpty() }

    /* "To-dos", "**To-dos:**" or "## Entscheidungen" become their bare lowercased name. */
    private fun heading(line: String): String? {
        val bare = line.trim { it in "#*: " || it.isWhitespace() }.lowercase()
        val headings = listOf("zusammenfassung", "entscheidungen", "to-dos", "todos", "to-do")
        return if (bare in headings) bare else null
    }

    private fun keepingNamedDeadline(line: String, spoken: Set<String>): String {
        val match = bulletWithParenthesis.find(line) ?: return line
        val bullet = match.groupValues[1]
        val inside = match.groupValues[2]

        // Numbers are not checked: a spoken "dreiundzwanzigsten" can come back as "23.".
        val deadlineWords = words(inside).filter { it.length >= 2 && it !in fillers && !it.all { c -> c.isDigit() } }
        if (deadlineWords.isEmpty()) return line

        // Whole spoken words, so "ende" is not found in "Kalender". A prefix is enough to
        // keep "Freitag" when someone said "freitags" or "Freitagabend".
        val wasSaid = deadlineWords.any { word -> spoken.any { it.startsWith(word) } }
        return if (wasSaid) line else bullet
    }
}
