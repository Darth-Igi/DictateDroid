/*
 * WritingMode.kt
 * The modes of the keyboard and how a rewrite request for the language model is put
 * together from the Blitztext building blocks (ModePrompts, RewriteGuard, SwissSpelling).
 */
package io.github.darthigi.dictatedroid.text

enum class WritingMode(val rawValue: String) {
    /** Word for word: no language model. */
    VERBATIM("verbatim"),

    /** Clean written text. */
    CLEAN("clean"),

    /** Frustrated speech to a calm, effective message addressing the recipients with "Sie". */
    CALM("calm"),

    /** The same addressing them with "du", in a lighter tone. */
    CALM_INFORMAL("calm_du"),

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
            WritingMode.CLEAN -> ModePrompts.textImprovement(TextImprovementSettings(customTerms = protectedTerms, tone = tone)) + "\n\n" + ModePrompts.cleanFillerRule
            WritingMode.CALM, WritingMode.CALM_INFORMAL -> ModePrompts.dampfAblassen(DampfAblassenSettings()) + ModePrompts.customTermsInstruction(protectedTerms)
            WritingMode.EMOJI -> ModePrompts.emoji(EmojiTextSettings(emojiDensity)) + ModePrompts.customTermsInstruction(protectedTerms)
        }
        val spokenRules: String = when (mode) {
            WritingMode.CALM -> ModePrompts.spokenTranscriptRules(ModePrompts.formalAddressRule)
            WritingMode.CALM_INFORMAL -> ModePrompts.spokenTranscriptRules(ModePrompts.informalAddressRule)
            else -> ModePrompts.spokenTranscriptRules
        }
        val instruction = modeInstruction + "\n\n" + spokenRules + "\n\n" + RewriteGuard.framingRule
        return RewriteRequest(
            system = SwissSpelling.addingRules(instruction, swissSpelling),
            user = RewriteGuard.framed(transcript),
        )
    }

    /**
     * What to insert for a model answer: the cleaned answer, or [fallback] (the word-for-word
     * text) with the reason when the answer is no edit. A dictation is never lost.
     *
     * @param ended false when the model ran into the token limit instead of ending its answer
     */
    fun result(
        output: String?,
        transcript: String,
        fallback: String,
        swissSpelling: Boolean = false,
        ended: Boolean = true,
        languageGuesser: LanguageGuesser = LanguageGuesser.default,
    ): RewriteResult {
        if (output == null) return RewriteResult(fallback, RewriteProblem.EMPTY)
        val text = RewriteGuard.unwrapped(output)
        val problem = when (RewriteGuard.problem(text, transcript)) {
            RewriteGuard.Problem.EMPTY -> RewriteProblem.EMPTY
            RewriteGuard.Problem.ECHOED_MARKERS -> RewriteProblem.ECHOED_MARKERS
            RewriteGuard.Problem.REFUSAL -> RewriteProblem.REFUSAL
            null -> OutputSanity.problem(text, transcript, ended, languageGuesser)
        }
        if (problem != null) return RewriteResult(fallback, problem)
        return RewriteResult(if (swissSpelling) SwissSpelling.apply(text) else text, null)
    }
}

/** Why a model answer is not used. The first three come from Blitztext's RewriteGuard. */
enum class RewriteProblem {
    EMPTY,
    ECHOED_MARKERS,
    REFUSAL,

    /** The model ran into the token limit without ending its answer. */
    CUT_OFF,

    /** The answer is out of all proportion to what was dictated. */
    TOO_LONG,

    /** The answer does not read as German or English text at all. */
    NOT_LANGUAGE,

    /** The answer contains a placeholder to fill in ("[Name des Empfängers]") that was not dictated. */
    PLACEHOLDER,
}

/**
 * Checks beyond Blitztext's RewriteGuard, which only looks for refusals. A model that
 * computes wrongly produces a stream of random word fragments until the token limit; in
 * version 0.2.1 that happened on a real phone, and RewriteGuard let it pass. These checks
 * are deliberately coarse: they reject what cannot be an edit, never a free rewording.
 */
object OutputSanity {
    /** An edit may grow (the calm message adds courtesy), but not beyond this. */
    private const val MAX_LENGTH_FACTOR = 3
    private const val MAX_LENGTH_EXTRA = 200

    /** Below this share of common German or English words a longer answer is no language. */
    private const val MINIMUM_KNOWN_WORD_SHARE = 0.28
    private const val MINIMUM_WORDS_TO_JUDGE = 12

    fun problem(output: String, transcript: String, ended: Boolean, languageGuesser: LanguageGuesser = LanguageGuesser.default): RewriteProblem? {
        if (!ended) return RewriteProblem.CUT_OFF
        val outputLength = output.codePointCount(0, output.length)
        val transcriptLength = transcript.codePointCount(0, transcript.length)
        if (outputLength > MAX_LENGTH_FACTOR * transcriptLength + MAX_LENGTH_EXTRA) return RewriteProblem.TOO_LONG
        val scores = languageGuesser.scores(output)
        if (scores.words >= MINIMUM_WORDS_TO_JUDGE && scores.german + scores.english < MINIMUM_KNOWN_WORD_SHARE) {
            return RewriteProblem.NOT_LANGUAGE
        }
        // a form to fill in is no message: "Sehr geehrte/r Herr/Frau [Name des Empfängers]" (Gemma 3 4B, calm with "Sie")
        val placeholders = placeholder.findAll(output).map { it.value }.filter { !transcript.contains(it) }
        if (placeholders.any()) return RewriteProblem.PLACEHOLDER
        return null
    }

    private val placeholder = Regex("""\[[^\[\]\n]{2,60}\]""")
}

/** [problem] is null when [text] is the model's edit; otherwise [text] is the fallback. */
data class RewriteResult(val text: String, val problem: RewriteProblem?)
