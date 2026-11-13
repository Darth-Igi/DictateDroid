package io.github.darthigi.dictatedroid.text

import java.util.regex.Pattern
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RegexesTest {
    /* Android throws for UNICODE_CHARACTER_CLASS (0.1.0 crashed on it after every dictation). */
    @Test
    fun flagIsDroppedWhereTheRuntimeRejectsIt() {
        assertEquals(0, unicodeClassFlag { _, _ -> throw IllegalArgumentException("Unsupported flags: 256") })
        assertEquals(0, unicodeClassFlag { _, _ -> throw UnsupportedOperationException() })
        assertEquals(Pattern.UNICODE_CHARACTER_CLASS, unicodeClassFlag { _, _ -> })
    }

    /* Whatever the runtime, word boundaries and classes must know umlauts. */
    @Test
    fun wordBoundariesAndClassesAreUnicodeAware() {
        assertEquals(listOf("Grüße", "Öl", "straße"), icu("""\b\w+\b""").findAll("Grüße, Öl; straße").map { it.value }.toList())
        assertTrue(icu("""^\s$""").matches(" "))
        assertTrue(icu("ÄRGER", ignoreCase = true).matches("ärger"))
    }
}
