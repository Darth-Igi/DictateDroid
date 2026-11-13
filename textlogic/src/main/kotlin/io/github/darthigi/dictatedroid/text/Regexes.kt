/*
 * Regexes.kt
 * Helpers that make java.util.regex behave like the ICU regular expressions the Swift
 * originals were written for (NSRegularExpression), on the JVM and on Android alike.
 */
package io.github.darthigi.dictatedroid.text

import java.util.regex.Pattern

/* On the JVM \b, \w, \d and \s only know ASCII unless UNICODE_CHARACTER_CLASS is set. Android's
   regex engine is ICU, where they are always Unicode-aware — and Android *rejects* that flag with
   an IllegalArgumentException. So the flag is used only where the runtime accepts it. */
fun unicodeClassFlag(compile: (String, Int) -> Unit = { pattern, flags -> Pattern.compile(pattern, flags) }): Int =
    try {
        compile("a", Pattern.UNICODE_CHARACTER_CLASS)
        Pattern.UNICODE_CHARACTER_CLASS
    } catch (_: IllegalArgumentException) {
        0
    } catch (_: UnsupportedOperationException) {
        0
    }

private val baseFlags: Int = unicodeClassFlag()

/* Compiles an ICU-style pattern with Unicode-aware character classes and word boundaries. */
fun icu(pattern: String, ignoreCase: Boolean = false, multiline: Boolean = false): Regex {
    var flags = baseFlags
    if (ignoreCase) flags = flags or Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    if (multiline) flags = flags or Pattern.MULTILINE
    return Pattern.compile(pattern, flags).toRegex()
}
