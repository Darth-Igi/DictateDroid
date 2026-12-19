package io.github.darthigi.dictatedroid.text

/**
 * Tells from the first bytes of a picked file whether it is a language model (GGUF) — and if not, what it
 * is instead, so the settings can say why a file is refused: a saved web page instead of the download,
 * the speech model picked in the wrong place, or something else entirely.
 */
object GgufHeader {

    enum class Kind { GGUF, WEB_PAGE, SPEECH_MODEL, OTHER }

    /** How many bytes [classify] wants to see */
    const val LENGTH: Int = 16

    fun classify(head: ByteArray): Kind {
        if (head.size >= 4 && magic(head) == "GGUF") return Kind.GGUF
        // whisper.cpp and Parakeet files start with "ggml" (stored as "lmgg" by older tools), old llama files with "ggjt"
        if (head.size >= 4 && magic(head) in setOf("ggml", "lmgg", "ggjt", "tjgg")) return Kind.SPEECH_MODEL
        val text: String = String(head, Charsets.ISO_8859_1).trimStart('\uFEFF', '\u00EF', '\u00BB', '\u00BF', ' ', '\t', '\r', '\n')
        if (text.startsWith("<")) return Kind.WEB_PAGE
        return Kind.OTHER
    }

    private fun magic(head: ByteArray): String = String(head, 0, 4, Charsets.ISO_8859_1)
}
