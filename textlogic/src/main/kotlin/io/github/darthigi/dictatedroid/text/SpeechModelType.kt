/*
 * SpeechModelType.kt
 * Tells a Whisper model file from a Parakeet model file by its first bytes.
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

package io.github.darthigi.dictatedroid.text


/* The speech recognition engines DictateDroid can run */
enum class SpeechEngine(val label: String) {
    WHISPER("Whisper"),
    PARAKEET("Parakeet")
}


/*
 * SpeechModelType object
 * Both whisper.cpp formats start with the magic "ggml" (0x67676d6c, little-endian) followed by
 * 32-bit hyperparameters. Whisper's header is n_vocab, n_audio_ctx, n_audio_state, n_audio_head,
 * n_audio_layer, n_text_ctx, …; every Whisper model has an audio context of 1500 positions
 * (30 seconds) and a text context of 448 tokens. Parakeet's header is n_vocab, n_audio_ctx,
 * n_audio_state, n_audio_head, n_audio_layer, n_mels, … — no text context. So a "ggml" file
 * with Whisper's two fixed sizes is Whisper, any other "ggml" file is tried as Parakeet.
 */
object SpeechModelType {

    /* Bytes of the header [detect] looks at */
    const val HEADER_BYTES: Int = 28

    private const val MAGIC: Int = 0x67676d6c
    private const val WHISPER_AUDIO_CTX: Int = 1500
    private const val WHISPER_TEXT_CTX: Int = 448

    /** @return the engine for a model file starting with [header], or null for no model of either kind */
    fun detect(header: ByteArray): SpeechEngine? {
        if (header.size < HEADER_BYTES) return null
        if (int32(header, 0) != MAGIC) return null
        return if (int32(header, 8) == WHISPER_AUDIO_CTX && int32(header, 24) == WHISPER_TEXT_CTX) {
            SpeechEngine.WHISPER
        } else {
            SpeechEngine.PARAKEET
        }
    }

    private fun int32(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xff) or
            ((bytes[offset + 1].toInt() and 0xff) shl 8) or
            ((bytes[offset + 2].toInt() and 0xff) shl 16) or
            ((bytes[offset + 3].toInt() and 0xff) shl 24)
}
