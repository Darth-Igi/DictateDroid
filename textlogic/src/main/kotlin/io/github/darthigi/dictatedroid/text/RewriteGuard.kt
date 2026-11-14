/*
 * RewriteGuard.kt
 * Ported from Blitztext (BlitztextShared/AI/RewriteGuard.swift)
 * Copyright (c) 2026 Blitztext contributors — MIT License, see licenses/BLITZTEXT-LICENSE
 */
package io.github.darthigi.dictatedroid.text

/**
 * Frames and checks the AI step of the built-in modes, which edit what was said and never
 * answer it. With the bare transcript as the prompt, a small on-device model answers
 * dictated requests or declines them (a dictated „mach dich schlau über …“ came back as a
 * refusal). The check is narrow on purpose: it rejects what is clearly no edit, never a
 * free rewording.
 */
object RewriteGuard {
    const val start: String = "⟦TEXT⟧"
    const val end: String = "⟦/TEXT⟧"

    /** Added to the instruction of a built-in mode. */
    const val framingRule: String =
        "Der zu bearbeitende Text steht in der Nachricht zwischen den Zeilen $start und $end. Gib nur den bearbeiteten Text zurück, ohne diese Markierungen."

    /** The prompt for a built-in mode: the transcript as material, not as a message. */
    fun framed(transcript: String): String =
        "Bearbeite diesen diktierten Text:\n$start\n${withoutMarkerCharacters(transcript)}\n$end"

    enum class Problem(val message: String) {
        EMPTY("Die KI hat keinen Text zurückgegeben."),
        ECHOED_MARKERS("Die KI hat den Text nicht sauber bearbeitet."),
        REFUSAL("Die KI hat auf das Diktat geantwortet, statt es zu bearbeiten."),
    }

    /** The result without the frame, when the model wrapped all of it in our markers. */
    fun unwrapped(output: String): String {
        var text = output.trim()
        if (text.startsWith(start) && text.endsWith(end) && text.length >= start.length + end.length) {
            text = text.substring(start.length, text.length - end.length).trim()
        }
        return text
    }

    /** Why [output] is no edit of [source], or null when it is one. */
    fun problem(output: String, source: String): Problem? {
        val text = output.trim()
        if (text.isEmpty()) return Problem.EMPTY
        // The markers never come from the transcript (`framed` drops them), so any left
        // over are the model's.
        if (text.contains("⟦") || text.contains("⟧")) return Problem.ECHOED_MARKERS
        // A refusal counts only when the speaker did not say one: „ich kann dir dabei
        // leider nicht helfen“ is a fine thing to dictate.
        if (containsRefusal(text) && !containsRefusal(source)) return Problem.REFUSAL
        return null
    }

    /* Phrases of an assistant declining, German and English. Specific on purpose: a plain
       „ich kann nicht …“ is ordinary dictated text. */
    private val refusalPatterns: List<Regex> = listOf(
        """\bich kann (dir|dich|ihnen|euch)\b[^.!?\n]{0,40}?\bnicht\b[^.!?\n]{0,40}?\b(helfen|unterstützen|behilflich|weiterhelfen|beantworten)""",
        """\bkann ich (dir|dich|ihnen|euch)\b[^.!?\n]{0,40}?\bnicht\b[^.!?\n]{0,40}?\b(helfen|unterstützen|behilflich|weiterhelfen|beantworten)""",
        """\bes tut mir leid,? (aber )?ich (kann|darf)\b""",
        """\bals (ki|künstliche intelligenz|sprachmodell|ki-modell|ki-assistent)\b""",
        """\bich bin (nur )?ein (ki|sprachmodell|ki-modell|ki-assistent)\b""",
        """\bi (can't|cannot|can not|am unable to|'m unable to|am not able to) (help|assist)\b""",
        """\bi'm sorry,? but i (can't|cannot)\b""",
        """\bas an ai\b""",
    ).map { icu(it, ignoreCase = true) }

    fun containsRefusal(text: String): Boolean {
        val normalized = text.replace("’", "'")
        return refusalPatterns.any { it.containsMatchIn(normalized) }
    }

    private fun withoutMarkerCharacters(text: String): String = text.replace("⟦", "").replace("⟧", "")
}
