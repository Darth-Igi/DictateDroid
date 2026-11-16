package io.github.darthigi.dictatedroid.text

import kotlin.test.Test
import kotlin.test.assertEquals

class CoreSelectionTest {

    @Test
    fun threeGroupsLeaveOutTheSlowest() {
        // Pixel 8 Pro: four small cores, four middle ones, one large
        val frequencies: List<Long?> = listOf(1704000, 1704000, 1704000, 1704000, 2367000, 2367000, 2367000, 2367000, 2914000)
        assertEquals(listOf(4, 5, 6, 7, 8), CoreSelection.fastCores(frequencies))
    }

    @Test
    fun twoGroups() {
        val frequencies: List<Long?> = listOf(2000000, 2000000, 2000000, 2000000, 2400000, 2400000, 2400000, 2400000)
        assertEquals(listOf(4, 5, 6, 7), CoreSelection.fastCores(frequencies))
    }

    @Test
    fun fastCoresNeedNotComeLast() {
        assertEquals(listOf(0, 1), CoreSelection.fastCores(listOf(3000000, 3000000, 1800000, 1800000)))
    }

    @Test
    fun allAlikeMeansNoChoice() {
        assertEquals(emptyList(), CoreSelection.fastCores(listOf(2000000, 2000000, 2000000, 2000000)))
    }

    @Test
    fun unknownFrequencyMeansNoChoice() {
        assertEquals(emptyList(), CoreSelection.fastCores(listOf(2000000, null, 2400000, 2400000)))
        assertEquals(emptyList(), CoreSelection.fastCores(listOf(0, 2400000, 2400000)))
        assertEquals(emptyList(), CoreSelection.fastCores(emptyList()))
    }

    @Test
    fun aSingleFastCoreIsNotEnough() {
        assertEquals(emptyList(), CoreSelection.fastCores(listOf(1800000, 1800000, 1800000, 3000000)))
    }
}
