// Ported from Blitztext (BlitztextMac/Tests/TranscriptParagraphServiceTests.swift), MIT License.
package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals

class TranscriptParagraphServiceTest {
    private val sentences = listOf(
        "Heute schreiben wir einen Brief.",
        "Dieser Brief enthält wichtige Informationen.",
        "Wir schicken ihn morgen weiter.",
        "Die Antwort erwarten wir nächste Woche.",
        "Danach planen wir die nächsten Schritte.",
    )

    private val firstFour = sentences.take(4).joinToString(" ")
    private val input = sentences.joinToString(" ")
    private val expected = firstFour + "\n\n" + sentences[4]

    private fun format(text: String): String = TranscriptParagraphService.format(text, language = "de")

    @Test
    fun breaksAfterFourSubstantialSentences() {
        assertEquals(expected, format(input))
        assertEquals(firstFour, format(firstFour))
    }

    @Test
    fun interjectionsDoNotCount() {
        assertEquals("Ja. OK. Nein. Gut. $expected", format("Ja. OK. Nein. Gut. $input"))
    }

    @Test
    fun wordCapEndsAtSentenceBoundaryOnly() {
        val longSentence = List(46) { "Wort" }.joinToString(" ") + "."
        assertEquals("$longSentence\n\nDanach folgt mehr Text.", format("$longSentence Danach folgt mehr Text."))
        assertEquals(longSentence, format(longSentence))
    }

    @Test
    fun leavesShortAndEmptyTextAlone() {
        assertEquals("Hallo 👋, das ist ein Test!", format("Hallo 👋, das ist ein Test!"))
        assertEquals("", TranscriptParagraphService.format(""))
        assertEquals("   \n", TranscriptParagraphService.format("   \n"))
    }

    @Test
    fun keepsExistingParagraphsAndIsIdempotent() {
        val existing = sentences.take(2).joinToString(" ") + "\r\n \r\n" + sentences.takeLast(3).joinToString(" ")
        assertEquals(existing, format(existing))
        assertEquals(expected, format(expected))
    }

    @Test
    fun germanAbbreviation() {
        val abbreviated = (listOf("Dr. Müller schreibt heute einen Brief.") + sentences.take(3)).joinToString(" ")
        assertEquals(abbreviated + "\n\n" + sentences[4], format(abbreviated + " " + sentences[4]))
    }

    @Test
    fun preservesWordsAndPunctuation() {
        val large = List(100) { input }.joinToString(" ")
        assertEquals(large.filter { !it.isWhitespace() }, format(large).filter { !it.isWhitespace() })
    }

    // --- Added for the rule-based sentence splitter that replaces NLTokenizer ---

    @Test
    fun splitterKeepsAbbreviationsInitialsAndOrdinalsTogether() {
        fun split(text: String) = SentenceSplitter.sentences(text).map { text.substring(it.first, it.last + 1).trim() }
        assertEquals(listOf("Dr. Müller kommt z. B. am 3. Mai.", "Dann geht es los!"), split("Dr. Müller kommt z. B. am 3. Mai. Dann geht es los!"))
        assertEquals(listOf("Er sagte „Hallo.“", "Dann ging er."), split("Er sagte „Hallo.“ Dann ging er."))
        assertEquals(listOf("Version 2.5 läuft.", "Gut so?", "Ja."), split("Version 2.5 läuft. Gut so? Ja."))
        assertEquals(listOf("Erste Zeile", "Zweite Zeile"), split("Erste Zeile\nZweite Zeile"))
    }
}
