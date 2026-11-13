// Ported from Blitztext (BlitztextMac/Tests/TranscriptPostProcessorTests.swift), MIT License.
package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.measureTime

class TranscriptPostProcessorTest {
    private val terms = listOf("Blackboat", "HubSpot", "Claude", "Copper", "iPhone", "n8n", "Jamf", "Magnussen")
    private val dictionary = setOf("cloud", "blackbox", "jam")
    private val threshold = TranscriptPostProcessor().correctionThreshold

    private fun processor(correct: Boolean = true, removeFillers: Boolean = true) = TranscriptPostProcessor(
        customTerms = terms,
        correctCustomTerms = correct,
        removeFillerWords = removeFillers,
        language = "de",
        isDictionaryWord = { it.lowercase() in dictionary },
    )

    private fun process(text: String): String = processor().process(text)

    // --- Automatic language ---

    @Test
    fun automaticLanguageResolvesGermanForTimesAndFillers() {
        val p = processor().copy(language = TranscriptPostProcessor.automaticLanguage)
        // German dictation: "16 Uhr 45" becomes a time, the German filler "ähm" goes.
        assertEquals("Der Slot ist von 16:45 bis 17:05 Uhr.", p.process("Der Slot ist ähm von 16 Uhr 45 bis 17 Uhr 5."))
    }

    @Test
    fun automaticLanguageKeepsEnglishUntouchedByGermanSteps() {
        val p = processor().copy(language = TranscriptPostProcessor.automaticLanguage)
        // English dictation: the English filler "um" goes, which the German setting keeps.
        assertEquals("Okay let us meet tomorrow at the office.", p.process("Okay um let us meet tomorrow at the office."))
        assertEquals("Okay um let us meet tomorrow at the office.", process("Okay um let us meet tomorrow at the office."))
    }

    @Test
    fun resolvedLanguagePassesSettingsThrough() {
        assertEquals("de", TranscriptPostProcessor.resolvedLanguage("de", "hello world"))
        assertEquals("de", TranscriptPostProcessor.resolvedLanguage("auto", "Wir treffen uns morgen im Büro."))
        assertEquals("en", TranscriptPostProcessor.resolvedLanguage("auto", "Let us meet tomorrow at the office."))
        assertEquals("de", TranscriptPostProcessor.resolvedLanguage("auto", "ok"))
        // Other languages have no rules of their own and count as German.
        assertEquals("de", TranscriptPostProcessor.resolvedLanguage("auto", "Nous nous voyons demain au bureau."))
    }

    // --- Custom terms ---

    @Test
    fun mergesMultiWordArtifacts() {
        assertEquals("Die Kontakte liegen in HubSpot.", process("Die Kontakte liegen in Hub Spot."))
        assertEquals("Das ist Blackboat.", process("Das ist Black Boat."))
        assertEquals("Prüf n8n bitte.", process("Prüf n 8 n bitte."))
    }

    @Test
    fun doesNotMergeAcrossPunctuation() {
        assertEquals("Erst Black, dann Boat.", process("Erst Black, dann Boat."))
        assertEquals("Das war Black. Boat kommt später.", process("Das war Black. Boat kommt später."))
    }

    @Test
    fun fixesMisheardSingleWords() {
        assertEquals("Frag mal Claude.", process("Frag mal Clawd."))
        assertEquals("Copper ist offen", process("Kopper ist offen"))
        assertEquals("Magnussen kommt", process("Magnusen kommt"))
    }

    @Test
    fun keepsRealDictionaryWords() {
        assertEquals("Das liegt in der Cloud.", process("Das liegt in der Cloud."))
        assertEquals("Die Blackbox bleibt.", process("Die Blackbox bleibt."))
    }

    @Test
    fun usesConfiguredSpelling() {
        assertEquals("Schick das ans iPhone.", process("Schick das ans iphone."))
        assertEquals("Blackboat rockt", process("blackboat rockt"))
    }

    @Test
    fun correctionCanBeDisabled() {
        assertEquals("Frag mal Clawd.", processor(correct = false).process("Frag mal Clawd."))
    }

    @Test
    fun leavesTextWithoutMatchesUntouched() {
        val text = "Zeile eins\nZeile zwei"
        assertEquals(text, process(text))
    }

    @Test
    fun matchesSpokenDigitsInTerms() {
        assertEquals("Den Workflow baue ich in n8n.", process("Den Workflow baue ich in n acht n."))
        assertEquals("Läuft das in n8n?", process("Läuft das in N Acht N?"))
        assertEquals("Ich nehme n8n dafür.", process("Ich nehme n eight n dafür."))
    }

    @Test
    fun keepsShortAndCommonWords() {
        assertEquals("Ja, das passt.", process("Ja, das passt."))
        assertEquals("Wir sehen uns am Montag.", process("Wir sehen uns am Montag."))
        assertEquals("Mach bitte eine Kopie davon.", process("Mach bitte eine Kopie davon."))
        assertEquals("Der Jam gestern war gut.", process("Der Jam gestern war gut."))
        assertEquals("Die Koffer sind gepackt.", process("Die Koffer sind gepackt."))
        assertEquals("Ist das Klo da hinten?", process("Ist das Klo da hinten?"))
    }

    @Test
    fun keepsOtherWordsBuiltOnATerm() {
        // A name of its own, and the term with a genitive ending.
        assertEquals("Ich treffe Magnus morgen.", process("Ich treffe Magnus morgen."))
        assertEquals("Magnussens Vorschlag steht.", process("Magnussens Vorschlag steht."))
        // The word in front is not swallowed into the term.
        assertEquals("Leg das in Hubspott an.", process("Leg das in Hubspott an."))
    }

    @Test
    fun fuzzyMatchesSkipKnownWords() {
        var processor = processor().copy(isDictionaryWord = { it.lowercase() in listOf("blackboard", "hab", "spot") })
        // Written as one, "Black Board" is a word; "Hab" and "Spot" are words each.
        assertEquals("Schreib es an das Black Board.", processor.process("Schreib es an das Black Board."))
        assertEquals("Leg das in Hab Spot an.", processor.process("Leg das in Hab Spot an."))

        processor = processor.copy(isDictionaryWord = { false })
        assertEquals("Schreib es an das Blackboat.", processor.process("Schreib es an das Black Board."))
        assertEquals("Leg das in HubSpot an.", processor.process("Leg das in Hab Spot an."))
    }

    @Test
    fun doesNotJoinAcrossLineBreaks() {
        assertEquals("Das ist Black\nBoat", process("Das ist Black\nBoat"))
    }

    @Test
    fun keepsWhitespaceAroundCorrections() {
        assertEquals("Zeile eins\nFrag Claude", process("Zeile eins\nFrag Clawd"))
        assertEquals(
            "Erste Zeile\n\n  Frag  Claude\tund  Copper.\n",
            TranscriptPostProcessor.applyCustomTerms("Erste Zeile\n\n  Frag  Clawd\tund  Kopper.\n", terms, threshold),
        )
    }

    @Test
    fun keepsPunctuationAroundCorrections() {
        assertEquals("Frag (iPhone) und \"Claude\"!", process("Frag (iphone) und \"Clawd\"!"))
    }

    @Test
    fun emailAddresses() {
        // A dictation that is only an address stays lowercase.
        assertEquals("test@outlook.com", TranscriptPostProcessor().process("Test at outlook.com"))
        // A similar custom term never changes a part of an address.
        val processor = TranscriptPostProcessor(customTerms = listOf("Meyer", "Firmo"))
        assertEquals(
            "Schreib an meier@firma.de, danke Meyer.",
            processor.process("Schreib an meier at firma punkt de, danke Meier."),
        )
    }

    @Test
    fun handlesUmlautsAndSharpS() {
        val processor = TranscriptPostProcessor(
            customTerms = listOf("Müller", "Strauß"),
            isDictionaryWord = { it.lowercase() == "straße" },
        )
        assertEquals("Grüße an Frau Müller, bis bald.", processor.process("Grüße an Frau Müler, bis bald."))
        assertEquals("Herr Müller kommt.", processor.process("Herr MUELLER kommt."))
        assertEquals("Familie Strauß zahlt.", processor.process("Familie Strauss zahlt."))
        // Close to the term, but a real word.
        assertEquals("Die Straße bleibt.", processor.process("Die Straße bleibt."))
    }

    @Test
    fun prefersLongerSpanOnEqualScores() {
        assertEquals(
            "Leg es in HubSpot ab.",
            TranscriptPostProcessor.applyCustomTerms("Leg es in hub spot ab.", listOf("Hub", "HubSpot"), threshold),
        )
    }

    @Test
    fun prefersClosestTerm() {
        assertEquals(
            "Frag Claude.",
            TranscriptPostProcessor.applyCustomTerms("Frag Clawd.", listOf("Claudia", "Claude"), threshold),
        )
    }

    @Test
    fun digitsAreNeverGuessed() {
        assertEquals(
            "Siehe Projekt7.",
            TranscriptPostProcessor.applyCustomTerms("Siehe Projekt7.", listOf("Projekt8"), threshold),
        )
    }

    @Test
    fun longTranscriptWithManyTermsIsFast() {
        val sentence = "Ich habe mit Clawd gestern über den Export in Hub Spot gesprochen, und Kopper ist offen. " +
            "Wir treffen uns um zehn Uhr bei Magnusen im Büro, danach baue ich den Workflow " +
            "in n acht n und schicke dir die Zusammenfassung aufs iphone."
        val corrected = "Ich habe mit Claude gestern über den Export in HubSpot gesprochen, und Copper ist offen. " +
            "Wir treffen uns um zehn Uhr bei Magnussen im Büro, danach baue ich den Workflow " +
            "in n8n und schicke dir die Zusammenfassung aufs iPhone."
        val sentenceWords = sentence.split(" ")
        val text = (0 until 2_000).joinToString(" ") { sentenceWords[it % sentenceWords.size] }

        // 100 terms: the usual ones plus made-up names.
        val syllables = listOf("ka", "lo", "mir", "ten", "dra", "vos", "bel", "quin", "sto", "ra", "pex", "ul", "fen")
        val count = syllables.size
        val madeUp = (0 until (100 - terms.size)).map { index ->
            (syllables[index % count] + syllables[(index / count + 5) % count] + syllables[(index * 7 + 3) % count])
                .replaceFirstChar { it.uppercase() }
        }
        val manyTerms = terms + madeUp
        assertEquals(100, manyTerms.toSet().size)
        // Like the app's dictionary: the regular words are known, the misheard ones are not.
        val misheard = setOf("clawd", "kopper", "magnusen")
        val known = sentenceWords.map { word -> word.lowercase().trim { !it.isLetterOrDigit() } }.toSet() - misheard

        // warm up the JIT once, as the original measures an optimized build
        TranscriptPostProcessor.applyCustomTerms(text, manyTerms, threshold) { it.lowercase() in known }
        var result = ""
        val elapsed = measureTime {
            result = TranscriptPostProcessor.applyCustomTerms(text, manyTerms, threshold) { it.lowercase() in known }
        }
        assertTrue(result.startsWith(corrected), result.take(300))
        // The original allows 5 s unoptimized and 50 ms optimized; quadratic matching would
        // take far longer. One second leaves room for a slow CI machine; an emulator without
        // a warmed-up compiler gets the original's unoptimized budget.
        val onAndroid = System.getProperty("java.vm.name")?.contains("Dalvik", ignoreCase = true) == true
        val budgetMillis = if (onAndroid) 5_000 else 1_000
        assertTrue(elapsed.inWholeMilliseconds < budgetMillis, "took $elapsed")
    }

    // --- Replacements ---

    @Test
    fun appliesReplacements() {
        val processor = processor().copy(
            replacements = listOf(TermReplacement("en acht en", "n8n"), TermReplacement("Nodemation", "n8n")),
        )
        assertEquals("Das läuft in n8n.", processor.process("Das läuft in en acht en."))
        assertEquals("Das läuft in n8n, oder?", processor.process("Das läuft in En-Acht-En, oder?"))
        assertEquals("n8n ist offen", processor.process("nodemation ist offen"))
    }

    @Test
    fun replacementsMatchWholeWordsOnly() {
        val processor = processor().copy(replacements = listOf(TermReplacement("kai", "KI")))
        assertEquals("KI fragt die KI.", processor.process("Kai fragt die kai."))
        assertEquals("Kaiser bleibt Kaiser.", processor.process("Kaiser bleibt Kaiser."))
    }

    @Test
    fun replacementsWorkWithCorrectionDisabled() {
        val processor = processor(correct = false).copy(replacements = listOf(TermReplacement("en acht en", "n8n")))
        assertEquals("in n8n", processor.process("in en acht en"))
    }

    // --- Filler words ---

    @Test
    fun removesGermanFillers() {
        assertEquals("Ich schreibe dir wegen, dem Export.", process("Äh, ich schreibe dir wegen, ähm, dem Export."))
        assertEquals("Also, um 10 Uhr passt.", process("Also, äh, um 10 Uhr passt."))
        assertEquals("Das stimmt.", process("Das stimmt hmm."))
        assertEquals("Okay.", process("Ähm. Okay."))
    }

    @Test
    fun keepsRealWordsThatLookLikeFillers() {
        // "um" is a German preposition and must survive.
        assertEquals("Wir treffen uns um 10 Uhr.", process("Wir treffen uns um 10 Uhr."))
        assertEquals("Ähnlich wie ähnlich.", process("Ähnlich wie ähnlich."))
    }

    @Test
    fun fillerRemovalCanBeDisabled() {
        assertEquals("Äh, ja.", processor(removeFillers = false).process("Äh, ja."))
    }

    @Test
    fun collapsesStutters() {
        assertEquals("ich glaube das", process("ich ich ich ich glaube das"))
        assertEquals("das das ist gut", process("das das ist gut"))
    }

    @Test
    fun onlyFillersResultsInEmptyText() {
        assertEquals("", process("Ähm, äh."))
    }

    @Test
    fun removesStretchedFillersButKeepsWords() {
        assertEquals("Das ist eh egal.", process("Ähhhm, HMMM, das ist eh egal."))
        assertEquals("Mhm, passt.", process("Mhm, passt."))
    }

    @Test
    fun fillerListsDependOnLanguage() {
        var processor = processor().copy(language = "en-US")
        assertEquals("We meet at ten, maybe.", processor.process("Um, we meet at ten, uh, maybe."))
        processor = processor.copy(language = "de_DE")
        assertEquals("Um zehn, passt.", processor.process("Ähm, um zehn, äh, passt."))
        // Other languages only lose sounds that are no word anywhere.
        processor = processor.copy(language = "pt")
        assertEquals("Uh, um café.", processor.process("Hmm, uh, um café."))
    }

    @Test
    fun stuttersKeepFirstWordAndLastPunctuation() {
        assertEquals("Gut. Ich glaube schon.", process("Gut. Ich, ich, ich glaube schon."))
        assertEquals("Das war es.", process("Das war es es es."))
    }

    @Test
    fun stuttersKeepDeliberateRepetition() {
        assertEquals("Nein. Nein. Nein.", process("Nein. Nein. Nein."))
        assertEquals("Es kostet 10 10 10 Euro.", process("Es kostet 10 10 10 Euro."))
        assertEquals("das das ist gut", TranscriptPostProcessor.collapseStutters("das das ist gut"))
    }

    // --- Building blocks ---

    @Test
    fun colognePhoneticsReferenceExamples() {
        assertEquals("65752682", TranscriptPostProcessor.colognePhonetics("Müller-Lüdenscheidt"))
        assertEquals("3412", TranscriptPostProcessor.colognePhonetics("Wikipedia"))
        assertEquals("17863", TranscriptPostProcessor.colognePhonetics("Breschnew"))
    }

    @Test
    fun colognePhoneticsGroupsSimilarSounds() {
        val code = TranscriptPostProcessor::colognePhonetics
        assertEquals(code("Copper"), code("Kopper"))
        assertEquals(code("Mayr"), code("Meier"))
        assertEquals(code("Filip"), code("Philipp"))
        assertEquals(code("Mueller"), code("Müller"))
        // C is hard at the start before a, soft before e and after s; x is "ks".
        assertEquals("475", code("Carl"))
        assertEquals("85", code("Celle"))
        assertEquals("862", code("Schmidt"))
        assertEquals("4837", code("Xaver"))
    }

    @Test
    fun editDistanceCountsNeighbourSwapsOnce() {
        assertEquals(3, TranscriptPostProcessor.editDistance("kitten", "sitting"))
        assertEquals(1, TranscriptPostProcessor.editDistance("ab", "ba"))
        assertEquals(2, TranscriptPostProcessor.editDistance("Clawd", "Claude"))
        assertEquals(3, TranscriptPostProcessor.editDistance("", "abc"))
        assertEquals(0, TranscriptPostProcessor.editDistance("Müller", "Müller"))
        assertEquals(1, TranscriptPostProcessor.editDistance("Müller", "Muller"))
    }

    @Test
    fun spellingAndSoundSimilarity() {
        assertEquals(1.0, TranscriptPostProcessor.spellingSimilarity("Müller", "MUELLER"))
        assertEquals(5.0 / 6, TranscriptPostProcessor.spellingSimilarity("Kopper", "Copper"), 1e-9)
        assertEquals(1.0, TranscriptPostProcessor.soundSimilarity("Kopper", "Copper"))
        // "aw" before a consonant is a vowel, as in English.
        assertEquals(1.0, TranscriptPostProcessor.soundSimilarity("Clawd", "Claude"))
        assertEquals(2.0 / 3, TranscriptPostProcessor.soundSimilarity("glaube", "Claude"), 1e-9)
    }

    @Test
    fun termSimilarityScale() {
        val similarity = TranscriptPostProcessor::termSimilarity
        assertEquals(1.0, similarity("Hub Spot", "HubSpot"))
        assertEquals(1.0, similarity("MUELLER", "Müller"))
        assertEquals(1.0, similarity("n acht n", "n8n"))
        assertEquals(1.0, similarity("N eight N", "n8n"))
        assertEquals(0.0, similarity("Jams", "Jamf"), "too short to guess")
        assertEquals(0.0, similarity("Projekt7", "Projekt8"), "digits are never fuzzy")
        assertEquals(0.0, similarity("Magnus", "Magnussen"), "only the start of the term")
        assertEquals(0.0, similarity("Magnussens", "Magnussen"), "the term plus an ending")
        assertEquals(0.0, similarity("Hopper", "Copper"), "another first sound")
        assertEquals(0.0, similarity("in Hubspott", "HubSpot"), "another first letter")
        assertTrue(similarity("Claud", "Claude") > threshold, "one missing letter is fine")
    }

    @Test
    fun thresholdLeavesMarginOnBothSides() {
        val misheard = listOf("Clawd" to "Claude", "Kopper" to "Copper", "Magnusen" to "Magnussen", "Müler" to "Müller", "Hab Spot" to "HubSpot")
        for ((heard, term) in misheard) {
            assertTrue(TranscriptPostProcessor.termSimilarity(heard, term) >= threshold + 0.05, "$heard -> $term")
        }
        val otherWords = listOf("glaube" to "Claude", "Klause" to "Claude", "Klo da" to "Claude", "Kopie" to "Copper", "Koffer" to "Copper")
        for ((heard, term) in otherWords) {
            assertTrue(TranscriptPostProcessor.termSimilarity(heard, term) <= threshold - 0.05, "$heard -> $term")
        }
    }

    // --- From SwissSpellingTests.swift: the processor and the Swiss step ---

    @Test
    fun germanAndAustrianTextStaysExactly() {
        val text = "Die Straße kostet 1.250.000 Euro, CHF 23,50 und „heute“ sagt er ‚ja‘."
        val processor = TranscriptPostProcessor(correctCustomTerms = false, removeFillerWords = false)
        assertEquals(text, processor.process(text))
    }

    @Test
    fun postProcessorEndsWithTheSwissStep() {
        val processor = TranscriptPostProcessor(correctCustomTerms = false, removeFillerWords = false, swissSpelling = true)
        assertEquals("Die Strasse ist gross.", processor.process("Die Straße ist groß."))
    }
}
