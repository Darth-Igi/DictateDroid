/*
 * TranscriptPostProcessor.kt
 * Ported from Blitztext (BlitztextMac/Services/TranscriptPostProcessor.swift)
 * Copyright (c) 2026 Blitztext contributors — MIT License, see licenses/BLITZTEXT-LICENSE
 */
package io.github.darthigi.dictatedroid.text

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A fixed rule: whenever [spoken] appears as whole words, write [written] instead. */
data class TermReplacement(val spoken: String, val written: String) {
    val id: String get() = spoken.lowercase()
}

/**
 * Local cleanup of a raw transcript before it is inserted or handed to a language model.
 *
 * Order matters: hesitation sounds go first so they can never be read as part of a term,
 * then the user's fixed replacements, then dictated e-mail addresses are written as
 * addresses, then words that clearly mean one of the user's custom terms get the user's
 * spelling, and finally stutters and stray punctuation are tidied. Everything runs on the
 * device in plain string code and only touches the words it changes; spacing and line
 * breaks elsewhere stay exactly as dictated.
 */
data class TranscriptPostProcessor(
    val customTerms: List<String> = emptyList(),
    val replacements: List<TermReplacement> = emptyList(),
    val correctCustomTerms: Boolean = true,
    val removeFillerWords: Boolean = true,
    val language: String = "de",
    /**
     * Minimum [termSimilarity] for a fuzzy term correction. On that scale the misheard
     * "Clawd" scores 0.82 against "Claude", while real words a dictionary might not know
     * stay below 0.67 ("glaube" and "Klause" against "Claude", "Kopie" 0.58 against
     * "Copper"); 0.74 sits in the middle of that gap. Exact matches (same letters) always
     * apply.
     */
    val correctionThreshold: Double = 0.74,
    /** Returns true when a single word is a correctly spelled dictionary word. */
    val isDictionaryWord: (String) -> Boolean = { false },
    /** Swiss spelling ("ss", 12’500, CHF 23.50, «…») as the very last step. */
    val swissSpelling: Boolean = false,
    val languageGuesser: LanguageGuesser = LanguageGuesser.default,
) {
    fun process(text: String): String {
        // One language for every step below: the setting, or with "detect automatically"
        // the language of this transcript. Resolved once, so no step can miss it.
        val language = resolvedLanguage(language, text, languageGuesser)
        var result = text
        if (removeFillerWords) {
            result = removeFillerWords(result, language, languageGuesser)
        }
        // Fixed rules first, so the fuzzy matcher sees the intended spelling.
        result = applyReplacements(replacements, result)
        // Addresses before the fuzzy matcher, which then leaves them alone: an address is
        // exact, a similar-sounding term would send the mail somewhere else.
        result = SpokenEmailAddress.format(result, languageGuesser)
        // "16 Uhr 45" -> "16:45 Uhr", German only.
        result = SpokenTime.format(result, language)
        if (correctCustomTerms) {
            result = applyCustomTerms(result, customTerms, correctionThreshold, isDictionaryWord)
        }
        val normalized = normalize(result, capitalizeFirstLetterLike = text)
        return if (swissSpelling) SwissSpelling.apply(normalized, languageGuesser) else normalized
    }

    companion object {
        // --- Replacements ---

        /**
         * Case-insensitive, whole words only; spaces and hyphens between the spoken words
         * may vary ("n acht n", "N-acht-N"). Longer rules win over shorter overlapping ones.
         */
        fun applyReplacements(replacements: List<TermReplacement>, text: String): String {
            val rules = replacements
                .map { it.spoken.trim() to it.written }
                .filter { it.first.isNotEmpty() }
                .sortedByDescending { it.first.codePointCount(0, it.first.length) }
            if (rules.isEmpty()) return text

            var result = text
            for ((spoken, written) in rules) {
                val words = spoken.split(Regex("""[\s\-]+""")).filter { it.isNotEmpty() }.map { Regex.escape(it) }
                if (words.isEmpty()) continue
                val pattern = """(?<![\p{L}\p{N}])""" + words.joinToString("""[\s\-]+""") + """(?![\p{L}\p{N}])"""
                val regex = try {
                    icu(pattern, ignoreCase = true)
                } catch (_: Exception) {
                    continue
                }
                result = regex.replace(result) { written }
            }
            return result
        }

        // --- Custom terms ---

        /* Recognizers split names ("Hub Spot"), spell digits out ("n acht n") and write what
           they hear ("Clawd"). Up to three neighbouring words are tried as one candidate. */
        private const val MAX_WORDS_PER_CANDIDATE = 3

        /* With fewer letters one changed sound already makes another word ("Jams" vs. "Jamf"),
           so shorter words and terms are only corrected when the letters are the same. */
        private const val MINIMUM_FUZZY_LENGTH = 5

        /**
         * Gives every word or group of words that clearly means a custom term the term's
         * spelling. Candidates are scored with [termSimilarity]; the best ones win, and on a tie
         * the longer span. A fuzzy match never changes real dictionary words, so "Cloud" stays
         * "Cloud" next to the term "Claude". Punctuation and whitespace outside the replaced
         * words stay untouched.
         */
        fun applyCustomTerms(
            text: String,
            customTerms: List<String>,
            threshold: Double,
            isDictionaryWord: (String) -> Boolean = { false },
        ): String {
            val matcher = TermMatcher(customTerms)
            if (matcher.isEmpty) return text
            val tokens = tokenize(text)
            // E-mail addresses get no key, so no term ever replaces one.
            val keys = tokens.map { token ->
                val core = text.substring(token.coreStart, token.coreEnd)
                if (core.contains('@')) IntArray(0) else matchKey(core)
            }

            val candidates = mutableListOf<TermCandidate>()
            for (first in tokens.indices) {
                if (keys[first].isEmpty()) continue
                var key = IntArray(0)
                for (last in first until min(first + MAX_WORDS_PER_CANDIDATE, tokens.size)) {
                    if (last > first) {
                        // Punctuation or a line break between two words keeps them apart.
                        val previous = tokens[last - 1]
                        val current = tokens[last]
                        if (previous.hasTrailingPunctuation || current.hasLeadingPunctuation ||
                            current.followsLineBreak || keys[last].isEmpty()
                        ) break
                    }
                    key += keys[last]
                    val match = matcher.bestMatch(key, words = last - first + 1, minimumScore = threshold) ?: continue
                    if (!(match.isExact || match.score >= threshold)) continue
                    candidates += TermCandidate(first, last, match)
                }
            }
            if (candidates.isEmpty()) return text

            candidates.sortWith(
                compareByDescending<TermCandidate> { it.match.score }
                    .thenByDescending { it.wordCount }
                    .thenBy { it.first }
            )

            val claimed = BooleanArray(tokens.size)
            val knownWords = HashMap<String, Boolean>()
            fun isKnown(word: String): Boolean = knownWords.getOrPut(word) { isDictionaryWord(word) }

            class Edit(val start: Int, val end: Int, val term: String)
            val edits = mutableListOf<Edit>()
            for (candidate in candidates) {
                val span = candidate.first..candidate.last
                if (span.any { claimed[it] }) continue
                // Every candidate taken here claims its words, even when it changes nothing (the
                // term is already right, or the words are real ones), so no weaker candidate
                // around it can swallow them ("Hab Spot an" after "Hab Spot" was kept).
                for (index in span) claimed[index] = true
                // Fuzzy matches only change unknown words. Several words count as known when
                // written as one they are a word ("Black Box") or when each of them is ("über
                // den"); same letters as the term ("Hub Spot") still join, being exact.
                if (!candidate.match.isExact) {
                    val words = span.map { text.substring(tokens[it].coreStart, tokens[it].coreEnd) }
                    if (isKnown(dictionaryForm(words)) || words.all { isKnown(it) }) continue
                }
                val start = tokens[candidate.first].coreStart
                val end = tokens[candidate.last].coreEnd
                val term = matcher.terms[candidate.match.term]
                if (text.substring(start, end) != term) edits += Edit(start, end, term)
            }
            if (edits.isEmpty()) return text

            edits.sortBy { it.start }
            val result = StringBuilder()
            var position = 0
            for (edit in edits) {
                result.append(text, position, edit.start)
                result.append(edit.term)
                position = edit.end
            }
            result.append(text, position, text.length)
            return result.toString()
        }

        /**
         * How surely [candidate] (one or more words) means [term], from 0 to 1.
         *
         * 1 means the same letters once case, umlaut spelling (ä/ae, ß/ss), spaces and
         * punctuation are ignored; digits in the term may also be spoken in German or English
         * ("n acht n", "n eight n" for "n8n"). Otherwise the score is the geometric mean of
         * two similarities, each `1 - edits / longer length`:
         * - spelling: Damerau-Levenshtein distance of the letters,
         * - sound: the same distance of the phonetic codes.
         * The geometric mean needs both to agree: "Kobber" sounds like "Copper" (sound 1.0) but
         * half its letters differ (spelling 0.5), so it scores 0.71 instead of an average of 0.75.
         *
         * The score is 0 when fuzzy matching makes no sense: fewer than five letters, digits,
         * a different first sound (recognizers rarely miss it), the term plus an ending
         * ("Magnussens" is already right) or only the start of the term ("Magnus" is a name of
         * its own; one missing letter as in "Claud" is still allowed). Several words must also
         * start with the term's first letter: a split term keeps it, a word placed in front
         * ("in Hubspott") does not, even when that word starts with the same sound.
         */
        fun termSimilarity(candidate: String, term: String): Double {
            val words = candidate.split(Regex("""\s+""")).count { it.isNotEmpty() }
            return TermMatcher(listOf(term)).bestMatch(matchKey(candidate), words, minimumScore = 0.0)?.score ?: 0.0
        }

        /** Similarity of the plain letters, 1 for "Müller" and "MUELLER". */
        fun spellingSimilarity(lhs: String, rhs: String): Double = similarity(matchKey(lhs), matchKey(rhs))

        /** Similarity of the phonetic codes, 1 for "Kopper" and "Copper". */
        fun soundSimilarity(lhs: String, rhs: String): Double =
            similarity(soundCode(matchKey(lhs)), soundCode(matchKey(rhs)))

        private fun similarity(lhs: IntArray, rhs: IntArray): Double {
            val length = max(lhs.size, rhs.size)
            if (length == 0) return 1.0
            return 1 - editDistance(lhs, rhs).toDouble() / length
        }

        private val germanDigitNames = listOf("null", "eins", "zwei", "drei", "vier", "fuenf", "sechs", "sieben", "acht", "neun")
        private val englishDigitNames = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")

        private class Spelling(val term: Int, val key: IntArray, val code: IntArray)

        private class Match(val term: Int, val score: Double, val isExact: Boolean)

        /* The custom terms prepared once per call: every spelling a term may be dictated in,
           a lookup for exact matches and the fuzzy spellings grouped by their first sound. */
        private class TermMatcher(rawTerms: List<String>) {
            val terms = mutableListOf<String>()
            private val exact = HashMap<String, Int>()
            private val fuzzyByFirstSound = HashMap<Int, MutableList<Spelling>>()

            val isEmpty: Boolean get() = terms.isEmpty()

            init {
                for (raw in rawTerms) {
                    val term = raw.trim()
                    val key = matchKey(term)
                    if (key.isEmpty() || term in terms) continue
                    val index = terms.size
                    terms += term
                    for (spelling in spokenForms(key)) {
                        exact.putIfAbsent(mapKey(spelling), index)
                        if (!allowsFuzzyMatch(spelling)) continue
                        val code = soundCode(spelling)
                        val firstSound = code.firstOrNull() ?: continue
                        fuzzyByFirstSound.getOrPut(firstSound) { mutableListOf() } += Spelling(index, spelling, code)
                    }
                }
            }

            /* The key itself plus, when it contains digits, the digits spelled out in German
               and in English. */
            private fun spokenForms(key: IntArray): List<IntArray> {
                if (key.none { isAsciiDigit(it) }) return listOf(key)
                val spelled = listOf(germanDigitNames, englishDigitNames).map { names ->
                    key.flatMap { value ->
                        if (isAsciiDigit(value)) names[value - 48].map { it.code } else listOf(value)
                    }.toIntArray()
                }
                return listOf(key) + spelled
            }

            /* The best term for a candidate key made of `words` words. Fuzzy scores below
               `minimumScore` may be cut short and come back as null, so pass 0 to always get
               the true score. */
            fun bestMatch(key: IntArray, words: Int, minimumScore: Double): Match? {
                if (key.isEmpty()) return null
                exact[mapKey(key)]?.let { return Match(it, 1.0, isExact = true) }
                if (!allowsFuzzyMatch(key)) return null
                val code = soundCode(key)
                val firstSound = code.firstOrNull() ?: return null
                val spellings = fuzzyByFirstSound[firstSound] ?: return null

                var best: Match? = null
                var bestLength = 0
                for (spelling in spellings) {
                    if (!(words == 1 || spelling.key.first() == key.first())) continue
                    val score = fuzzyScore(key, code, spelling.key, spelling.code, minimumScore)
                    if (score <= 0) continue
                    // Closest first; on a tie the longer term, then the one listed first.
                    val current = best
                    if (current != null &&
                        (score < current.score || (score == current.score && spelling.key.size <= bestLength))
                    ) continue
                    best = Match(spelling.term, score, isExact = false)
                    bestLength = spelling.key.size
                }
                return best
            }

            private fun mapKey(key: IntArray): String = String(key, 0, key.size)
        }

        private class TermCandidate(val first: Int, val last: Int, val match: Match) {
            val wordCount: Int get() = last - first + 1
        }

        private fun isAsciiDigit(value: Int): Boolean = value in 48..57

        /* Digits are never fuzzy: "Web2" is not a misheard "Web3". */
        private fun allowsFuzzyMatch(key: IntArray): Boolean =
            key.size >= MINIMUM_FUZZY_LENGTH && key.none { isAsciiDigit(it) }

        /* See termSimilarity. Returns 0 as soon as the score cannot reach minimumScore. */
        private fun fuzzyScore(
            candidate: IntArray, candidateCode: IntArray,
            term: IntArray, termCode: IntArray,
            minimumScore: Double,
        ): Double {
            val firstSound = candidateCode.firstOrNull() ?: return 0.0
            if (firstSound != termCode.firstOrNull()) return 0.0

            // score = sqrt(spelling * sound), so each part must reach minimumScore² on its own.
            // Cheap bounds come first: this runs for every candidate and term.
            val needed = max(minimumScore, 0.0) * max(minimumScore, 0.0)
            val length = max(candidate.size, term.size)
            if (abs(candidate.size - term.size) > allowedEdits(length, needed)) return 0.0

            val codeLength = max(candidateCode.size, termCode.size)
            val soundLimit = allowedEdits(codeLength, needed)
            val soundEdits = editDistance(candidateCode, termCode, soundLimit)
            if (soundEdits > soundLimit || soundEdits >= codeLength) return 0.0
            val sound = 1 - soundEdits.toDouble() / codeLength

            val spellingLimit = allowedEdits(length, needed / sound)
            val spellingEdits = editDistance(candidate, term, spellingLimit)
            if (spellingEdits > spellingLimit || spellingEdits >= length) return 0.0
            val spelling = 1 - spellingEdits.toDouble() / length

            if (candidate.size > term.size && startsWith(candidate, term)) return 0.0
            if (term.size - candidate.size > 1 && startsWith(term, candidate)) return 0.0
            return sqrt(spelling * sound)
        }

        private fun startsWith(array: IntArray, prefix: IntArray): Boolean {
            if (prefix.size > array.size) return false
            for (index in prefix.indices) if (array[index] != prefix[index]) return false
            return true
        }

        /* Most edits a string of `length` may have and still reach `similarity`. */
        private fun allowedEdits(length: Int, similarity: Double): Int =
            max(floor((1 - similarity) * length + 1e-9).toInt(), 0)

        /* Several words written as one the way a dictionary expects ("Black Box" -> "Blackbox"). */
        private fun dictionaryForm(words: List<String>): String {
            val first = words.firstOrNull() ?: return ""
            return first + words.drop(1).joinToString("") { it.lowercase() }
        }

        // --- Spelling and sound ---

        /* Letters and digits only, lowercased, umlauts spelled out (ä -> ae, ß -> ss) and other
           accents dropped, so "Müller", "MUELLER" and "Mül-ler" compare equal. */
        private fun matchKey(text: String): IntArray {
            val key = IntArrayBuilder(text.length + 4)
            var index = 0
            while (index < text.length) {
                val scalar = text.codePointAt(index)
                index += Character.charCount(scalar)
                when {
                    scalar in 'a'.code..'z'.code || scalar in '0'.code..'9'.code -> key.add(scalar)
                    scalar in 'A'.code..'Z'.code -> key.add(scalar + 32)
                    scalar == 'ä'.code || scalar == 'Ä'.code -> { key.add(97); key.add(101) }
                    scalar == 'ö'.code || scalar == 'Ö'.code -> { key.add(111); key.add(101) }
                    scalar == 'ü'.code || scalar == 'Ü'.code -> { key.add(117); key.add(101) }
                    scalar == 'ß'.code || scalar == 'ẞ'.code -> { key.add(115); key.add(115) }
                    // a decomposed umlaut, "u" followed by a combining diaeresis
                    scalar == 0x308 && key.last() in intArrayOf(97, 111, 117) -> key.add(101)
                    else -> {
                        if (scalar < 128 || !Character.isAlphabetic(scalar)) continue
                        val lowered = String(Character.toChars(scalar)).lowercase()
                        val folded = Normalizer.normalize(lowered, Normalizer.Form.NFD)
                        var inner = 0
                        while (inner < folded.length) {
                            val part = folded.codePointAt(inner)
                            inner += Character.charCount(part)
                            // combining marks are what the decomposition split off: drop them
                            val isMark = Character.getType(part).let {
                                it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() ||
                                    it == Character.ENCLOSING_MARK.toInt()
                            }
                            if (!isMark && Character.isAlphabetic(part)) key.add(part)
                        }
                    }
                }
            }
            return key.toIntArray()
        }

        /**
         * Cologne phonetics: a sound code built for German names, so "Meier" and "Mayr" or
         * "Kopper" and "Copper" get the same code.
         */
        fun colognePhonetics(word: String): String = cologneCode(matchKey(word)).joinToString("")

        /* The code the matcher compares: Cologne phonetics, except that a "w" after a vowel and
           before a consonant or the end is read as part of the vowel. That is how English names
           ("Shaw", "Brown") and recognizer spellings like "Clawd" sound, and northern German
           names too ("Pankow"). Plain Cologne codes would hear an extra "v" there. */
        private fun soundCode(key: IntArray): IntArray {
            val letters = IntArrayBuilder(key.size)
            for (index in key.indices) {
                val letter = key[index]
                val next = if (index + 1 < key.size) key[index + 1] else 0
                if (letter == 119 && letters.size > 0 && VOWELS.contains(letters.last()) && !VOWELS.contains(next)) continue // w
                letters.add(letter)
            }
            return cologneCode(letters.toIntArray())
        }

        /* Letters map to digits by sound (vowels 0, b/p 1, d/t 2, f/v/w 3, g/k/q 4, l 5, m/n 6,
           r 7, s/z 8; c, d, t, p and x depend on their neighbours, h is silent). Repeated digits
           count once and vowels only at the start. Letters outside a-z and digits are skipped.
           Umlauts arrive spelled out (ä -> ae), which only departs from the published rules for
           a "c" right before an umlaut. */
        private fun cologneCode(key: IntArray): IntArray {
            val letters = key.filter { it in 97..122 }
            val code = IntArrayBuilder(letters.size)
            var lastDigit = -1
            fun emit(digit: Int) {
                if (digit != lastDigit && (digit != 0 || code.size == 0)) code.add(digit)
                lastDigit = digit
            }

            for (index in letters.indices) {
                // 0 stands for "no letter" and is in none of the sets.
                val previous = if (index > 0) letters[index - 1] else 0
                val next = if (index + 1 < letters.size) letters[index + 1] else 0

                when (letters[index].toChar()) {
                    'a', 'e', 'i', 'j', 'o', 'u', 'y' -> emit(0)
                    'b' -> emit(1)
                    'p' -> emit(if (next == 104) 3 else 1) // h
                    'd', 't' -> emit(if (CSZ.contains(next)) 8 else 2)
                    'f', 'v', 'w' -> emit(3)
                    'g', 'k', 'q' -> emit(4)
                    'c' -> {
                        val hard = if (index == 0) AHKLOQRUX.contains(next)
                        else !SZ.contains(previous) && AHKOQUX.contains(next)
                        emit(if (hard) 4 else 8)
                    }
                    'x' -> {
                        if (!CKQ.contains(previous)) emit(4)
                        emit(8)
                    }
                    'l' -> emit(5)
                    'm', 'n' -> emit(6)
                    'r' -> emit(7)
                    's', 'z' -> emit(8)
                    else -> Unit // h
                }
            }
            return code.toIntArray()
        }

        /* The neighbour sets of the Cologne rules as bit masks over a-z, cheap to test. */
        private class LetterSet(letters: String) {
            private val mask: Int = letters.fold(0) { mask, letter -> mask or (1 shl (letter.code - 97)) }
            fun contains(letter: Int): Boolean = letter in 97..122 && (mask shr (letter - 97)) and 1 == 1
        }

        private val VOWELS = LetterSet("aeiouy")
        private val CSZ = LetterSet("csz")
        private val SZ = LetterSet("sz")
        private val CKQ = LetterSet("ckq")
        private val AHKOQUX = LetterSet("ahkoqux")
        private val AHKLOQRUX = LetterSet("ahkloqrux")

        /**
         * Optimal string alignment distance (Damerau-Levenshtein): insertions, deletions,
         * substitutions and swaps of two neighbouring characters cost 1 each.
         */
        fun editDistance(lhs: String, rhs: String): Int =
            editDistance(lhs.codePoints().toArray(), rhs.codePoints().toArray())

        /* Stops early and returns `limit + 1` once the distance is certain to exceed `limit`. */
        private fun editDistance(a: IntArray, b: IntArray, limit: Int = Int.MAX_VALUE - 1): Int {
            if (a.isEmpty() || b.isEmpty()) return max(a.size, b.size)
            if (abs(a.size - b.size) > limit) return limit + 1

            // Three rows of the table: two rows up (for swaps), previous, current.
            val width = b.size + 1
            var twoRowsUp = IntArray(width)
            var previous = IntArray(width) { it }
            var current = IntArray(width)
            for (i in 1..a.size) {
                current[0] = i
                var rowMinimum = i
                for (j in 1 until width) {
                    val substitution = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                    var value = min(min(previous[j] + 1, current[j - 1] + 1), substitution)
                    if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                        value = min(value, twoRowsUp[j - 2] + 1)
                    }
                    current[j] = value
                    rowMinimum = min(rowMinimum, value)
                }
                if (rowMinimum > limit) return limit + 1
                val recycled = twoRowsUp
                twoRowsUp = previous
                previous = current
                current = recycled
            }
            return previous[b.size]
        }

        // --- Filler words ---

        /* Hesitation sounds that are no word in any language, removed whatever the language.
           They also cover German, whose remaining candidates are all real words: "um" (um 10 Uhr),
           "eh" (das ist eh egal), "mhm" and "mh" (yes), "ah", "oh", "na" and "hä" (they carry
           meaning). "ähem" is left out too, people write it on purpose. */
        private val fillerSounds: Set<String> = setOf("äh", "ähm", "äm", "öh", "öhm", "ehm", "uhm", "hm")

        /* Sounds that are fillers in one language but words elsewhere: "um" is a German
           preposition, "uh" an interjection in some languages. English "er" stays everywhere,
           it is a German pronoun and "ER" a hospital ward; "eh" stays as in "nice, eh?". */
        private val fillerWordsByLanguage: Map<String, Set<String>> = mapOf(
            "en" to setOf("uh", "um", "erm"),
        )

        /** The language setting that means "detect per transcript". */
        const val automaticLanguage: String = "auto"

        /**
         * The language code the language-dependent steps work with: the setting as given, or
         * for [automaticLanguage] "en" when the text reads as English, "de" otherwise. Only
         * these two have rules of their own, and on a short dictation a recognizer guesses
         * freely, so everything else counts as German.
         */
        fun resolvedLanguage(
            language: String,
            text: String,
            languageGuesser: LanguageGuesser = LanguageGuesser.default,
        ): String {
            if (languageCode(language) != automaticLanguage) return language
            return if (languageGuesser.isEnglish(text)) "en" else "de"
        }

        private fun languageCode(language: String): String = language.lowercase().takeWhile { it.isLetter() }

        /**
         * Removes whole-word hesitation sounds, ignoring case and stretched letters ("Ähhm",
         * "HMMM"), together with a comma right after them. [normalize] tidies the rest.
         */
        fun removeFillerWords(
            text: String,
            language: String,
            languageGuesser: LanguageGuesser = LanguageGuesser.default,
        ): String {
            // Callers resolve "auto" via resolvedLanguage; this handles a direct call as well.
            val code = languageCode(resolvedLanguage(language, text, languageGuesser))
            val fillers = fillerSounds + (fillerWordsByLanguage[code] ?: emptySet())

            val result = StringBuilder()
            var position = 0
            var removedAny = false
            for (token in tokenize(text)) {
                if (!token.hasCore) continue
                val word = text.substring(token.coreStart, token.coreEnd)
                if (!word.all { it.isLetter() } || withoutRepeatedLetters(word.lowercase()) !in fillers) continue
                var end = token.coreEnd
                if (end < text.length && text[end] == ',') end++
                result.append(text, position, token.coreStart)
                position = end
                removedAny = true
            }
            if (!removedAny) return text
            result.append(text, position, text.length)
            return result.toString()
        }

        private fun withoutRepeatedLetters(word: String): String {
            val result = StringBuilder()
            for (character in word) {
                if (result.isEmpty() || character != result.last()) result.append(character)
            }
            return result.toString()
        }

        // --- Normalization ---

        /**
         * "ich ich ich ich glaube" -> "ich glaube": three or more equal words in a row (case and
         * punctuation ignored) are a stutter. The first one stays with its case, the last one
         * hands over its punctuation. Two in a row are valid German ("das das"), and a sentence
         * end in between means deliberate repetition ("Nein. Nein. Nein.").
         */
        fun collapseStutters(text: String): String {
            val tokens = tokenize(text)
            val words = tokens.map { token ->
                text.substring(token.coreStart, token.coreEnd).filter { it.isLetter() }.lowercase()
            }

            val result = StringBuilder()
            var position = 0
            var collapsedAny = false
            var first = 0
            while (first < tokens.size) {
                var last = first
                while (words[first].isNotEmpty() && last + 1 < tokens.size && words[last + 1] == words[first] &&
                    !endsSentence(tokens[last], text)
                ) {
                    last++
                }
                if (last - first >= 2) {
                    result.append(text, position, tokens[first].coreEnd)
                    position = tokens[last].coreEnd
                    collapsedAny = true
                }
                first = last + 1
            }
            if (!collapsedAny) return text
            result.append(text, position, text.length)
            return result.toString()
        }

        private fun endsSentence(token: Token, text: String): Boolean {
            val trailing = text.substring(token.coreEnd, token.end)
            // An ellipsis is a pause inside the sentence, which is where stutters happen.
            if (trailing.endsWith("...") || trailing.endsWith("…")) return false
            return trailing.any { it in ".!?" }
        }

        private val spaceBeforePunctuation = Regex("""[ \t]+([,.])""")
        private val repeatedCommas = Regex(""",{2,}""")
        private val leadingPunctuation = Regex("""^[,. \t]+""")
        private val repeatedSpaces = Regex("""[ \t]{2,}""")

        fun normalize(text: String, capitalizeFirstLetterLike: String): String {
            var result = collapseStutters(text)
            // Remove orphaned punctuation left behind by filler removal (", , ok" -> ", ok").
            result = spaceBeforePunctuation.replace(result) { it.groupValues[1] }
            result = repeatedCommas.replace(result, ",")
            result = leadingPunctuation.replace(result, "")
            result = repeatedSpaces.replace(result, " ")
            result = result.trim { isWhitespace(it.code) }

            // An e-mail address at the start stays lowercase.
            val firstWord = result.takeWhile { !isWhitespace(it.code) }
            val originalFirstLetter = capitalizeFirstLetterLike.firstOrNull { it.isLetter() }
            if (originalFirstLetter != null && originalFirstLetter.isUpperCase() && !firstWord.contains('@') &&
                result.isNotEmpty() && result.first().isLowerCase()
            ) {
                result = result.first().uppercase() + result.substring(1)
            }
            return result
        }

        // --- Tokens ---

        /* Text between whitespace, with the word inside it (core, first to last letter or
           digit) kept apart from the punctuation around it, so edits never move a comma,
           period or bracket. Offsets are UTF-16 indices into the text. */
        private class Token(
            val start: Int,
            val end: Int,
            /* Empty (coreStart == coreEnd) when the token has no letter or digit, like a lone dash. */
            val coreStart: Int,
            val coreEnd: Int,
            val followsLineBreak: Boolean,
        ) {
            val hasCore: Boolean get() = coreEnd > coreStart
            val hasLeadingPunctuation: Boolean get() = coreStart > start
            val hasTrailingPunctuation: Boolean get() = coreEnd < end
        }

        private fun isWhitespace(codePoint: Int): Boolean =
            Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)

        private fun isNewline(codePoint: Int): Boolean =
            codePoint == 0x0A || codePoint == 0x0D || codePoint == 0x0B || codePoint == 0x0C ||
                codePoint == 0x85 || codePoint == 0x2028 || codePoint == 0x2029

        private fun isCombiningMark(codePoint: Int): Boolean = when (Character.getType(codePoint)) {
            Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt() -> true
            else -> false
        }

        private fun tokenize(text: String): List<Token> {
            val tokens = mutableListOf<Token>()
            var index = 0
            var sawLineBreak = false
            while (index < text.length) {
                val codePoint = text.codePointAt(index)
                if (isWhitespace(codePoint)) {
                    sawLineBreak = sawLineBreak || isNewline(codePoint)
                    index += Character.charCount(codePoint)
                    continue
                }
                val start = index
                var coreStart = -1
                var coreEnd = start
                while (index < text.length) {
                    val current = text.codePointAt(index)
                    if (isWhitespace(current)) break
                    val next = index + Character.charCount(current)
                    // a combining mark belongs to the letter before it (Swift sees one character)
                    val extendsCore = isCombiningMark(current) && coreStart >= 0 && coreEnd == index
                    if (Character.isLetterOrDigit(current) || extendsCore) {
                        if (coreStart < 0) coreStart = index
                        coreEnd = next
                    }
                    index = next
                }
                tokens += if (coreStart >= 0) Token(start, index, coreStart, coreEnd, sawLineBreak)
                else Token(start, index, start, start, sawLineBreak)
                sawLineBreak = false
            }
            return tokens
        }
    }
}

/* A growable int list without boxing; the matcher builds many short keys. */
private class IntArrayBuilder(capacity: Int) {
    private var values = IntArray(max(capacity, 4))
    var size = 0
        private set

    fun add(value: Int) {
        if (size == values.size) values = values.copyOf(size * 2)
        values[size++] = value
    }

    fun last(): Int = if (size > 0) values[size - 1] else -1

    fun toIntArray(): IntArray = values.copyOf(size)
}
