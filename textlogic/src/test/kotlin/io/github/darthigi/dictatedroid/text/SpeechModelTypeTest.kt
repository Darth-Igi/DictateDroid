package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpeechModelTypeTest {

    private fun header(vararg words: Int): ByteArray {
        val bytes = ByteArray(words.size * 4)
        words.forEachIndexed { i, w ->
            for (b in 0 until 4) bytes[i * 4 + b] = (w ushr (8 * b)).toByte()
        }
        return bytes
    }

    // The first words of real files (ggml-small-q5_1.bin, ggml-parakeet-tdt-0.6b-v3-q4_k.bin)
    // and of whisper.cpp's test models (for-tests-ggml-tiny.bin, for-tests-ggml-parakeet-tdt.bin)

    @Test
    fun whisperSmall() {
        assertEquals(SpeechEngine.WHISPER, SpeechModelType.detect(header(0x67676d6c, 51865, 1500, 768, 12, 12, 448)))
    }

    @Test
    fun whisperTestModel() {
        assertEquals(SpeechEngine.WHISPER, SpeechModelType.detect(header(0x67676d6c, 51865, 1500, 384, 6, 4, 448)))
    }

    @Test
    fun parakeet() {
        assertEquals(SpeechEngine.PARAKEET, SpeechModelType.detect(header(0x67676d6c, 8192, 5000, 1024, 8, 24, 128)))
    }

    @Test
    fun parakeetTestModel() {
        assertEquals(SpeechEngine.PARAKEET, SpeechModelType.detect(header(0x67676d6c, 10, 3200, 8, 2, 1, 16)))
    }

    @Test
    fun notAModel() {
        // a GGUF language model ("GGUF", version 3) and a text file
        assertNull(SpeechModelType.detect(header(0x46554747, 3, 0, 0, 0, 0, 0)))
        assertNull(SpeechModelType.detect("Hallo, das ist kein Modell.".toByteArray() + ByteArray(4)))
    }

    @Test
    fun tooShort() {
        assertNull(SpeechModelType.detect(header(0x67676d6c, 51865)))
    }
}
