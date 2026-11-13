// Ported from Blitztext (BlitztextMac/Tests/SwissSpellingTests.swift), MIT License.
package io.github.darthigi.dictatedroid.text

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SwissSpellingTest {
    private val apostrophe = "’"

    private fun assertUnchanged(vararg sentences: String) {
        for (sentence in sentences) assertEquals(sentence, SwissSpelling.apply(sentence))
    }

    /* The Swift tests use Apple locale identifiers ("de_DE@rg=chzzzz"); the same setup as a BCP 47 tag. */
    private fun locale(appleIdentifier: String): Locale {
        val parts = appleIdentifier.split("@rg=")
        val tag = parts[0].replace('_', '-') + if (parts.size > 1) "-u-rg-${parts[1]}" else ""
        return Locale.forLanguageTag(tag)
    }

    // --- Rules ---

    @Test
    fun sharpS() {
        assertEquals("Die Strasse ist gross.", SwissSpelling.apply("Die Straße ist groß."))
        assertEquals("STRASSE", SwissSpelling.apply("STRAẞE"))
    }

    @Test
    fun numbersFromFiveDigitsGetAnApostrophe() {
        assertEquals("von 12${apostrophe}500 Leuten", SwissSpelling.apply("von 12.500 Leuten"))
        assertEquals("Das kostet 1${apostrophe}250${apostrophe}000 Franken.", SwissSpelling.apply("Das kostet 1.250.000 Franken."))
        assertEquals("12${apostrophe}500 Stück", SwissSpelling.apply("12 500 Stück"))
        assertEquals("Budget von 12${apostrophe}500 Franken", SwissSpelling.apply("Budget von 12'500 Franken"))
    }

    @Test
    fun fourDigitNumbersStayTogether() {
        assertEquals("1000 und 1000 Leute", SwissSpelling.apply("1000 und 1.000 Leute"))
        assertEquals("CHF 1200", SwissSpelling.apply("CHF 1200"))
    }

    @Test
    fun amountsWithoutSeparators() {
        assertEquals("CHF 12${apostrophe}500", SwissSpelling.apply("CHF 12500"))
        assertEquals("12${apostrophe}500 Franken", SwissSpelling.apply("12500 Franken"))
        assertEquals("Euro 50${apostrophe}000 nach Europa 50000", SwissSpelling.apply("Euro 50000 nach Europa 50000"))
        // Models group with plain spaces; next to a currency that is an amount.
        assertEquals("für 1${apostrophe}250${apostrophe}000 Euro", SwissSpelling.apply("für 1 250 000 Euro"))
        assertEquals("CHF 12${apostrophe}500", SwissSpelling.apply("CHF 12 500"))
        assertEquals("1250.50 Franken", SwissSpelling.apply("1 250,50 Franken"))
        assertUnchanged("Wir waren 12 500 Meter weit", "PLZ 8001 und 3 Franken")
    }

    @Test
    fun amountsGetADecimalPointInAnyCurrency() {
        val amounts = listOf(
            "CHF 23,50" to "CHF 23.50",
            "Fr. 23,50" to "Fr. 23.50",
            "€ 23,40" to "€ 23.40",
            "$ 23,50" to "$ 23.50",
            "23,50 Franken" to "23.50 Franken",
            "23,40 Euro" to "23.40 Euro",
            "23,50 USD" to "23.50 USD",
            "Fr. 20,–" to "Fr. 20.–",
            "CHF 12500,50" to "CHF 12${apostrophe}500.50",
            "12.500,50 Franken" to "12${apostrophe}500.50 Franken",
            "1.250,50 Franken" to "1250.50 Franken",
        )
        for ((input, expected) in amounts) assertEquals(expected, SwissSpelling.apply(input))
    }

    /* Federal Chancellery, Schreibweisungen Rz. 514, 541, 544: these keep the comma. */
    @Test
    fun decimalCommaStaysOutsideAmounts() {
        assertUnchanged(
            "3,5 Prozent und 88,5 m",
            "4,16 Millionen Franken",
            "4,16 Mio. CHF",
            "CHF 4,16 Mio.",
            "0,13 Rappen",
            "22,5 Rp.",
            "12,5 Cent",
            "20,– Franken",
        )
    }

    @Test
    fun quotationMarks() {
        assertEquals("Er sagte «Hallo» und ‹ja›.", SwissSpelling.apply("Er sagte „Hallo“ und ‚ja‘."))
        assertEquals("Er sagte «Hallo zusammen» laut.", SwissSpelling.apply("Er sagte \"Hallo zusammen\" laut."))
        assertEquals("Das Modell schrieb «Test» hier.", SwissSpelling.apply("Das Modell schrieb “Test” hier."))
        assertUnchanged("Ein 27\" Monitor")
    }

    // --- Exceptions ---

    @Test
    fun yearsTimesAndDatesStay() {
        assertUnchanged("Im Jahr 2026 um 12.30 Uhr am 01.11.2026 und am 1.11.2026")
    }

    @Test
    fun postcodesStay() {
        assertUnchanged("8001 Zürich und 80331 München", "PLZ 9490 Vaduz")
    }

    @Test
    fun phoneNumbersStay() {
        assertUnchanged("Tel. +41 44 668 18 00, 044 668 18 00, 044.668.18.00 oder 0441234567")
    }

    @Test
    fun versionNumbersStay() {
        assertUnchanged("Version 2.100.3 ist da", "0.250 Liter")
    }

    @Test
    fun accountNumbersStay() {
        assertUnchanged(
            "IBAN CH93 0076 2011 6238 5295 7",
            "IBAN DE89 3704 0044 0532 0130 00",
            "AHV 756.1234.5678.97",
            "Konto 235.123.456",
            "Kontonummer: 235.123.456",
            "Konto-Nr. 235.123.456",
            "Kundennummer 100.200.300",
            "Postkonto 80-2-2",
        )
    }

    @Test
    fun englishKeepsNumbersAndQuotes() {
        assertUnchanged("We sold 1.250 units and he said \"great\" to the whole team today.")
    }

    // --- Germany and Austria stay exactly as they are ---

    @Test
    fun germanAndAustrianSetupsAreNotSwiss() {
        for (variant in listOf(GermanVariant.AUTOMATIC, GermanVariant.STANDARD)) {
            assertFalse(variant.isSwiss(systemIsSwiss = false))
        }
        assertFalse(GermanVariant.isSwiss(locale("de_DE"), listOf("de-DE")))
        assertFalse(GermanVariant.isSwiss(locale("de_AT"), listOf("de-AT")))
        assertEquals("Anweisung", SwissSpelling.addingRules("Anweisung", isSwiss = false))
    }

    @Test
    fun writingModesGetTheSwissRules() {
        assertTrue(SwissSpelling.addingRules("Anweisung", isSwiss = true).endsWith(SwissSpelling.modelInstruction))
        val rules = SwissSpelling.modelInstruction
        assertTrue(rules.contains("Liechtenstein"))
        // A model once answered in Italian first: the spelling must not read as a language.
        assertTrue(rules.contains("Die Sprache bleibt"))
        // Amounts as pairs that keep their currency; examples all in Franken made "Euro" Franken.
        assertTrue(rules.contains("CHF 23,50 → CHF 23.50"))
        assertTrue(rules.contains("23,40 Euro → 23.40 Euro"))
        assertTrue(rules.contains("Euro bleibt Euro"))
        // Only quantities and amounts are grouped; `apply` cannot undo "80’331 München".
        assertTrue(rules.contains("Postleitzahlen"))
        assertTrue(rules.contains("(80331 München)"))
        // Swiss words stay; they are not asked for ("Fahrrad" stays "Fahrrad").
        assertTrue(rules.contains("Lass sie stehen"))
        assertFalse(rules.contains("wird Velo"))
    }

    @Test
    fun meetingSummaryGetsTheSwissStep() {
        val summary = """
            Zusammenfassung
            Die Strasse vor dem Schulhaus wird für 12.500 Franken saniert, der Parkplatz kostet CHF 4,50.

            To-dos
            - Anna: Offerte für das „Velo-Projekt“ einholen (bis Freitag)
        """.trimIndent()
        assertEquals(
            """
            Zusammenfassung
            Die Strasse vor dem Schulhaus wird für 12${apostrophe}500 Franken saniert, der Parkplatz kostet CHF 4.50.

            To-dos
            - Anna: Offerte für das «Velo-Projekt» einholen (bis Freitag)
            """.trimIndent(),
            SwissSpelling.apply(summary.replace("Strasse", "Straße")),
        )
        assertUnchanged("Summary\nThe school road is renovated for 12.500 francs and we said \"fine\" to it.\n\nTo-dos\n- Anna: get the offer (by Friday)")
    }

    // --- Automatic: region and language of the device ---

    @Test
    fun setupsAutomaticCovers() {
        val setups: List<Triple<String, List<String>, Boolean>> = listOf(
            Triple("de_CH", listOf("de-CH"), true),            // region Switzerland, Deutsch (Schweiz)
            Triple("de_CH", listOf("de"), true),               // region Switzerland, Deutsch
            Triple("en_CH", listOf("en-CH"), true),            // region Switzerland, English
            Triple("fr_CH", listOf("fr-CH"), true),            // region Switzerland, Français
            Triple("de_DE@rg=chzzzz", listOf("de"), true),     // region Switzerland, set apart from the language
            Triple("en_US@rg=chzzzz", listOf("en-US"), true),
            Triple("de_DE", listOf("de-CH", "en"), true),      // region Germany, Deutsch (Schweiz) first
            Triple("de_LI", listOf("de"), true),               // Liechtenstein
            Triple("de_DE", listOf("de-LI"), true),
            Triple("de_DE", listOf("gsw"), true),
            Triple("de_DE", listOf("de-DE"), false),           // Germany
            Triple("de_AT", listOf("de-AT"), false),           // Austria
            Triple("de_DE", listOf("de", "de-CH"), false),     // only the first language counts
            Triple("de_CH@rg=dezzzz", listOf("de"), false),    // region set to Germany
            Triple("de_DE", listOf("fr-CH"), false),           // French (Switzerland) on a German device
        )
        for ((identifier, languages, swiss) in setups) {
            assertEquals(swiss, GermanVariant.isSwiss(locale(identifier), languages), "$identifier $languages")
        }
    }

    @Test
    fun automaticFollowsTheSystem() {
        assertTrue(GermanVariant.AUTOMATIC.isSwiss(systemIsSwiss = true))
        assertFalse(GermanVariant.AUTOMATIC.isSwiss(systemIsSwiss = false))
        assertTrue(GermanVariant.SWISS.isSwiss(systemIsSwiss = false))
        assertFalse(GermanVariant.STANDARD.isSwiss(systemIsSwiss = true))
    }

    @Test
    fun labels() {
        assertEquals("Automatisch (Schweiz)", GermanVariant.AUTOMATIC.label(systemIsSwiss = true))
        assertEquals("Automatisch (Deutsch)", GermanVariant.AUTOMATIC.label(systemIsSwiss = false))
        assertEquals("Deutsch", GermanVariant.STANDARD.label(systemIsSwiss = true))
        assertEquals("Deutsch (Schweiz)", GermanVariant.SWISS.label(systemIsSwiss = false))
    }

    @Test
    fun defaultIsAutomatic() {
        assertEquals(GermanVariant.AUTOMATIC, GermanVariant.fromRawValue(null))
        assertEquals(
            listOf(GermanVariant.AUTOMATIC, GermanVariant.STANDARD, GermanVariant.SWISS),
            listOf("automatic", "standard", "swiss").map { GermanVariant.fromRawValue(it) },
        )
    }
}
