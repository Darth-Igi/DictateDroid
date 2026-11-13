/*
 * SpokenTime.kt
 * Ported from Blitztext (BlitztextShared/Transcription/SpokenTime.swift)
 * Copyright (c) 2026 Blitztext contributors — MIT License, see licenses/BLITZTEXT-LICENSE
 */
package io.github.darthigi.dictatedroid.text

/**
 * Writes spoken German times as times: speech recognition puts down what was said, so
 * "sechzehn Uhr fünfundvierzig bis siebzehn Uhr fünf" comes out as "16 Uhr 45 bis 17 Uhr 5".
 * Becomes "16:45 bis 17:05 Uhr". Only German, and only an hour 0 to 23 with "Uhr" and
 * minutes 0 to 59 right after it; "um 10 Uhr" and "um 10 Uhr 3 Personen" stay as they are.
 */
object SpokenTime {
    // "16 Uhr 45" -> "16:45 Uhr". The minutes must end the clause or be followed by a
    // lower-case word: a capitalised word after them is a noun the number counts.
    private val time = icu("""(?<![\d:.,])\b([01]?\d|2[0-3]) Uhr (\d{1,2})\b(?![\d:.,]\d)(?=$|[^\s\p{L}\d]|\s+\p{Ll})""")

    // "16:45 Uhr bis 17:05 Uhr" -> "16:45 bis 17:05 Uhr".
    private val range = icu("""\b(\d{1,2}:\d{2}) Uhr (bis) (\d{1,2}:\d{2}) Uhr\b""")

    fun format(text: String, language: String): String {
        if (!language.lowercase().startsWith("de")) return text
        val result = time.replace(text) { match ->
            val hour = match.groupValues[1].toInt()
            val minute = match.groupValues[2].toInt()
            if (minute < 60) "%d:%02d Uhr".format(hour, minute) else match.value
        }
        return range.replace(result, "$1 $2 $3 Uhr")
    }
}
