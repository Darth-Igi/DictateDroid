/*
 * SwissSpelling.kt
 * Ported from Blitztext (BlitztextShared/Support/SwissSpelling.swift)
 * Copyright (c) 2026 Blitztext contributors — MIT License, see licenses/BLITZTEXT-LICENSE
 */
package io.github.darthigi.dictatedroid.text

import java.util.Locale

/**
 * How DictateDroid writes German. SWISS is the spelling of Switzerland and Liechtenstein:
 * "ss" instead of "ß", large numbers with an apostrophe, amounts with a decimal point and
 * quotation marks as «…». AUTOMATIC follows the region and language set on the device.
 */
enum class GermanVariant(val rawValue: String) {
    AUTOMATIC("automatic"),
    STANDARD("standard"),
    SWISS("swiss");

    /** "Automatisch" names the one of the other two it stands for on this device. */
    fun label(systemIsSwiss: Boolean): String = when (this) {
        AUTOMATIC -> if (systemIsSwiss) "Automatisch (Schweiz)" else "Automatisch (Deutsch)"
        STANDARD -> "Deutsch"
        SWISS -> "Deutsch (Schweiz)"
    }

    fun isSwiss(systemIsSwiss: Boolean): Boolean = when (this) {
        AUTOMATIC -> systemIsSwiss
        STANDARD -> false
        SWISS -> true
    }

    companion object {
        /** Switzerland and Liechtenstein both write German without "ß". */
        val swissRegions: Set<String> = setOf("CH", "LI")

        fun fromRawValue(rawValue: String?): GermanVariant = entries.firstOrNull { it.rawValue == rawValue } ?: AUTOMATIC

        /**
         * The device is set to Switzerland or Liechtenstein: by the region of [locale] (a
         * region set apart from the language, BCP 47 "-u-rg-chzzzz", wins), or by the first
         * preferred language, e.g. "de-CH".
         */
        fun isSwiss(locale: Locale, preferredLanguages: List<String>): Boolean {
            if (region(locale) in swissRegions) return true
            val first = preferredLanguages.firstOrNull() ?: return false
            val language = Locale.forLanguageTag(first.replace('_', '-'))
            return when (language.language) {
                "gsw" -> true
                "de" -> language.country.uppercase() in swissRegions
                else -> false
            }
        }

        private fun region(locale: Locale): String {
            val override = locale.getUnicodeLocaleType("rg")
            if (override != null && override.length >= 2) return override.substring(0, 2).uppercase()
            return locale.country.uppercase()
        }
    }
}

/**
 * Swiss spelling for text DictateDroid writes, after the usage in Switzerland and
 * Liechtenstein and the Schreibweisungen of the Federal Chancellery: "ss" instead of "ß";
 * numbers of five or more digits grouped with an apostrophe (12’500), shorter ones not
 * (1000); amounts with a decimal point (CHF 23.50); quotation marks as «…» and ‹…›.
 * A pure string step: only what it changes is touched, and numbers and quotation marks
 * change only in German text.
 */
object SwissSpelling {
    /**
     * Added to the instruction of the writing modes when Swiss spelling applies. The amounts
     * are pairs that keep their currency: examples that were all Franken made small models
     * turn "Euro" into "Franken". Swiss words are kept, not asked for: a list of them made
     * models swap the speaker's words. [apply] runs on the answer as well.
     */
    val modelInstruction: String = """
    Schweizer Rechtschreibung, wie in der Schweiz und in Liechtenstein. Sie regelt nur, wie deutscher Text geschrieben wird: Die Sprache bleibt, und die Wortwahl des Sprechers auch. Es ist Hochdeutsch, keine Mundart.
    - Immer «ss» statt «ß»: Strasse, gross, heisst.
    - Zahlen ab fünf Stellen mit Apostroph ’ gliedern, vierstellige nicht: 12’500 und 1’250’000, aber 1000. Das gilt nur für Mengen und Beträge: Postleitzahlen, Jahreszahlen, Daten, Uhrzeiten sowie Telefon-, Konto-, AHV-, IBAN- und Versionsnummern bleiben, wie sie sind (80331 München).
    - Geldbeträge in jeder Währung mit Dezimalpunkt zwischen Franken und Rappen, Euro und Cent usw. Betrag und Währung bleiben, wie gesprochen: Euro bleibt Euro, Franken bleibt Franken, auch wenn es um die Schweiz geht; rechne nichts um und tausch keine Währung aus. So wird es geschrieben:
      CHF 23,50 → CHF 23.50
      23,50 Franken → 23.50 Franken
      Fr. 20,– → Fr. 20.–
      € 23,40 → € 23.40
      23,40 Euro → 23.40 Euro
      ${'$'} 23,50 → ${'$'} 23.50
      12.500,50 Franken → 12’500.50 Franken
    - Das Komma bleibt bei Bruchteilen eines Rappens oder Cents (0,13 Rappen), bei Millionen und Milliarden (4,16 Mio. CHF) und bei anderen Dezimalzahlen (3,5 Prozent).
    - Anführungszeichen als «…», innere als ‹…›.
    - Schweizer Wörter sind korrektes Hochdeutsch, zum Beispiel Velo, Trottoir, parkieren, Lavabo, Spital, Billett. Lass sie stehen und ersetze sie nicht durch bundesdeutsche Wörter. Umgekehrt ersetzt du auch keine Wörter durch Schweizer Wörter.
    """.trimIndent()

    fun addingRules(instruction: String, isSwiss: Boolean): String =
        if (isSwiss) instruction + "\n\n" + modelInstruction else instruction

    fun apply(text: String, languageGuesser: LanguageGuesser = LanguageGuesser.default): String {
        var result = text.replace("ß", "ss").replace("ẞ", "SS")
        if (isClearlyNotGerman(result, languageGuesser)) return result
        result = regroupingNumbers(result)
        result = withDecimalPointInAmounts(result)
        result = groupingPlainAmounts(result)
        result = withGuillemets(result)
        return result
    }

    // --- Language ---

    /* Short texts and numbers alone say too little about their language; they count as German.
       The original asks Apple's language recognizer for "not German with confidence >= 0.8".
       Here: clearly English by the word lists, or a longer text without one common German word. */
    private fun isClearlyNotGerman(text: String, languageGuesser: LanguageGuesser): Boolean {
        if (text.codePointCount(0, text.length) < 24) return false
        val scores = languageGuesser.scores(text)
        if (scores.english >= 0.3 && scores.english >= 3 * scores.german) return true
        return scores.words >= 8 && scores.german == 0.0
    }

    // --- Numbers ---

    /** The Swiss thousands separator, the typographic apostrophe. */
    const val groupSeparator: String = "’"

    /* "1.250.000", "12 500" with fixed spaces, or "12'500" with the straight apostrophe some
       models write. Not a version ("2.100.3"), a number with a leading zero
       ("044.668.18.00"), or one that goes on in digits. */
    private val groupedNumber = icu("""(?<![\d.,'’])[1-9]\d{0,2}(?:[.'\x{00A0}\x{202F}]\d{3})+(?![\d'’]|\.\d)""")

    /* Words after which a number is an account, customer or reference number, not an amount. */
    private val identifierBefore = icu("""\b(?:konto\p{L}*|iban|ahv|nr|\p{L}*nummer|referenz\p{L}*)\b[.:#\s-]{0,4}${'$'}""", ignoreCase = true)

    private val currencyBefore = """(?<!\p{L})(?:CHF|SFr\.|Fr\.|EUR|Euro|USD|GBP|€|\${'$'}|£)\s?"""
    private val currencyAfter = """\s?(?:CHF|Fr\.|Franken|EUR|Euro|USD|Dollar|GBP|€|\${'$'}|£)(?!\p{L})"""
    private const val integerPart = """(?:[1-9]\d{0,2}(?:’\d{3})+|\d+)"""

    /** Dots and fixed spaces in numbers become apostrophes from five digits on; a
     *  four-digit number is written without a separator ("1.000" becomes "1000"). */
    fun regroupingNumbers(text: String): String =
        replacingMatches(groupedNumber, text) { match, before ->
            if (identifierBefore.containsMatchIn(before)) null else grouped(match.filter { it.isDigit() })
        }

    private val amountBefore = icu("""($currencyBefore)($integerPart),(\d{2}(?!\d)|–)(?!\s?(?:Mio|Millionen|Mrd|Milliarden))""")
    private val amountAfter = icu("""(?<![\d.,’])($integerPart),(\d{2})(?=$currencyAfter)""")

    /** "CHF 23,50" and "23,50 Franken" become "CHF 23.50" and "23.50 Franken", in any
     *  currency. Fractions of a Rappen or Cent ("0,13 Rappen") and amounts in millions
     *  ("4,16 Mio. CHF") keep their comma, as the Federal Chancellery writes them. */
    fun withDecimalPointInAmounts(text: String): String {
        val pointBefore = amountBefore.replace(text) { m -> m.groupValues[1] + m.groupValues[2] + "." + m.groupValues[3] }
        return amountAfter.replace(pointBefore) { m -> m.groupValues[1] + "." + m.groupValues[2] }
    }

    private const val plainDigits = """(?:[1-9]\d{0,2}(?: \d{3})+|\d{5,})"""
    private val plainBefore = icu("""(?<=$currencyBefore)$plainDigits(?![\d’'])""")
    private val plainAfter = icu("""(?<![\d.,’'])$plainDigits(?=(?:\.(?:\d{2}|–))?$currencyAfter)""")

    /** An amount of five or more digits written without separators or with plain spaces:
     *  "CHF 12500", "12500 Franken", "1 250 000 Euro". Without a currency a long number is
     *  more often a postcode, a phone or an account number, so it stays. */
    fun groupingPlainAmounts(text: String): String {
        val groupedBefore = replacingMatches(plainBefore, text) { match, _ -> grouped(match.filter { it.isDigit() }) }
        return replacingMatches(plainAfter, groupedBefore) { match, _ -> grouped(match.filter { it.isDigit() }) }
    }

    /* Five or more digits in groups of three from the right; up to four stay together. */
    private fun grouped(digits: String): String {
        if (digits.length <= 4) return digits
        val groups = ArrayDeque<String>()
        var end = digits.length
        while (end > 0) {
            val start = maxOf(end - 3, 0)
            groups.addFirst(digits.substring(start, end))
            end = start
        }
        return groups.joinToString(groupSeparator)
    }

    // --- Quotation marks ---

    private val quotationRules: List<Pair<Regex, (MatchResult) -> String>> = listOf(
        // German „…“ and ‚…‘.
        icu("„([^„“”\\n]*)[“”]") to { m -> "«" + m.groupValues[1] + "»" },
        icu("‚([^‚‘’\\n]*)[‘’]") to { m -> "‹" + m.groupValues[1] + "›" },
        // English “…”, which language models like to write.
        icu("“([^“”\\n]*)”") to { m -> "«" + m.groupValues[1] + "»" },
        // Straight "…" only as a pair around words, so 27" or a lone mark stays.
        icu("""(^|[\s(\[–—-])"([^"\n]+?)"(?=${'$'}|[\s.,;:!?)\]–—-])""", multiline = true) to
            { m -> m.groupValues[1] + "«" + m.groupValues[2] + "»" },
    )

    fun withGuillemets(text: String): String =
        quotationRules.fold(text) { result, (regex, replacement) -> regex.replace(result, replacement) }

    // --- Helpers ---

    /* Replaces each match with transform(match, text before it); null keeps the match. */
    private fun replacingMatches(expression: Regex, text: String, transform: (String, String) -> String?): String {
        val result = StringBuilder(text)
        for (match in expression.findAll(text).toList().asReversed()) {
            val before = text.substring(0, match.range.first).takeLast(30)
            val replacement = transform(match.value, before) ?: continue
            result.replace(match.range.first, match.range.last + 1, replacement)
        }
        return result.toString()
    }
}
