package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When awake mode may let the phone sleep: after it has lain still for 15 minutes, measured
 * against the phone's own resting reading (accelerometers are off by a few tenths).
 */
class StillnessTrackerTest {
    private val g = 9.80665f
    private val step = 100L // 10 samples a second

    /** Feeds [rest] ± [noise] (alternating) from [from] to [to] ms; the time it first reported still, or null. */
    private fun StillnessTracker.feed(from: Long, to: Long, rest: Float, noise: Float = 0.2f): Long? {
        var stillAt: Long? = null
        var t = from
        var i = 0
        while (t <= to) {
            val m = rest + if (i++ % 2 == 0) noise else -noise
            if (onSample(t, m) && stillAt == null) stillAt = t
            t += step
        }
        return stillAt
    }

    @Test fun stillAtFifteenMinutesForABiasedAccelerometer() {
        val s = StillnessTracker(); s.reset(0)
        assertEquals(null, s.feed(0, 15 * 60_000L - step, g + 0.5f))
        assertEquals(15 * 60_000L, s.feed(15 * 60_000L, 15 * 60_000L + 10 * step, g + 0.5f))
        assertEquals(g + 0.5f, s.restingValue!!, 0.05f)
    }

    @Test fun stillForOneRestingLow() {
        val s = StillnessTracker(); s.reset(0)
        assertEquals(15 * 60_000L, s.feed(0, 16 * 60_000L, g - 0.6f))
    }

    @Test fun aJumpReseedsAndRestartsTheClock() {
        val s = StillnessTracker(); s.reset(0)
        assertEquals(null, s.feed(0, 10 * 60_000L, g))
        assertFalse(s.onSample(10 * 60_000L + step, g + 1.0f))
        val jump = 10 * 60_000L + 2 * step
        assertEquals(null, s.feed(jump, jump + 14 * 60_000L, g))
        val stillAt = s.feed(jump + 14 * 60_000L + step, jump + 16 * 60_000L, g)!!
        assertTrue("still about 15 min after the jump, was ${stillAt - jump}", stillAt - jump in 15 * 60_000L..15 * 60_000L + 2 * step)
    }

    /** Free fall, a vehicle's pull or a broken reading isn't a phone lying on a table. */
    @Test fun farFromGravityIsNeverRest() {
        val s = StillnessTracker(); s.reset(0)
        assertEquals(null, s.feed(0, 30 * 60_000L, g + 2.0f))
        assertEquals(null, s.feed(30 * 60_000L, 60 * 60_000L, g - 2.0f))
    }

    @Test fun resetStartsTheClockAgain() {
        val s = StillnessTracker(); s.reset(0)
        assertEquals(null, s.feed(0, 10 * 60_000L, g))
        s.reset(10 * 60_000L)
        assertEquals(null, s.feed(10 * 60_000L + step, 24 * 60_000L, g))
        assertEquals(25 * 60_000L, s.feed(24 * 60_000L + step, 26 * 60_000L, g))
    }
}
