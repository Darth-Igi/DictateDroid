package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals

class DictationTimingsTest {

    private fun entry(n: Long, model: String = "ggml-parakeet-tdt-0.6b-v3-q8_0.bin") =
        DictationTimings.Entry(n * 1000, 0, n * 100, "Parakeet", model, "CPU NEON DOTPROD", false)

    @Test
    fun newestFirstAndAtMostFive() {
        var stored = ""
        for (n in 1L..7L) stored = DictationTimings.add(stored, entry(n))
        val read = DictationTimings.read(stored)
        assertEquals(listOf(7L, 6L, 5L, 4L, 3L), read.map { it.audioMillis / 1000 })
    }

    @Test
    fun readsBackWhatWasStored() {
        val e = DictationTimings.Entry(4200, 1300, 950, "Whisper", "ggml-small-q5_1.bin", "CPU NEON", true)
        assertEquals(listOf(e), DictationTimings.read(DictationTimings.add("", e)))
    }

    @Test
    fun aSeparatorOrLineBreakInTheModelNameCannotBreakTheList() {
        val stored = DictationTimings.add(DictationTimings.add("", entry(1, "a|b\nc")), entry(2))
        val read = DictationTimings.read(stored)
        assertEquals(2, read.size)
        assertEquals("a b c", read[1].model)
    }

    @Test
    fun unreadableLinesAreSkipped() {
        assertEquals(listOf(entry(1)), DictationTimings.read(DictationTimings.add("kaputt\n1|2", entry(1))))
        assertEquals(emptyList(), DictationTimings.read(""))
    }

    @Test
    fun aWritingModeIsKeptWithTheDictation() {
        val e = entry(9).copy(rewrite = DictationTimings.Rewrite("Sauber", 5200, 0, "FILE", 400, 4300, false))
        assertEquals(listOf(e), DictationTimings.read(DictationTimings.add("", e)))
    }

    @Test
    fun linesOfVersion040AreStillRead() {
        val read = DictationTimings.read("7600|900|700|Parakeet|ggml-parakeet-tdt-0.6b-v3-q8_0.bin|CPU NEON|0")
        assertEquals(1, read.size)
        assertEquals(null, read[0].rewrite)
    }

    @Test
    fun linesOfVersion050AreStillRead() {
        val read = DictationTimings.read("9500|0|6900|Parakeet|ggml-parakeet-tdt-0.6b-v3-q8_0.bin|CPU NEON|0|Sauber|13500|0|RESUMED|1300|3100|0")
        assertEquals(1, read.size)
        assertEquals(13500L, read[0].rewrite?.totalMillis)
        assertEquals(0L, read[0].rewrite?.waitMillis)
    }

    @Test
    fun theWaitForTheReadAheadIsKept() {
        val entry = DictationTimings.Entry(
            audioMillis = 9500, loadMillis = 0, recognitionMillis = 900, engine = "Parakeet", model = "p.bin", cpu = "CPU", failed = false,
            rewrite = DictationTimings.Rewrite("Sauber", 5000, 0, "FILE", 1300, 3100, false, waitMillis = 450)
        )
        assertEquals(450L, DictationTimings.read(DictationTimings.add("", entry))[0].rewrite?.waitMillis)
    }
}
