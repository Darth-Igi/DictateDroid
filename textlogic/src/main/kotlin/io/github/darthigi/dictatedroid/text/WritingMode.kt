/*
 * WritingMode.kt
 * The four modes of the keyboard and how a rewrite request for the language model is put
 * together from the Blitztext building blocks (ModePrompts, RewriteGuard, SwissSpelling).
 */
package io.github.darthigi.dictatedroid.text

enum class WritingMode(val rawValue: String) {
    /** Word for word: no language model. */
    VERBATIM("verbatim"),

    /** Clean written text. */
    CLEAN("clean"),

    /** Frustrated speech to a calm, effective message. */
    CALM("calm"),

    /** Text with fitting emojis. */
    EMOJI("emoji");

    val usesLanguageModel: Boolean get() = this != VERBATIM

    companion object {
        fun fromRawValue(rawValue: String?): WritingMode = entries.firstOrNull { it.rawValue == rawValue } ?: VERBATIM
    }
}

/** What goes to the language model: the instruction (system) and the framed transcript (user). */
data class RewriteRequest(val system: String, val user: String)

object Rewrite {
    /**
     * Builds the request for a mode. The instruction is the mode's prompt, the rules for
     * reading spoken input and the framing rule; with Swiss spelling its rules are added.
     * Returns null for [WritingMode.VERBATIM], which needs no model.
     */
    fun request(
        mode: WritingMode,
        transcript: String,
        protectedTerms: List<String> = emptyList(),
        tone: TextTone = TextTone.NEUTRAL,
        emojiDensity: EmojiDensity = EmojiDensity.MITTEL,
        swissSpelling: Boolean = false,
    ): RewriteRequest? {
        val modeInstruction = when (mode) {
            WritingMode.VERBATIM -> return null
            WritingMode.CLEAN -> ModePrompts.textImprovement(TextImprovementSettings(customTerms = protectedTerms, tone = tone))
            WritingMode.CALM -> ModePrompts.dampfAblassen(DampfAblassenSettings()) + ModePrompts.customTermsInstruction(protectedTerms)
            WritingMode.EMOJI -> ModePrompts.emoji(EmojiTextSettings(emojiDensity)) + ModePrompts.customTermsInstruction(protectedTerms)
        }
        val instruction = modeInstruction + "\n\n" + ModePrompts.spokenTranscriptRules + "\n\n" + RewriteGuard.framingRule
        return RewriteRequest(
            system = SwissSpelling.addingRules(instruction, swissSpelling),
            user = RewriteGuard.framed(transcript),
        )
    }

    /**
     * What to insert for a model answer: the cleaned answer, or [fallback] (the word-for-word
     * text) with the reason when the answer is no edit. A dictation is never lost.
     */
    fun result(output: String?, transcript: String, fallback: String, swissSpelling: Boolean = false): RewriteResult {
        if (output == null) return RewriteResult(fallback, RewriteGuard.Problem.EMPTY)
        val text = RewriteGuard.unwrapped(output)
        val problem = RewriteGuard.problem(text, transcript)
        if (problem != null) return RewriteResult(fallback, problem)
        return RewriteResult(if (swissSpelling) SwissSpelling.apply(text) else text, null)
    }
}

/** [problem] is null when [text] is the model's edit; otherwise [text] is the fallback. */
data class RewriteResult(val text: String, val problem: RewriteGuard.Problem?)
