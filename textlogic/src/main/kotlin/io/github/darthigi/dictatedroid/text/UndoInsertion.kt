/*
 * UndoInsertion.kt
 * Decides whether a rewritten dictation can still be swapped for its word-for-word text.
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

package io.github.darthigi.dictatedroid.text


/*
 * UndoInsertion object
 * After a writing mode has put its text into a field, one tap may replace it with what was
 * actually said. That is only safe while the inserted text still stands right before the cursor:
 * once the user has typed, deleted or moved on, nothing is touched.
 */
object UndoInsertion {

    /**
     * @param textBeforeCursor what the field holds right before the cursor (at least as long as
     *        [inserted] if the field has that much), or null when the field cannot be read
     * @param inserted the text the keyboard put there
     */
    fun canReplace(textBeforeCursor: CharSequence?, inserted: String): Boolean =
        inserted.isNotEmpty() && textBeforeCursor != null && textBeforeCursor.endsWith(inserted)
}
