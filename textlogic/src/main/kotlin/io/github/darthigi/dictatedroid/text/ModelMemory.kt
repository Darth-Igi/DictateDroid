/*
 * ModelMemory.kt
 * Decides whether a language model of a given size may be loaded on a device.
 */
package io.github.darthigi.dictatedroid.text

/**
 * The decision looks at the size of the device, not at the memory Android reports as
 * "available" at the moment. That figure is small on any phone in normal use: Android fills
 * memory with background apps and frees it only on demand. The model is also mapped from its
 * file, so its pages can be dropped and re-read by the system at any time. Version 0.2.0 asked
 * for "available >= model size + 600 MB" and refused a 2.5 GB model on a 12 GB phone.
 *
 * What cannot be known in advance: when a model really is too large, Android ends the process
 * without an error. This rule only keeps away the cases that have no chance.
 */
object ModelMemory {
    /** A model file may take up to this share of the device's total memory. */
    const val MAX_SHARE_OF_TOTAL: Double = 0.5

    /**
     * @param modelBytes size of the model file
     * @param totalBytes total memory of the device as Android reports it
     * @param lowMemory true while Android signals an acute shortage (after the caller freed what it could)
     */
    fun canLoad(modelBytes: Long, totalBytes: Long, lowMemory: Boolean): Boolean {
        if (modelBytes <= 0 || totalBytes <= 0) return false
        if (lowMemory) return false
        return modelBytes <= totalBytes * MAX_SHARE_OF_TOTAL
    }
}
