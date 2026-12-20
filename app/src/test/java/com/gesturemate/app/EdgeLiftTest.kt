package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeLiftTest {
    @Test fun timeoutIsAtLeastHalfASecond() { assertEquals(500L, EdgeLift.timeoutMs(400)); assertEquals(600L, EdgeLift.timeoutMs(600)) }
    @Test fun liftsOnlyWhenStillLongEnoughUnlockedOneFinger() {
        assertTrue(EdgeLift.shouldLift(500, 500, 3f, 8f, 1, false))
        assertFalse(EdgeLift.shouldLift(499, 500, 3f, 8f, 1, false))
        assertFalse(EdgeLift.shouldLift(800, 500, 9f, 8f, 1, false))
        assertFalse(EdgeLift.shouldLift(800, 500, 0f, 8f, 2, false))
        assertFalse(EdgeLift.shouldLift(800, 500, 0f, 8f, 1, true))
    }
    @Test fun dropBelowEightDpKeepsPosition() =
        assertEquals(EdgeLift.Drop.Keep, EdgeLift.drop(400, 7f, 0f, 2000, 320, 8f, 96f))
    @Test fun dragFarInwardReverts() =
        assertEquals(EdgeLift.Drop.Revert, EdgeLift.drop(400, 200f, 97f, 2000, 320, 8f, 96f))
    @Test fun dropSavesMovedPosition() =
        assertEquals(EdgeLift.Drop.Save(500), EdgeLift.drop(400, 200f, 10f, 2000, 320, 8f, 96f))
    @Test fun positionIsClampedToKeepHandleOnScreen() {
        assertEquals(80, EdgeLift.permille(400, -5000f, 2000, 320))   // centre >= 160 px of 2000
        assertEquals(920, EdgeLift.permille(400, 5000f, 2000, 320))
    }
    @Test fun noLimitTickWellInsideTheScreen() {
        for (dy in -300..300) assertFalse("dy=$dy", EdgeLift.atLimit(400, dy.toFloat(), 2000, 320))
    }
    @Test fun limitTickAtAndPastEachClamp() {
        assertTrue(EdgeLift.atLimit(400, -640f, 2000, 320))   // centre exactly at 160 px
        assertTrue(EdgeLift.atLimit(400, -5000f, 2000, 320))
        assertTrue(EdgeLift.atLimit(400, 5000f, 2000, 320))
        assertFalse(EdgeLift.atLimit(400, -639f, 2000, 320))
    }
    @Test fun liftedTouchNeverTaps() { assertFalse(EdgeLift.tapAllowed(true)); assertTrue(EdgeLift.tapAllowed(false)) }
}
