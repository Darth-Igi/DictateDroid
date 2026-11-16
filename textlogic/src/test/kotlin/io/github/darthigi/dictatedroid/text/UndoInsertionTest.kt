package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UndoInsertionTest {

    @Test
    fun theInsertedTextStillStandsBeforeTheCursor() {
        assertTrue(UndoInsertion.canReplace("Hallo Anna. Ich komme morgen. ", "Ich komme morgen. "))
        assertTrue(UndoInsertion.canReplace("Ich komme morgen. ", "Ich komme morgen. "))
    }

    @Test
    fun anEmojiCountsAsItIsStored() {
        assertTrue(UndoInsertion.canReplace("Bis gleich 👋 ", "Bis gleich 👋 "))
    }

    @Test
    fun typedOrDeletedSinceThen() {
        assertFalse(UndoInsertion.canReplace("Ich komme morgen. Oder", "Ich komme morgen. "))
        assertFalse(UndoInsertion.canReplace("Ich komme morgen.", "Ich komme morgen. "))
        assertFalse(UndoInsertion.canReplace("", "Ich komme morgen. "))
    }

    @Test
    fun anUnreadableFieldIsLeftAlone() {
        assertFalse(UndoInsertion.canReplace(null, "Ich komme morgen. "))
    }

    @Test
    fun nothingInsertedNothingToReplace() {
        assertFalse(UndoInsertion.canReplace("Hallo", ""))
    }
}
