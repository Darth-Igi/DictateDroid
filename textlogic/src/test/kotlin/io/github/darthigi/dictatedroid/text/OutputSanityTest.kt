package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OutputSanityTest {
    private val spoken = "Also ich wollte nur kurz Bescheid sagen, dass ich morgen so gegen zehn im Büro bin, und dann können wir ja das mit dem Angebot besprechen."

    /* What Gemma 3 4B produced on a Pixel 8 Pro in the trial run of 0.2.1 (shortened). RewriteGuard
       let it pass; it would have been inserted into the text field. */
    private val garbage = "June international is assessment principles.owwork'sis assessment euro style lowercase spellingrein a " +
        "signalacheoutsMore drives levelsWhen objects, damagesœ rights styleflways> positives aad I'll. cloudWW.\n" +
        "DW,assignment contents Tut TNTheeqpν లెes-A is spelling SirWack সির HQ aasHH Pillars (Triple a are whoOnline genocide " +
        "edoveränä drivesList predicatesBandGuothguardFieldExpected carpenter knock stripeencodingMe,assignment " +
        "studentguardwardsitiéSpoublečekguardguard testsexcludeexpertform guardѲackgentank guardpos carpets guardloss " +
        "nothingectinWort residual nothingDirective knockingansatsformTacouincways decommissioningpermwaderlingTeghtersguardity " +
        "twentyaccidentPoslopvic exhaust weakenExpert western signsCorruption uetherism guardPosna assignments signals"

    @Test
    fun theGarbageFromTheTrialRunIsRejectedThreeTimesOver() {
        // it ran into the token limit ...
        assertEquals(RewriteProblem.CUT_OFF, OutputSanity.problem(garbage, spoken, ended = false))
        // ... is far too long for the sentence ...
        assertEquals(RewriteProblem.TOO_LONG, OutputSanity.problem(garbage, spoken, ended = true))
        // ... and, cut to a plausible length, still is no language
        assertEquals(RewriteProblem.NOT_LANGUAGE, OutputSanity.problem(garbage.take(400), spoken, ended = true))
        assertEquals(RewriteResult(spoken, RewriteProblem.CUT_OFF), Rewrite.result(garbage, spoken, fallback = spoken, ended = false))
    }

    @Test
    fun realEditsPass() {
        assertNull(OutputSanity.problem("Also, ich wollte nur kurz Bescheid sagen, dass ich morgen so gegen zehn im Büro bin und dann können wir das mit dem Angebot besprechen.", spoken, ended = true))
        // the calm message rewrites freely and grows
        val angry = "Der Handwerker war wieder nicht da. Ich hab mir extra den Vormittag freigenommen. Unfassbar."
        val calm = "Ich bin wirklich enttäuscht, dass der Handwerker erneut nicht wie vereinbart erschienen ist. Ich habe mir dafür extra meinen Vormittag genommen. Könnten Sie bitte umgehend prüfen, ob der Termin noch korrekt ist und eventuell einen neuen Termin anbieten?"
        assertNull(OutputSanity.problem(calm, angry, ended = true))
        // emojis and names are no reason
        assertNull(OutputSanity.problem("Alles Gute zum Geburtstag, Lena! 🎉 Ich hoffe, du hast einen wunderschönen Tag und lässt dich ordentlich feiern! 🥳🎂", "Alles Gute zum Geburtstag, Lena! Ich hoffe, du hast einen wunderschönen Tag und lässt dich ordentlich feiern.", ended = true))
        // English dictation stays English
        assertNull(OutputSanity.problem("Okay, let us meet tomorrow at the office and talk about the offer.", "okay let us meet tomorrow at the office and talk about the offer", ended = true))
    }

    @Test
    fun shortAnswersAreNotJudgedByLanguage() {
        assertNull(OutputSanity.problem("Ja, passt.", "Ja passt.", ended = true))
        assertNull(OutputSanity.problem("HubSpot, n8n, Jamf.", "hubspot n8n jamf", ended = true))
    }
}

class OutputSanityMarginTest {
    /* The threshold sits between the two: real answers of four models in the comparison never
       went below 0.40 (docs/modelltest), the garbage stays well under it. */
    @kotlin.test.Test
    fun garbageScoresFarBelowRealText() {
        val garbage = "June international is assessment principles.owwork'sis assessment euro style lowercase spellingrein a " +
            "signalacheoutsMore drives levelsWhen objects, damagesœ rights styleflways> positives aad I'll. cloudWW. " +
            "DW,assignment contents Tut TNTheeqpν es-A is spelling SirWack HQ aasHH Pillars (Triple a are whoOnline genocide"
        val scores = LanguageGuesser.default.scores(garbage)
        kotlin.test.assertTrue(scores.german + scores.english < 0.22, "garbage scored ${scores.german + scores.english}")
    }
}
