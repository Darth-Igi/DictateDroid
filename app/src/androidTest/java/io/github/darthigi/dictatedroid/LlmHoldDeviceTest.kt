// Runs on a device or emulator: the language model prepared at the start of a dictation must still be loaded when
// the dictation takes longer than the idle time (0.7.0 loaded it a second time after 60 seconds of speaking), and
// must go once the dictation is over.
package io.github.darthigi.dictatedroid

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper.initPreferences
import io.github.darthigi.dictatedroid.text.WritingMode
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

class LlmHoldDeviceTest {
    private val assetName = "tiny-test-model.gguf"
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var previousUri = ""
    private var previousName = ""
    private var previousIdleMillis = 0L

    @Before
    fun selectTinyModel() {
        context.initPreferences()
        previousUri = PreferencesHelper.loadLlmModelUri()
        previousName = PreferencesHelper.loadLlmModelDisplayName()
        previousIdleMillis = LlmBridge.idleReleaseMillis
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        assumeTrue("test model asset missing", assets.list("")?.contains(assetName) == true)
        val target = File(context.cacheDir, assetName)
        assets.open(assetName).use { input -> target.outputStream().use { input.copyTo(it) } }
        PreferencesHelper.saveLlmModel(Uri.fromFile(target).toString(), assetName)
        LlmBridge.idleReleaseMillis = 300L
    }

    @After
    fun restoreModel() {
        runBlocking { LlmBridge.release() }
        LlmBridge.idleReleaseMillis = previousIdleMillis
        PreferencesHelper.saveLlmModel(previousUri, previousName)
    }

    private suspend fun goneWithin(millis: Long): Boolean {
        var waited = 0L
        while (waited < millis) {
            if (!LlmBridge.isModelLoaded()) return true
            delay(100)
            waited += 100
        }
        return false
    }

    @Test(timeout = 120_000)
    fun theModelStaysForAsLongAsTheDictationTakes() = runBlocking {
        val first = Any()
        LlmBridge.hold(first)
        LlmBridge.prepare(context, WritingMode.CLEAN, swissSpelling = false)
        assertTrue("model did not load", LlmBridge.isModelLoaded())
        delay(1500)
        assertTrue("released while the dictation was running", LlmBridge.isModelLoaded())

        // the end of an earlier dictation must not take the model from the next one
        val second = Any()
        LlmBridge.hold(second)
        LlmBridge.endHold(first)
        delay(1500)
        assertTrue("released by the earlier dictation", LlmBridge.isModelLoaded())

        LlmBridge.endHold(second)
        assertTrue("not released after the dictation", goneWithin(10_000))

        // without a dictation the idle time counts from the preparation, as before
        LlmBridge.prepare(context, WritingMode.CLEAN, swissSpelling = false)
        assertTrue("not released when idle", goneWithin(10_000))
        assertFalse(LlmBridge.isModelLoaded())
    }
}
