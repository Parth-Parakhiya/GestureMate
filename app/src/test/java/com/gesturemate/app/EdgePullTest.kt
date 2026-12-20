package com.gesturemate.app

import com.gesturemate.app.EdgePull.Change
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgePullTest {
    private fun pull() = EdgePull(threshold = 40f, hysteresis = 32f)

    @Test fun armsAtTheThreshold() {
        val p = pull()
        assertEquals(Change.NONE, p.move(39f, 0f))
        assertFalse(p.armed)
        assertEquals(Change.ARMED, p.move(40f, 0f))
        assertTrue(p.armed)
    }

    @Test fun pullingBack32FromThePeakDisarms() {
        val p = pull()
        p.move(40f, 0f)
        assertEquals(Change.NONE, p.move(90f, 0f))
        assertEquals(Change.DISARMED, p.move(58f, 0f))
        assertFalse(p.armed)
    }

    @Test fun smallWobbleStaysArmed() {
        val p = pull()
        p.move(40f, 0f); p.move(90f, 0f)
        assertEquals(Change.NONE, p.move(70f, 0f))
        assertTrue(p.armed)
    }

    @Test fun reArmsAfter32Outward() {
        val p = pull()
        p.move(40f, 0f); p.move(90f, 0f); p.move(58f, 0f); p.move(50f, 0f)
        assertEquals(Change.NONE, p.move(81f, 0f))
        assertEquals(Change.ARMED, p.move(82f, 0f))
    }

    @Test fun tooMuchDriftNeverArms() {
        assertEquals(Change.NONE, pull().move(50f, 130f))
    }

    @Test fun driftAfterArmingDisarms() {
        val p = pull()
        p.move(40f, 0f)
        assertEquals(Change.DISARMED, p.move(45f, 120f))
    }

    @Test fun resetClears() {
        val p = pull()
        p.move(40f, 0f)
        p.reset()
        assertFalse(p.armed)
        assertEquals(Change.ARMED, p.move(40f, 0f))
    }

    @Test fun aFlickWhoseLiftIsTheFirstSamplePastTheThresholdRuns() {
        val p = pull()
        p.move(10f, 0f)
        assertTrue(p.release(120f, 0f))
    }

    @Test fun aLiftPulledBackFromThePeakDoesNotRun() {
        val p = pull()
        p.move(120f, 0f)
        assertFalse(p.release(60f, 0f))
    }
}
