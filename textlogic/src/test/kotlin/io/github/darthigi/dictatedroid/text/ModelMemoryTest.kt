package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ModelMemoryTest {
    private val gb = 1024L * 1024 * 1024
    private val gemma4b = (2.49 * gb).toLong()

    /* 0.2.0 refused this on a Pixel 8 Pro because little memory was "available" at that moment.
       The momentary figure is not an input any more. */
    @Test
    fun aFourBModelLoadsOnATwelveGigabytePhone() {
        assertTrue(ModelMemory.canLoad(gemma4b, (11.2 * gb).toLong(), lowMemory = false))
    }

    @Test
    fun itAlsoLoadsOnEightAndIsTriedOnSix() {
        assertTrue(ModelMemory.canLoad(gemma4b, (7.4 * gb).toLong(), lowMemory = false))
        assertTrue(ModelMemory.canLoad(gemma4b, (5.5 * gb).toLong(), lowMemory = false))
    }

    @Test
    fun aModelLargerThanHalfTheDeviceIsRefused() {
        assertFalse(ModelMemory.canLoad((4.54 * gb).toLong(), (5.5 * gb).toLong(), lowMemory = false))
        assertFalse(ModelMemory.canLoad(gemma4b, (3.7 * gb).toLong(), lowMemory = false))
    }

    @Test
    fun anAcuteShortageRefuses() {
        assertFalse(ModelMemory.canLoad(gemma4b, (11.2 * gb).toLong(), lowMemory = true))
    }

    @Test
    fun nonsenseSizesAreRefused() {
        assertFalse(ModelMemory.canLoad(0, 8 * gb, lowMemory = false))
        assertFalse(ModelMemory.canLoad(gemma4b, 0, lowMemory = false))
    }
}
