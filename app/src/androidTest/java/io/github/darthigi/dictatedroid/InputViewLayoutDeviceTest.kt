// Runs on a device or emulator: the two rows of writing modes must fit a narrow phone (360 dp, like a
// Pixel 6a or Galaxy A53 with large display size) without a button running off the edge or a label cut short.
package io.github.darthigi.dictatedroid

import android.content.res.Configuration
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.button.MaterialButton
import io.github.darthigi.dictatedroid.ui.InputViewLayoutHolder
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InputViewLayoutDeviceTest {

    private fun measuredAt(widthDp: Int, language: String): InputViewLayoutHolder {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val base = instrumentation.targetContext
        val configuration = Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
        val context = base.createConfigurationContext(configuration)
        lateinit var holder: InputViewLayoutHolder
        instrumentation.runOnMainSync {
            holder = InputViewLayoutHolder(context)
            holder.modeRowVerbatim.visibility = View.VISIBLE
            holder.modeSwitcher.visibility = View.VISIBLE
            val width = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, widthDp.toFloat(), context.resources.displayMetrics).toInt()
            holder.rootView.layoutParams = ViewGroup.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            holder.rootView.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            holder.rootView.layout(0, 0, width, holder.rootView.measuredHeight)
        }
        return holder
    }

    private fun assertFits(holder: InputViewLayoutHolder) {
        val width = holder.rootView.width
        val row = holder.modeSwitcher
        assertTrue("row of modes ${row.left}..${row.right} outside 0..$width", row.left >= 0 && row.right <= width)
        listOf(holder.modeButtonClean, holder.modeButtonCalm, holder.modeButtonCalmInformal, holder.modeButtonEmoji, holder.modeButtonVerbatim)
            .forEach { button: MaterialButton ->
                val layout = button.layout
                assertTrue("${button.text} not laid out", layout != null)
                for (line in 0 until layout.lineCount) assertEquals("${button.text} cut short", 0, layout.getEllipsisCount(line))
                assertEquals("${button.text} wraps", 1, layout.lineCount)
            }
        // the word-for-word row sits above the others
        assertTrue(holder.modeRowVerbatim.bottom <= holder.modeSwitcher.top)
    }

    @Test
    fun theModesFitANarrowPhoneInGerman() = assertFits(measuredAt(360, "de"))

    @Test
    fun theModesFitANarrowPhoneInEnglish() = assertFits(measuredAt(360, "en"))
}
