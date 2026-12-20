package com.gesturemate.app

import kotlin.math.abs

/**
 * Has the phone lain still for [stillMs]? Fed the accelerometer's magnitude. Still means it has
 * stayed within [maxDev] m/s² of the phone's own resting value the whole time: accelerometers are
 * often off by a few tenths, differently in each orientation, so gravity itself is no yardstick.
 * Awake mode uses it to let the phone sleep on a table or nightstand.
 *
 * The resting value is the mean over the first [seedMs] of a quiet stretch (one whose readings
 * stay within 2 × [maxDev] of each other). It must lie within [restBand] of standard gravity: free
 * fall or a vehicle's pull isn't rest. Any bigger movement starts a new stretch, and the clock
 * with it, from that sample.
 *
 * Times are in ms, on one clock (the sensor's). Not thread-safe: use it from one thread.
 */
class StillnessTracker(
    private val stillMs: Long = 15 * 60_000L,
    private val maxDev: Float = 0.35f,
    private val seedMs: Long = 2_000L,
    private val restBand: Float = 1.5f,
) {
    /** Since when it has been quiet: the start of the stretch, [UNSET] until a [reset] or the first sample. */
    private var since = UNSET

    // The resting value being measured, over the first [seedMs] of the stretch.
    private var seedSum = 0.0
    private var seedCount = 0
    private var seedMin = Float.MAX_VALUE
    private var seedMax = -Float.MAX_VALUE

    /** The phone's resting magnitude in this stretch, once measured; null while measuring. */
    var restingValue: Float? = null
        private set

    /** True once the phone has been still for [stillMs], up to and including [tMs]. */
    fun onSample(tMs: Long, magnitude: Float): Boolean {
        if (since == UNSET) startStretch(tMs)
        val rest = restingValue
        if (rest == null) {
            seedMin = minOf(seedMin, magnitude)
            seedMax = maxOf(seedMax, magnitude)
            if (seedMax - seedMin > 2 * maxDev) {
                // Moving while measuring: measure again from this sample.
                startStretch(tMs)
                seedMin = magnitude
                seedMax = magnitude
            }
            seedSum += magnitude
            seedCount++
            if (tMs - since < seedMs) return false
            val mean = (seedSum / seedCount).toFloat()
            if (abs(mean - GRAVITY) > restBand) {
                startStretch(tMs) // not resting, whatever it is
                return false
            }
            restingValue = mean
        } else if (abs(magnitude - rest) > maxDev) {
            startStretch(tMs)
            seedMin = magnitude
            seedMax = magnitude
            seedSum = magnitude.toDouble()
            seedCount = 1
            return false
        }
        return tMs - since >= stillMs
    }

    /** Starts a new stretch at [tMs], as if the phone had just been put down. */
    fun reset(tMs: Long) = startStretch(tMs)

    private fun startStretch(tMs: Long) {
        since = tMs
        restingValue = null
        seedSum = 0.0
        seedCount = 0
        seedMin = Float.MAX_VALUE
        seedMax = -Float.MAX_VALUE
    }

    private companion object {
        const val GRAVITY = 9.80665f
        const val UNSET = Long.MIN_VALUE
    }
}
