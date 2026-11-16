/*
 * CoreSelection.kt
 * Picks the fast processor cores of a phone from their maximum frequencies.
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

package io.github.darthigi.dictatedroid.text


/*
 * CoreSelection object
 * Phones mix fast and slow cores. A computation spread over both waits for the slow ones, so the
 * language model can be bound to the fast cores.
 */
object CoreSelection {

    /**
     * The numbers of the fast cores: all cores except the group with the lowest maximum frequency.
     * Empty when there is nothing to choose: all cores alike, a frequency unknown (null or not
     * positive), or fewer than two fast cores left.
     *
     * @param maxFrequencies the maximum frequency of core 0, 1, 2, … in any one unit
     */
    fun fastCores(maxFrequencies: List<Long?>): List<Int> {
        if (maxFrequencies.any { it == null || it <= 0L }) return emptyList()
        val slowest: Long = maxFrequencies.filterNotNull().minOrNull() ?: return emptyList()
        val fast: List<Int> = maxFrequencies.indices.filter { index -> maxFrequencies[index]!! > slowest }
        return if (fast.size >= 2) fast else emptyList()
    }
}
