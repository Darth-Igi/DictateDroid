// Runs on a device or emulator: proves that ggml finds and loads one of its CPU backend
// variants from the app's native library directory, that the model file header picks the
// right engine, and that Whisper and Parakeet load from a content URI and run without
// crashing. The models are whisper.cpp's toy models: they say nothing sensible, real
// recognition is checked by the host test with real models (model-tests.yml).
package io.github.darthigi.dictatedroid

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import io.github.darthigi.dictatedroid.helpers.ModelHelper
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper.initPreferences
import io.github.darthigi.dictatedroid.text.SpeechEngine
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

class SpeechRecognitionDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var previousUri = ""
    private var previousName = ""

    @Before
    fun rememberModel() {
        context.initPreferences()
        previousUri = PreferencesHelper.loadModelUri()
        previousName = PreferencesHelper.loadModelDisplayName()
    }

    @After
    fun restoreModel() {
        runBlocking { WhisperBridge.release() }
        PreferencesHelper.saveModel(previousUri, previousName)
    }

    /* Copies a test asset into the app's cache and selects it as the speech model */
    private fun select(assetName: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val available = instrumentation.context.assets.list("")?.contains(assetName) == true
        assumeTrue("test model asset missing: $assetName", available)
        val target = File(context.cacheDir, assetName)
        instrumentation.context.assets.open(assetName).use { input -> target.outputStream().use { input.copyTo(it) } }
        PreferencesHelper.saveModel(Uri.fromFile(target).toString(), assetName)
    }

    @Test(timeout = 120_000)
    fun whisperLoadsWithACpuVariantAndSurvivesSilence() {
        select("for-tests-ggml-tiny.bin")
        assertEquals(SpeechEngine.WHISPER, ModelHelper.readEngine(context))
        runBlocking {
            assertTrue("model did not load", WhisperBridge.ensureModelLoaded(context))
            assertEquals(SpeechEngine.WHISPER, WhisperBridge.loadedEngine)
            assertTrue("no CPU backend: ${WhisperBridge.cpuFeatures}", WhisperBridge.cpuFeatures!!.startsWith("CPU"))
            // the toy model has no vocabulary: whisper.cpp throws inside, which must come back as
            // a failed transcription (null), not a crash
            WhisperBridge.transcribe(FloatArray(32_000), "de")
        }
    }

    @Test(timeout = 120_000)
    fun parakeetLoadsAndTranscribes() {
        select("for-tests-ggml-parakeet-tdt.bin")
        assertEquals(SpeechEngine.PARAKEET, ModelHelper.readEngine(context))
        runBlocking {
            assertTrue("model did not load", WhisperBridge.ensureModelLoaded(context))
            assertEquals(SpeechEngine.PARAKEET, WhisperBridge.loadedEngine)
            assertNotNull("transcription failed", WhisperBridge.transcribe(FloatArray(32_000), null))
            // switching back to Whisper replaces the resident model
            select("for-tests-ggml-tiny.bin")
            assertTrue(WhisperBridge.ensureModelLoaded(context))
            assertEquals(SpeechEngine.WHISPER, WhisperBridge.loadedEngine)
        }
    }

    @Test(timeout = 120_000)
    fun aLanguageModelFileIsNoSpeechModel() {
        // the GGUF story model of the language-model test: right family, wrong kind of file
        select("tiny-test-model.gguf")
        assertNull(ModelHelper.readEngine(context))
        runBlocking { assertFalse(WhisperBridge.ensureModelLoaded(context)) }
        assertNull(WhisperBridge.loadedEngine)
    }
}
