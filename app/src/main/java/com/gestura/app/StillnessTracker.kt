package com.gestura.app

import kotlin.math.abs

/**
 * Has the phone lain still for [stillMs]? Fed the accelerometer's magnitude: still means it has
 * stayed within [maxDev] m/s² of gravity the whole time. Any bigger movement starts the clock
 * again. Awake mode uses it to let the phone sleep on a table or nightstand.
 *
 * Times are in ms, on one clock (the sensor's). Not thread-safe: use it from one thread.
 */
class StillnessTracker(
    private val stillMs: Long = 15 * 60_000L,
    private val maxDev: Float = 0.35f,
) {
    /** Since when it has been still; [UNSET] until a [reset] or the first sample. */
    private var since = UNSET

    /** True once the phone has been still for [stillMs], up to and including [tMs]. */
    fun onSample(tMs: Long, magnitude: Float): Boolean {
        if (since == UNSET || abs(magnitude - GRAVITY) > maxDev) {
            since = tMs
            return false
        }
        return tMs - since >= stillMs
    }

    /** Starts the clock at [tMs], as if the phone had just been put down. */
    fun reset(tMs: Long) {
        since = tMs
    }

    private companion object {
        const val GRAVITY = 9.80665f
        const val UNSET = Long.MIN_VALUE
    }
}
