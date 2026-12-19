package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals

class GgufHeaderTest {

    private fun kind(text: String) = GgufHeader.classify(text.toByteArray(Charsets.ISO_8859_1))

    @Test
    fun aLanguageModelIsAccepted() {
        assertEquals(GgufHeader.Kind.GGUF, kind("GGUF\u0003\u0000\u0000\u0000\u0000\u0000"))
    }

    @Test
    fun aSavedWebPageIsNamed() {
        assertEquals(GgufHeader.Kind.WEB_PAGE, kind("<!DOCTYPE html><h"))
        assertEquals(GgufHeader.Kind.WEB_PAGE, kind("\n  <html lang=\"en\""))
        assertEquals(GgufHeader.Kind.WEB_PAGE, kind("\u00EF\u00BB\u00BF<html>"))
    }

    @Test
    fun aSpeechModelIsNamed() {
        assertEquals(GgufHeader.Kind.SPEECH_MODEL, kind("lmgg\u0000\u0000\u0000\u0000"))
        assertEquals(GgufHeader.Kind.SPEECH_MODEL, kind("ggml\u0000\u0000\u0000\u0000"))
    }

    @Test
    fun anythingElseIsOther() {
        assertEquals(GgufHeader.Kind.OTHER, kind(""))
        assertEquals(GgufHeader.Kind.OTHER, kind("GG"))
        assertEquals(GgufHeader.Kind.OTHER, kind("PK\u0003\u0004zip"))
    }
}
