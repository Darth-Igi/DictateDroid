/*
 * SensitiveField.kt
 * Decides from an editor's input type whether the keyboard may read the text around the cursor.
 */
package io.github.darthigi.dictatedroid.text

/**
 * Password fields are never read: no text before or after the cursor, no fitting, no context
 * for a language model. The same holds when the app asks keyboards not to learn from the
 * field (incognito tabs, private chats).
 *
 * A pure function over the two integers of android.view.inputmethod.EditorInfo, so it can be
 * unit-tested here. The constants are the documented values of android.text.InputType and
 * android.view.inputmethod.EditorInfo, which are part of Android's stable public API.
 */
object SensitiveField {
    private const val TYPE_MASK_CLASS = 0x0000000f
    private const val TYPE_MASK_VARIATION = 0x00000ff0
    private const val TYPE_CLASS_TEXT = 0x00000001
    private const val TYPE_CLASS_NUMBER = 0x00000002
    private const val TYPE_TEXT_VARIATION_PASSWORD = 0x00000080
    private const val TYPE_TEXT_VARIATION_VISIBLE_PASSWORD = 0x00000090
    private const val TYPE_TEXT_VARIATION_WEB_PASSWORD = 0x000000e0
    private const val TYPE_NUMBER_VARIATION_PASSWORD = 0x00000010
    private const val IME_FLAG_NO_PERSONALIZED_LEARNING = 0x01000000

    fun isSensitive(inputType: Int, imeOptions: Int): Boolean {
        if (imeOptions and IME_FLAG_NO_PERSONALIZED_LEARNING != 0) return true
        val variation = inputType and TYPE_MASK_VARIATION
        return when (inputType and TYPE_MASK_CLASS) {
            TYPE_CLASS_TEXT -> variation == TYPE_TEXT_VARIATION_PASSWORD ||
                variation == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == TYPE_TEXT_VARIATION_WEB_PASSWORD
            TYPE_CLASS_NUMBER -> variation == TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }
}
