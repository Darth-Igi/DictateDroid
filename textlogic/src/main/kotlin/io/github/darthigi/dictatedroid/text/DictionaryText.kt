/*
 * DictionaryText.kt
 * Reads the user's dictionary from the plain text they edit in the settings.
 */
package io.github.darthigi.dictatedroid.text

/**
 * The dictionary is edited as text: custom terms one per line, fixed replacements one per
 * line as "spoken = written" (also "->" or "→"). Blank lines and lines without both sides
 * are ignored, duplicates keep their first entry.
 */
object DictionaryText {
    private val separator = Regex("""\s*(?:=|->|→)\s*""")

    fun parseTerms(text: String): List<String> {
        val seen = HashSet<String>()
        return text.lines().map { it.trim() }.filter { it.isNotEmpty() && seen.add(it.lowercase()) }
    }

    fun parseReplacements(text: String): List<TermReplacement> {
        val seen = HashSet<String>()
        return text.lines().mapNotNull { line ->
            val parts = separator.split(line.trim(), limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val spoken = parts[0].trim()
            val written = parts[1].trim()
            if (spoken.isEmpty() || written.isEmpty() || !seen.add(spoken.lowercase())) null
            else TermReplacement(spoken, written)
        }
    }
}
