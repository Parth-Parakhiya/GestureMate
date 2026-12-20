package com.gesturemate.app

import com.gesturemate.app.MotionHub.Gesture
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** One movement must not fire twice: motion gestures are ignored for 1.5 s after one ran. */
class TooSoonGuardTest {

    @Test
    fun secondChopWithinTheWindowIsBlocked() {
        val g = TooSoonGuard()
        g.ran(Gesture.CHOP, 1000)
        assertTrue(g.blocked(Gesture.CHOP, 2499))
        assertTrue(g.blocked(Gesture.SHAKE, 1500))
        assertFalse(g.blocked(Gesture.CHOP, 2500))
    }

    @Test
    fun blockedDetectionDoesntExtendTheWindow() {
        val g = TooSoonGuard()
        g.ran(Gesture.CHOP, 1000)
        assertTrue(g.blocked(Gesture.CHOP, 2000))
        assertFalse(g.blocked(Gesture.CHOP, 2600))
    }

    @Test
    fun flipAndPutAwayAreNeverBlockedAndDontArm() {
        val g = TooSoonGuard()
        g.ran(Gesture.CHOP, 1000)
        listOf(Gesture.FLIP_DOWN, Gesture.FLIP_UP, Gesture.PUT_AWAY).forEach { assertFalse(g.blocked(it, 1100)) }
        val fresh = TooSoonGuard()
        fresh.ran(Gesture.FLIP_DOWN, 1000)
        fresh.ran(Gesture.PUT_AWAY, 1000)
        assertFalse(fresh.blocked(Gesture.CHOP, 1100))
    }

    @Test
    fun tryClaimLetsOnlyTheFirstOfTwoThrough() {
        val g = TooSoonGuard()
        assertTrue(g.tryClaim(Gesture.CHOP, 1000))
        assertFalse(g.tryClaim(Gesture.SHAKE, 1001))
        assertTrue(g.tryClaim(Gesture.CHOP, 2600))
    }

    @Test
    fun tryClaimNeverBlocksFlip() {
        val g = TooSoonGuard(); g.tryClaim(Gesture.CHOP, 1000)
        assertTrue(g.tryClaim(Gesture.FLIP_DOWN, 1001))
    }

    /** A gesture that passed the cheap pre-check but was then stopped (a pocket) must not eat the retry. */
    @Test
    fun preCheckAloneNeverClaims() {
        val g = TooSoonGuard()
        assertTrue(g.tryClaim(Gesture.CHOP, 0))
        assertFalse(g.blocked(Gesture.CHOP, 2000)) // passes the pre-check, then the pocket check stops it
        assertTrue(g.tryClaim(Gesture.CHOP, 3200)) // the retry 1.2 s later runs
    }

    @Test
    fun nothingRanNothingBlocked() {
        val g = TooSoonGuard()
        assertFalse(g.blocked(Gesture.CHOP, 0))
        assertFalse(g.blocked(Gesture.CHOP, 1000))
    }
}
