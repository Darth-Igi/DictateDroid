/*
 * TranscriptProcessor.kt
 * Implements the TranscriptProcessor object
 * A TranscriptProcessor is the single seam between a produced transcript and the text committed to the field
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid


/*
 * TranscriptProcessor object
 */
object TranscriptProcessor {

    /* Processes a raw transcript before it is committed to the focused field.
       V1: pass-through — returns the input unchanged. This is the single insertion
       seam for V2 post-processing (punctuation, formatting, translation): add
       transforms here, nowhere else. */
    fun process(transcript: String): String = transcript

}
