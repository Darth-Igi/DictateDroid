// Ported from Blitztext (BlitztextMac/Tests/SpokenTimeTests.swift), MIT License.
package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals

class SpokenTimeTest {
    private fun format(text: String, language: String = "de"): String = SpokenTime.format(text, language)

    @Test
    fun theFeedbackExample() {
        assertEquals("Der Slot ist von 16:45 bis 17:05 Uhr.", format("Der Slot ist von 16 Uhr 45 bis 17 Uhr 5."))
    }

    @Test
    fun singleTimes() {
        assertEquals("Wir treffen uns um 9:30 Uhr im Büro.", format("Wir treffen uns um 9 Uhr 30 im Büro."))
        assertEquals("Abfahrt 23:00 Uhr", format("Abfahrt 23 Uhr 0"))
        assertEquals("um 10:30 Uhr treffen wir uns", format("um 10 Uhr 30 treffen wir uns"))
    }

    @Test
    fun fullHoursAndCountsStay() {
        assertEquals("Wir treffen uns um 10 Uhr.", format("Wir treffen uns um 10 Uhr."))
        assertEquals("um 10 Uhr 3 Personen", format("um 10 Uhr 3 Personen"))
        assertEquals("um 10 Uhr 5 Minuten später", format("um 10 Uhr 5 Minuten später"))
    }

    @Test
    fun invalidValuesStay() {
        assertEquals("um 25 Uhr 10", format("um 25 Uhr 10"))
        assertEquals("um 10 Uhr 75", format("um 10 Uhr 75"))
        assertEquals("Seite 1.10 Uhr 5", format("Seite 1.10 Uhr 5"))
    }

    @Test
    fun rangeWithFullHourKeepsBothUhr() {
        assertEquals("von 16 Uhr bis 17:30 Uhr", format("von 16 Uhr bis 17 Uhr 30"))
    }

    @Test
    fun onlyGerman() {
        assertEquals("at 16 Uhr 45", format("at 16 Uhr 45", "en"))
    }
}
