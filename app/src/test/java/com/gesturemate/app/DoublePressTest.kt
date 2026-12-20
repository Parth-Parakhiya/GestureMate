package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoublePressTest {

    private val up = 24
    private val down = 25

    @Test
    fun onePressIsFirst() {
        assertEquals(PressMeaning.FIRST, DoublePress().down(up, 0))
    }

    @Test
    fun aQuickSecondPressIsHeldBack() {
        val p = DoublePress()
        p.down(up, 0)
        assertEquals(PressMeaning.HOLD_BACK, p.down(up, 200))
    }

    @Test
    fun exactlyTwoRunTheActionOnceTheWindowPasses() {
        val p = DoublePress()
        p.down(up, 0)
        p.down(up, 200)
        assertFalse(p.settle(450, keyStillDown = false))
        assertTrue(p.settle(500, keyStillDown = false))
        assertFalse(p.settle(900, keyStillDown = false))
    }

    @Test
    fun aThirdQuickPressMakesItVolume() {
        val p = DoublePress()
        p.down(up, 0)
        p.down(up, 200)
        assertEquals(PressMeaning.CATCH_UP, p.down(up, 350))
        assertEquals(PressMeaning.VOLUME, p.down(up, 500))
        assertFalse(p.settle(900, keyStillDown = false))
    }

    @Test
    fun theRunEndsOnlyAfterARest() {
        val p = DoublePress()
        p.down(up, 0)
        p.down(up, 200)
        assertEquals(PressMeaning.CATCH_UP, p.down(up, 350))
        assertEquals(PressMeaning.VOLUME, p.down(up, 600))
        assertEquals(PressMeaning.FIRST, p.down(up, 1000))
    }

    @Test
    fun aSlowSecondPressIsANewFirst() {
        val p = DoublePress()
        p.down(up, 0)
        assertEquals(PressMeaning.FIRST, p.down(up, 400))
    }

    @Test
    fun theOtherKeyStartsItsOwnRun() {
        val p = DoublePress()
        p.down(up, 0)
        assertEquals(PressMeaning.FIRST, p.down(down, 100))
    }

    @Test
    fun aHeldSecondPressIsVolume() {
        val p = DoublePress()
        p.down(up, 0)
        p.down(up, 200)
        assertFalse(p.settle(500, keyStillDown = true))
        // The run is volume now: letting go later doesn't run the action.
        assertFalse(p.settle(800, keyStillDown = false))
    }

    @Test
    fun restoreOnlyWhatMoved() {
        assertEquals(mapOf(3 to 5), streamsToRestore(mapOf(3 to 5, 2 to 7), mapOf(3 to 6, 2 to 7)))
    }

    @Test
    fun restoreNothingWhenTheFirstPressMovedNothing() {
        assertEquals(emptyMap<Int, Int>(), streamsToRestore(mapOf(3 to 5, 2 to 7), mapOf(3 to 5, 2 to 7)))
    }
}
