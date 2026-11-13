// Ported from Blitztext (BlitztextMac/Tests/SpokenEmailAddressTests.swift), MIT License.
package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals

class SpokenEmailAddressTest {

    @Test
    fun spokenAtBeforeWrittenDomain() {
        assertEquals("Das ist ein test@outlook.com", SpokenEmailAddress.format("Das ist ein Test at outlook.com"))
    }

    @Test
    fun spokenDots() {
        assertEquals("Schreib an max.meier@firma.de bitte", SpokenEmailAddress.format("Schreib an max punkt meier at firma punkt de bitte"))
        assertEquals("info@blackboat.com", SpokenEmailAddress.format("info ät blackboat dot com"))
    }

    @Test
    fun writtenAtSignWithSpaces() {
        assertEquals("an paul@blackboat.com", SpokenEmailAddress.format("an paul @ blackboat.com"))
    }

    @Test
    fun keepsSentenceEndOutsideTheAddress() {
        assertEquals("Danke. test@outlook.com.", SpokenEmailAddress.format("Danke. test at outlook.com."))
    }

    @Test
    fun recognizerSpaceAfterTheDot() {
        assertEquals("test@outlook.com", SpokenEmailAddress.format("test at outlook. com"))
    }

    @Test
    fun leavesOrdinaryAtAlone() {
        val sentences = listOf(
            "Wir treffen uns at home und dann geht's los.",
            "Look at this, it is great.",
            "Die Domain heißt outlook punkt com.",
        )
        for (sentence in sentences) {
            assertEquals(sentence, SpokenEmailAddress.format(sentence))
        }
    }

    @Test
    fun sentenceEndIsNoDot() {
        val sentences = listOf(
            "Look at this. It is great.",
            "Look at me. No way, I said.",
            "Er war at home. De facto blieb er da.",
        )
        for (sentence in sentences) {
            assertEquals(sentence, SpokenEmailAddress.format(sentence))
        }
        // At the very end a capital top-level domain still counts.
        assertEquals("test@outlook.com.", SpokenEmailAddress.format("Test at outlook. Com."))
    }

    @Test
    fun englishAtBeforeAWebsite() {
        val sentences = listOf(
            "Find us at blackboat.com",
            "It is available at apple.com.",
            "More info at blackboat.com",
            "You can reach me at paul at blackboat dot com",
        )
        for (sentence in sentences) {
            assertEquals(sentence, SpokenEmailAddress.format(sentence))
        }
        // A written @ is an address in every language.
        assertEquals("Write to paul@blackboat.com", SpokenEmailAddress.format("Write to paul @ blackboat.com"))
    }

    @Test
    fun punktAsNoun() {
        assertEquals("Wichtiger Punkt info@firma.de", SpokenEmailAddress.format("Wichtiger Punkt info at firma punkt de"))
        assertEquals("Der letzte Punkt info@firma.de", SpokenEmailAddress.format("Der letzte Punkt info at firma punkt de"))
        assertEquals("paul.stegmann@blackboat.com", SpokenEmailAddress.format("Paul Punkt Stegmann at Blackboat Punkt com"))
    }

    @Test
    fun onlyAnAddress() {
        assertEquals("test@outlook.com", SpokenEmailAddress.format("Test at outlook.com"))
        assertEquals("paul@blackboat.com", SpokenEmailAddress.format("Paul at blackboat.com"))
    }

    @Test
    fun twoAddresses() {
        assertEquals("a@b.de und c@d.com", SpokenEmailAddress.format("a at b punkt de und c at d punkt com"))
    }
}
