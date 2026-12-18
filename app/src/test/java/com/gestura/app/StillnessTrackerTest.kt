package com.gestura.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When awake mode may let the phone sleep: after it has lain still for 15 minutes. */
class StillnessTrackerTest {
    private val g = 9.80665f

    @Test fun stillAfterFifteenMinutesUnderThreshold() {
        val s = StillnessTracker(); s.reset(0)
        assertFalse(s.onSample(14 * 60_000L, g + 0.2f))
        assertTrue(s.onSample(15 * 60_000L, g - 0.3f))
    }

    @Test fun movementRestartsTheClock() {
        val s = StillnessTracker(); s.reset(0)
        s.onSample(10 * 60_000L, g + 1.0f)
        assertFalse(s.onSample(15 * 60_000L, g))
        assertTrue(s.onSample(25 * 60_000L, g))
    }

    @Test fun resetStartsTheClockAgain() {
        val s = StillnessTracker(); s.reset(0)
        s.reset(10 * 60_000L)
        assertFalse(s.onSample(15 * 60_000L, g))
        assertTrue(s.onSample(25 * 60_000L, g))
    }
}
