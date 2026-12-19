// Runs on a device or emulator: proves that the language-model library loads next to the
// speech library and that a GGUF model can be loaded from a file descriptor, generate
// tokens, be cancelled and be released — on Android, not just on the build machine.
package io.github.darthigi.dictatedroid

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import io.github.darthigi.dictatedroid.llm.LlmNative
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class LlmNativeDeviceTest {
    private val assetName = "tiny-test-model.gguf"

    /* The tiny model is an asset of the test APK (downloaded by the workflow, not in the repository).
       Without it the test is skipped — and the workflow fails on any skipped test. */
    private fun modelFile(): File {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val available = instrumentation.context.assets.list("")?.contains(assetName) == true
        assumeTrue("test model asset missing", available)
        val target = File(instrumentation.targetContext.cacheDir, assetName)
        instrumentation.context.assets.open(assetName).use { input -> target.outputStream().use { input.copyTo(it) } }
        return target
    }

    private fun load(file: File): Long {
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return LlmNative.load(descriptor.detachFd(), 512, 2)
    }

    @Test(timeout = 120_000)
    fun bothNativeLibrariesLiveInOneProcess() {
        // whisper.cpp and llama.cpp each carry their own ggml; they must not collide
        System.loadLibrary("whisper_jni")
        assertTrue(LlmNative.isSupportedCpu())
        assertTrue(LlmNative.ensureLibrary())
    }

    @Test(timeout = 120_000)
    fun loadsGeneratesAndReleases() {
        val file = modelFile()
        System.loadLibrary("whisper_jni")
        assertTrue(LlmNative.ensureLibrary())
        val handle = load(file)
        assertNotEquals("model did not load", 0L, handle)
        try {
            val answer = LlmNative.generate(handle, "You tell short stories.", "Once upon a time", 24, 0.2f)
            assertNotNull("generation failed", answer)
            val stats = LlmNative.stats(handle)
            assertTrue("no prompt tokens counted", stats.promptTokens > 0)
            assertTrue("nothing generated: $stats", stats.generatedTokens in 1..24)
            // not just tokens: the tiny story model writes English words when it computes correctly,
            // and random fragments when it does not (as 0.2.1 did on a real phone)
            val story = LlmNative.generate(handle, "", "Once upon a time", 40, 0.0f)!!
            val common = setOf("the", "a", "and", "was", "to", "she", "he", "it", "day", "little", "there", "her", "his", "very", "in", "of", "said", "they", "big", "girl", "boy", "time", "one")
            val words = story.lowercase().split(Regex("[^a-z']+")).filter { it.isNotEmpty() }
            assertTrue("no sensible text: $story", words.size >= 5 && words.count { it in common } >= 2)
            assertTrue(LlmNative.promptTokens(handle, "", "Once upon a time").isNotEmpty())
            // a second request on the same handle starts from a clean context
            assertNotNull(LlmNative.generate(handle, "", "The little dog", 8, 0.0f))
            // text with an emoji crosses the JNI boundary in both directions
            assertNotNull(LlmNative.generate(handle, "", "Hallo 👋 Grüße", 4, 0.0f))
        } finally {
            LlmNative.release(handle)
        }
    }

    @Test(timeout = 120_000)
    fun aSecondRequestBuildsOnTheFirst() {
        val file = modelFile()
        assertTrue(LlmNative.ensureLibrary())
        val handle = load(file)
        assertNotEquals(0L, handle)
        try {
            val instruction = "You tell short stories about animals and children who play in the garden."
            assertNotNull(LlmNative.generate(handle, instruction, "Once upon a time", 8, 0.0f))
            assertEquals("the first request has nothing to build on", 0, LlmNative.stats(handle).reusedTokens)
            // the same instruction, another text: the instruction is not read again
            val reusing = LlmNative.generate(handle, instruction, "The little dog", 12, 0.0f)
            val stats = LlmNative.stats(handle)
            assertTrue("nothing reused: $stats", stats.reusedTokens > 0 && stats.reusedTokens < stats.promptTokens)
            // and the answer is the one an empty context gives
            val fresh = load(file)
            try {
                assertEquals(LlmNative.generate(fresh, instruction, "The little dog", 12, 0.0f), reusing)
            } finally {
                LlmNative.release(fresh)
            }
            // a failed request must not leave a state behind that the next one builds on
            assertEquals(null, LlmNative.generate(handle, instruction, "The little dog", 600, 0.0f))
            assertNotNull(LlmNative.generate(handle, instruction, "The little dog", 12, 0.0f))
        } finally {
            LlmNative.release(handle)
        }
    }

    @Test(timeout = 120_000)
    fun theInstructionCanBeReadAhead() {
        val file = modelFile()
        assertTrue(LlmNative.ensureLibrary())
        val handle = load(file)
        assertNotEquals(0L, handle)
        try {
            val instruction = "You tell short stories about animals and children who play in the garden."
            // nothing to write: the model only reads, and returns an empty answer
            assertEquals("", LlmNative.generate(handle, instruction, "", 0, 0.0f))
            val prepared = LlmNative.generate(handle, instruction, "The little dog", 12, 0.0f)
            assertTrue("nothing reused: ${LlmNative.stats(handle)}", LlmNative.stats(handle).reusedTokens > 0)
            val fresh = load(file)
            try {
                assertEquals(LlmNative.generate(fresh, instruction, "The little dog", 12, 0.0f), prepared)
            } finally {
                LlmNative.release(fresh)
            }
        } finally {
            LlmNative.release(handle)
        }
    }

    @Test(timeout = 120_000)
    fun theReadInstructionSurvivesReleasingTheModel() {
        val file = modelFile()
        assertTrue(LlmNative.ensureLibrary())
        val instruction = "You tell short stories about animals and children who play in the garden."
        val frame = "Story:"
        val state = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "instruction-test.state")
        state.delete()
        val first = load(file)
        assertNotEquals(0L, first)
        try {
            assertEquals("", LlmNative.generate(first, instruction, frame, 0, 0.0f))
            // another frame than the one read: refused, so no file can hold the wrong text
            assertTrue(!LlmNative.savePrefix(first, instruction, "Poem:", state.path))
            assertTrue(LlmNative.savePrefix(first, instruction, frame, state.path))
            assertTrue(state.length() > 0)
            // after a real request the context holds a dictation: never written to the file
            assertNotNull(LlmNative.generate(first, instruction, "Story: The little dog", 8, 0.0f))
            assertTrue(!LlmNative.savePrefix(first, instruction, frame, state.path))
        } finally {
            LlmNative.release(first)
        }

        val expected: String? = load(file).let { fresh ->
            try { LlmNative.generate(fresh, instruction, "Story: The little dog", 12, 0.0f) } finally { LlmNative.release(fresh) }
        }
        val second = load(file)
        assertNotEquals(0L, second)
        try {
            assertTrue("restore failed", LlmNative.restorePrefix(second, state.path))
            val restored = LlmNative.generate(second, instruction, "Story: The little dog", 12, 0.0f)
            assertTrue("nothing reused: ${LlmNative.stats(second)}", LlmNative.stats(second).reusedTokens > 0)
            assertEquals(expected, restored)
            // a damaged file is refused and leaves a usable model behind
            state.writeText("kaputt")
            assertTrue(!LlmNative.restorePrefix(second, state.path))
            assertEquals(expected, LlmNative.generate(second, instruction, "Story: The little dog", 12, 0.0f))
        } finally {
            LlmNative.release(second)
            state.delete()
        }
    }

    @Test(timeout = 120_000)
    fun anotherInstructionComesBackFromItsFile() {
        // switching writing modes: the model holds instruction B and gets A back from its file
        val file = modelFile()
        assertTrue(LlmNative.ensureLibrary())
        val first = "You tell short stories about animals and children who play in the garden."
        val second = "You write one sentence about the sea."
        val state = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "instruction-switch.state")
        state.delete()
        val expected: String? = load(file).let { fresh ->
            try { LlmNative.generate(fresh, first, "Story: The little dog", 12, 0.0f) } finally { LlmNative.release(fresh) }
        }
        val handle = load(file)
        assertNotEquals(0L, handle)
        try {
            assertEquals("", LlmNative.generate(handle, first, "Story:", 0, 0.0f))
            assertTrue(LlmNative.savePrefix(handle, first, "Story:", state.path))
            assertNotNull(LlmNative.generate(handle, second, "Story: The little dog", 8, 0.0f))
            assertTrue("restore on a used model failed", LlmNative.restorePrefix(handle, state.path))
            val restored = LlmNative.generate(handle, first, "Story: The little dog", 12, 0.0f)
            assertTrue("nothing reused: ${LlmNative.stats(handle)}", LlmNative.stats(handle).reusedTokens > 0)
            assertEquals(expected, restored)
        } finally {
            LlmNative.release(handle)
            state.delete()
        }
    }

    @Test(timeout = 120_000)
    fun threadPoolAndCoreBindingWork() {
        val file = modelFile()
        assertTrue(LlmNative.ensureLibrary())
        val handle = load(file)
        assertNotEquals(0L, handle)
        try {
            val plain = LlmNative.generate(handle, "", "Once upon a time", 12, 0.0f)
            assertTrue(LlmNative.configure(handle, 2, true, emptyList()))
            assertEquals(plain, LlmNative.generate(handle, "", "Once upon a time", 12, 0.0f))
            // binding may be refused by the system (then the model runs unbound), but must never break generation
            LlmNative.configure(handle, 4, true, listOf(0))
            assertEquals(plain, LlmNative.generate(handle, "", "Once upon a time", 12, 0.0f))
            // a core that does not exist
            LlmNative.configure(handle, 2, true, listOf(4000))
            assertNotNull(LlmNative.generate(handle, "", "Once upon a time", 12, 0.0f))
            assertTrue(LlmNative.configure(handle, 2, false, emptyList()))
            assertEquals(plain, LlmNative.generate(handle, "", "Once upon a time", 12, 0.0f))
        } finally {
            LlmNative.release(handle)
        }
    }

    @Test(timeout = 120_000)
    fun tooLongARequestFailsCleanly() {
        val file = modelFile()
        assertTrue(LlmNative.ensureLibrary())
        val handle = load(file)
        assertNotEquals(0L, handle)
        try {
            // 512 tokens of context cannot hold a prompt plus 600 new tokens: null, no crash
            assertEquals(null, LlmNative.generate(handle, "", "Once upon a time", 600, 0.2f))
        } finally {
            LlmNative.release(handle)
        }
    }

    @Test(timeout = 120_000)
    fun aFileThatIsNoModelIsRejected() {
        assertTrue(LlmNative.ensureLibrary())
        val bogus = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "bogus.gguf")
        bogus.writeText("this is not a model")
        assertEquals(0L, load(bogus))
    }
}
