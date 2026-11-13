package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SensitiveFieldAndDictionaryTest {
    // android.text.InputType / EditorInfo values
    private val text = 0x1
    private val number = 0x2
    private val multiLine = 0x20000
    private val capSentences = 0x4000

    @Test
    fun passwordFieldsAreSensitive() {
        assertTrue(SensitiveField.isSensitive(text or 0x80, 0))            // textPassword
        assertTrue(SensitiveField.isSensitive(text or 0x90, 0))            // textVisiblePassword
        assertTrue(SensitiveField.isSensitive(text or 0xe0, 0))            // textWebPassword
        assertTrue(SensitiveField.isSensitive(number or 0x10, 0))          // numberPassword
        assertTrue(SensitiveField.isSensitive(text or 0x80 or multiLine, 0))
    }

    @Test
    fun ordinaryFieldsAreNot() {
        assertFalse(SensitiveField.isSensitive(text, 0))
        assertFalse(SensitiveField.isSensitive(text or multiLine or capSentences, 0))
        assertFalse(SensitiveField.isSensitive(text or 0x20, 0))           // textEmailAddress
        assertFalse(SensitiveField.isSensitive(text or 0xd0, 0))           // textWebEmailAddress
        assertFalse(SensitiveField.isSensitive(number, 0))
        assertFalse(SensitiveField.isSensitive(number or 0x2000, 0))       // numberDecimal
        assertFalse(SensitiveField.isSensitive(0x3, 0))                    // phone
        assertFalse(SensitiveField.isSensitive(0, 0))
    }

    @Test
    fun fieldsThatAskNotToBeLearnedFromAreSensitive() {
        assertTrue(SensitiveField.isSensitive(text, 0x01000000))
        assertFalse(SensitiveField.isSensitive(text, 0x00000006))          // IME_ACTION_DONE
    }

    @Test
    fun termsOnePerLine() {
        assertEquals(listOf("HubSpot", "n8n", "Claude"), DictionaryText.parseTerms("HubSpot\n  n8n \n\nClaude\nhubspot\n"))
        assertEquals(emptyList(), DictionaryText.parseTerms("  \n"))
    }

    @Test
    fun replacementsAsSpokenEqualsWritten() {
        assertEquals(
            listOf(TermReplacement("n acht n", "n8n"), TermReplacement("kai", "KI"), TermReplacement("a", "b = c")),
            DictionaryText.parseReplacements("n acht n = n8n\nkai -> KI\nkaputt\n = leer\nN Acht N = doppelt\na → b = c\n"),
        )
    }

    @Test
    fun parsedDictionaryDrivesTheProcessor() {
        val processor = TranscriptPostProcessor(
            customTerms = DictionaryText.parseTerms("Claude\nHubSpot"),
            replacements = DictionaryText.parseReplacements("n acht n = n8n"),
        )
        assertEquals("Frag Claude nach n8n und HubSpot.", processor.process("Frag Clawd nach n acht n und Hub Spot."))
    }
}
