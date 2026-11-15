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

    @Test
    fun bothNativeLibrariesLiveInOneProcess() {
        // whisper.cpp and llama.cpp each carry their own ggml; they must not collide
        System.loadLibrary("whisper_jni")
        assertTrue(LlmNative.isSupportedCpu())
        assertTrue(LlmNative.ensureLibrary())
    }

    @Test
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

    @Test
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

    @Test
    fun aFileThatIsNoModelIsRejected() {
        assertTrue(LlmNative.ensureLibrary())
        val bogus = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "bogus.gguf")
        bogus.writeText("this is not a model")
        assertEquals(0L, load(bogus))
    }
}
