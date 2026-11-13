// Blitztext has no tests for InsertionFitter; these follow its doc comments and rules.
package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals

class InsertionFitterTest {
    private fun fit(text: String, before: String = "", after: String = "") = InsertionFitter.fit(text, before, after)

    @Test
    fun emptyFieldKeepsTheDictation() {
        assertEquals("Hallo zusammen.", fit("Hallo zusammen."))
        assertEquals("Hallo zusammen.", fit("  hallo zusammen. "))
    }

    @Test
    fun spaceWhereWordsWouldTouch() {
        assertEquals(" Morgen geht es los.", fit("Morgen geht es los.", before = "Das ist gut."))
        assertEquals("Morgen geht es los.", fit("Morgen geht es los.", before = "Das ist gut. "))
        assertEquals("Morgen geht es los.", fit("Morgen geht es los.", before = "Das ist gut.\n"))
    }

    @Test
    fun capitalAtASentenceStart() {
        assertEquals(" Morgen geht es los.", fit("morgen geht es los.", before = "Fertig!"))
        assertEquals("Morgen geht es los.", fit("morgen geht es los.", before = "Erste Zeile\n"))
        assertEquals(" Und weiter.", fit("und weiter.", before = "Moment…"))
    }

    @Test
    fun functionWordsGoLowercaseMidSentence() {
        assertEquals(" und dann nach Hause", fit("Und dann nach Hause", before = "Ich gehe heim"))
        assertEquals(" aber nicht heute.", fit("Aber nicht heute.", before = "Gerne,"))
        // nouns, "Sie" and "Ihr" keep their capital
        assertEquals(" Haus und Hof", fit("Haus und Hof", before = "Ich verkaufe"))
        assertEquals(" Sie kommen morgen", fit("Sie kommen morgen", before = "Ich glaube,"))
        assertEquals(" Ihr Angebot passt", fit("Ihr Angebot passt", before = "Danke,"))
        // only a plain capitalised word is touched
        assertEquals(" UND so", fit("UND so", before = "Ja"))
    }

    @Test
    fun noSpaceAfterOpeningMarksOrBeforeClosingOnes() {
        assertEquals("Hallo", fit("Hallo", before = "Er sagte („"))
        assertEquals("beispiel", fit("beispiel", before = "name@"))
        assertEquals(", und dann", fit(", und dann", before = "Erst das"))
        assertEquals("Hallo", fit("Hallo", before = "Er sagte \""))
        assertEquals(" Hallo", fit("Hallo", before = "Er sagte \"ja\""))
    }

    @Test
    fun dashesAndSlashes() {
        // a dash standing alone wants a space, a hyphen at a word joins
        assertEquals(" und mehr", fit("und mehr", before = "gut -"))
        assertEquals("Mail", fit("Mail", before = "E-"))
        assertEquals("oder", fit("oder", before = "und/"))
    }

    @Test
    fun periodGoesWhereTheSentenceContinues() {
        assertEquals("Wir kommen morgen ", fit("Wir kommen morgen.", after = "und bringen Kuchen mit."))
        assertEquals(" morgen", fit("morgen.", before = "Wir kommen", after = ", wenn es passt."))
        assertEquals("Das war es", fit("Das war es.", after = "."))
        // abbreviations keep their period
        assertEquals("Äpfel, Birnen usw. ", fit("Äpfel, Birnen usw.", after = "kaufen wir."))
        // a capital after the cursor starts a new sentence: the period stays
        assertEquals("Wir kommen morgen. ", fit("Wir kommen morgen.", after = "Danach sehen wir weiter."))
    }

    @Test
    fun spaceBeforeFollowingText() {
        assertEquals("Hallo ", fit("Hallo", after = "Welt"))
        assertEquals("Hallo", fit("Hallo", after = " Welt"))
        assertEquals("Hallo", fit("Hallo", after = "!"))
        assertEquals("Seite ", fit("Seite", after = "12"))
    }

    @Test
    fun blankDictationIsReturnedAsIs() {
        assertEquals("  ", fit("  ", before = "Text"))
    }
}
