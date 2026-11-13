/*
 * Regexes.kt
 * Helpers that make java.util.regex behave like the ICU regular expressions the Swift
 * originals were written for (NSRegularExpression).
 */
package io.github.darthigi.dictatedroid.text

import java.util.regex.Pattern

/* Compiles an ICU-style pattern. UNICODE_CHARACTER_CLASS makes \b, \w and \d Unicode-aware on
   the JVM, as they always are in ICU (and on Android, whose regex engine is ICU). */
internal fun icu(pattern: String, ignoreCase: Boolean = false, multiline: Boolean = false): Regex {
    var flags = Pattern.UNICODE_CHARACTER_CLASS
    if (ignoreCase) flags = flags or Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    if (multiline) flags = flags or Pattern.MULTILINE
    return Pattern.compile(pattern, flags).toRegex()
}
