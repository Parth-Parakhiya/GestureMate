package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Re-registering sensors keeps the detectors' state unless a sensor type starts after being
 * absent: swapping the wake-up and normal sensor of one type, or changing its rate, must not
 * wipe a chop in progress.
 */
class MotionRegistrationTest {
    private val A = 1; private val G = 4; private val P = 8 // Sensor.TYPE_* values

    @Test fun typesStartingIgnoresWakeUpSwap() {
        val on = setOf(RegKey(A, false, 10_000, 0))
        val off = setOf(RegKey(A, true, 10_000, 100_000))
        assertEquals(emptySet<Int>(), typesStarting(on, off))
        assertEquals(emptySet<Int>(), typesStarting(off, on))
    }

    @Test fun typesStartingIgnoresRateChange() =
        assertEquals(emptySet<Int>(), typesStarting(setOf(RegKey(A, false, 50_000, 0)), setOf(RegKey(A, false, 10_000, 0))))

    @Test fun typesStartingReportsNewType() {
        assertEquals(setOf(A), typesStarting(emptySet(), setOf(RegKey(A, true, 10_000, 100_000))))
        assertEquals(setOf(G), typesStarting(setOf(RegKey(A, false, 10_000, 0)), setOf(RegKey(A, false, 10_000, 0), RegKey(G, false, 10_000, 0))))
    }

    @Test fun proximityAloneDoesNotCountAsAccel() =
        assertEquals(setOf(P), typesStarting(setOf(RegKey(A, false, 10_000, 0)), setOf(RegKey(A, false, 10_000, 0), RegKey(P, false, 200_000, 0))))
}
