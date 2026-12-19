package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class InstructionCacheTest {

    private val gemma = "882e8d2db44dc554fb0ea5077cb7e4bc49e7342a1f0da57901c0802ea21a0863"

    @Test
    fun theSameInstructionOfTheSameModelGivesTheSameFile() {
        assertEquals(InstructionCache.fileName(gemma, "Sauber"), InstructionCache.fileName(gemma.uppercase(), "Sauber"))
        assertTrue(InstructionCache.fileName(gemma, "Sauber").startsWith("882e8d2db44dc554-"))
    }

    @Test
    fun anotherInstructionOrModelGivesAnotherFile() {
        // one more term in the dictionary changes the instruction text
        assertNotEquals(InstructionCache.fileName(gemma, "Sauber"), InstructionCache.fileName(gemma, "Sauber\nBegriffe: Anna"))
        assertNotEquals(InstructionCache.fileName(gemma, "Sauber"), InstructionCache.fileName("0".repeat(64), "Sauber"))
    }

    @Test
    fun filesOfAnotherModelGo() {
        val current = InstructionCache.fileName(gemma, "Sauber")
        val other = InstructionCache.fileName("1".repeat(64), "Sauber")
        assertEquals(listOf(other), InstructionCache.toDelete(mapOf(current to 5L, other to 9L), current))
    }

    @Test
    fun theOldestBeyondFourGo() {
        val names = (1..6).associate { InstructionCache.fileName(gemma, "Modus $it") to it.toLong() }
        val current = InstructionCache.fileName(gemma, "Modus 1")
        // current stays although it is the oldest; of the other five the three newest stay
        val deleted = InstructionCache.toDelete(names, current)
        assertEquals(setOf(InstructionCache.fileName(gemma, "Modus 2"), InstructionCache.fileName(gemma, "Modus 3")), deleted.toSet())
    }

    @Test
    fun otherFilesAreLeftAlone() {
        val current = InstructionCache.fileName(gemma, "Sauber")
        assertEquals(emptyList(), InstructionCache.toDelete(mapOf(current to 1L, "notiz.txt" to 2L, "x.state.part" to 3L), current))
    }
}
