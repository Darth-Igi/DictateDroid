/*
 * LanguageGuesser.kt
 * Tells German from English text without any service or model.
 *
 * Blitztext uses Apple's NaturalLanguage framework (NLLanguageRecognizer) here. There is no
 * offline equivalent on Android that does not come from Google Play services, so this is a
 * plain word-list heuristic: the share of words that are very common in each language.
 * It only has to separate German from English, which is all the callers ask.
 */
package io.github.darthigi.dictatedroid.text

/** How German and how English a text looks: each value is the share (0..1) of its words found in that language's list. */
data class LanguageScores(val german: Double, val english: Double, val words: Int)

fun interface LanguageGuesser {
    fun scores(text: String): LanguageScores

    companion object {
        /** The built-in word-list heuristic. */
        val default: LanguageGuesser = LanguageGuesser { text -> WordListLanguageGuesser.scores(text) }
    }
}

/** True when the text reads as English rather than German (what `dominantLanguage == .english` answers in the original). */
fun LanguageGuesser.isEnglish(text: String): Boolean {
    val scores = scores(text)
    return scores.english > 0.0 && scores.english > scores.german
}

internal object WordListLanguageGuesser {
    private val wordPattern = icu("""[\p{L}']+""")

    fun scores(text: String): LanguageScores {
        val words = wordPattern.findAll(text.lowercase().replace('’', '\'')).map { it.value }.toList()
        if (words.isEmpty()) return LanguageScores(0.0, 0.0, 0)
        var german = 0
        var english = 0
        for (word in words) {
            val isGerman = word in germanWords || word.any { it in "äöüß" }
            val isEnglish = word in englishWords
            // words both languages share ("in", "so", "was") say nothing
            if (isGerman && !isEnglish) german++
            if (isEnglish && !isGerman) english++
        }
        return LanguageScores(german.toDouble() / words.size, english.toDouble() / words.size, words.size)
    }

    private val germanWords: Set<String> = """
        aber alle allem allen aller alles als also am an andere anderen auch auf aus bei beim bin bis bist bitte
        da dabei dafür damit danach dann danke daran darauf darum das dass dazu dein deine deinem deinen deiner
        dem den denn der des deshalb dich die dies diese diesem diesen dieser dieses dir doch dort du durch
        ein eine einem einen einer eines einfach er erst es etwas euch euer eure
        für ganz gar geben gegen geht gehen gemacht genau gerade gern gerne gibt gut gute guten
        hab habe haben hast hat hatte hatten heute hier hin hinter ich ihm ihn ihnen ihr ihre ihrem ihren ihrer
        im immer ins ist ja jede jedem jeden jeder jetzt kann kannst kein keine keinem keinen keiner können könnte
        machen macht mal man mehr mein meine meinem meinen meiner mich mir mit morgen muss müssen
        nach nicht nichts noch nun nur ob oder ohne schon sehr sein seine seinem seinen seiner seit sich sie sind
        soll sollen sollte sondern sonst über um und uns unser unsere unserem unseren unter
        viel viele vielen vielleicht vom von vor wann war waren warum weil weiter welche wenn wer werde werden
        wie wieder will wir wird wirklich wo wollen worden wurde wurden würde zu zum zur zwar zwischen
        heißt geht's gibt's schreib treffen letzte wichtiger punkt uhr herr frau hallo liebe lieber grüße
    """.trim().split(Regex("""\s+""")).toSet()

    private val englishWords: Set<String> = """
        a about above after again against all almost also always am an and any are aren't around as at available
        back be because been before being below between both but by call can can't cannot come could couldn't
        did didn't do does doesn't doing don't done down during each either else even ever every
        few find first for from get give go going good got great had has hasn't have haven't having he her here
        hers him his how i i'd i'll i'm i've if in into is isn't it it's its just know let let's like look
        made make many may maybe me might more most much must my need never new no not nothing now
        of off on once one only or other our ours out over own please reach really right
        said same say see she should shouldn't since so some something still such sure
        take than thank thanks that that's the their theirs them then there there's these they they're thing think
        this those though through to today together tomorrow too under until up us use very
        want was wasn't way we we'll we're we've well were weren't what what's when where which while who why
        will with without won't work would wouldn't write yes yet you you're your yours yesterday
        hello dear regards meeting info way said
    """.trim().split(Regex("""\s+""")).toSet()
}
