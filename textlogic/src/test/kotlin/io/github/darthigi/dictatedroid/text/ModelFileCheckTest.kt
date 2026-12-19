package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ModelFileCheckTest {

    private val gemma = ModelFileCheck.KnownModel(
        "882e8d2db44dc554fb0ea5077cb7e4bc49e7342a1f0da57901c0802ea21a0863", "gemma-3-4b-it-Q4_K_M.gguf", 2_489_757_856L, "Gemma"
    )
    private val known = listOf(gemma)
    private val other = "8b99685e7c034de6" + "0".repeat(48)

    @Test
    fun thePublishedFileIsOk() {
        assertEquals(ModelFileCheck.Verdict.Ok(gemma), ModelFileCheck.judge("whatever.gguf", 1L, gemma.checksum, known))
    }

    @Test
    fun aShorterFileOfThatNameIsIncomplete() {
        assertEquals(ModelFileCheck.Verdict.Incomplete(1_000_000_000L, gemma), ModelFileCheck.judge("gemma-3-4b-it-Q4_K_M.gguf", 1_000_000_000L, other, known))
    }

    @Test
    fun theRightNameAndSizeWithOtherContentsIsDamaged() {
        assertEquals(ModelFileCheck.Verdict.Damaged(gemma), ModelFileCheck.judge("gemma-3-4b-it-Q4_K_M.gguf", gemma.bytes, other, known))
        // a renamed copy of exactly that size too
        assertEquals(ModelFileCheck.Verdict.Damaged(gemma), ModelFileCheck.judge("modell.gguf", gemma.bytes, other, known))
    }

    @Test
    fun copiesNumberedByTheBrowserAreRecognized() {
        assertEquals(ModelFileCheck.Verdict.Damaged(gemma), ModelFileCheck.judge("gemma-3-4b-it-Q4_K_M (1).GGUF", gemma.bytes, other, known))
        assertTrue(ModelFileCheck.judge("Gemma-3-4b-it-Q4_K_M-2.gguf", 5L, other, known) is ModelFileCheck.Verdict.Incomplete)
    }

    @Test
    fun anotherModelIsUnknown() {
        assertEquals(ModelFileCheck.Verdict.Unknown, ModelFileCheck.judge("qwen3-4b-Q4_K_M.gguf", 2_500_000_000L, other, known))
        // without a checksum yet nothing can be said
        assertEquals(ModelFileCheck.Verdict.Unknown, ModelFileCheck.judge("gemma-3-4b-it-Q4_K_M.gguf", gemma.bytes, null, known))
    }
}
