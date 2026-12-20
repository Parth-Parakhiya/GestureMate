package com.gesturemate.app.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TorchMathTest {
    @Test fun sliderEndsAreTheDimmestAndBrightest() {
        assertEquals(1, torchLevel(0f, 5))
        assertEquals(5, torchLevel(1f, 5))
    }

    @Test fun middleRounds() = assertEquals(3, torchLevel(0.5f, 5))

    @Test fun outOfRangeIsClamped() {
        assertEquals(1, torchLevel(-0.3f, 5))
        assertEquals(5, torchLevel(1.7f, 5))
    }

    @Test fun onOffOnlyIsAlwaysOne() = assertEquals(1, torchLevel(0.8f, 1))

    @Test fun levelBackToSlider() {
        assertEquals(0f, torchFraction(1, 5), 0.001f)
        assertEquals(1f, torchFraction(5, 5), 0.001f)
        assertEquals(0.5f, torchFraction(3, 5), 0.001f)
        assertEquals(1f, torchFraction(1, 1), 0.001f)
    }

    @Test fun roundTrips() {
        for (max in listOf(2, 5, 46)) for (level in 1..max) assertEquals(level, torchLevel(torchFraction(level, max), max))
    }

    @Test fun percentOfFull() {
        assertEquals(20, torchPercent(1, 5))
        assertEquals(100, torchPercent(5, 5))
    }

    @Test fun aStepAfterAChangeElsewhereStillReachesTheFlash() {
        val steps = TorchSteps()
        assertTrue(steps.take(5))
        assertFalse(steps.take(5)) // the same step again changes nothing
        steps.reported(2) // dimmed from Quick Settings
        assertTrue(steps.take(5))
        steps.reported(null) // off
        assertTrue(steps.take(1))
    }
}
