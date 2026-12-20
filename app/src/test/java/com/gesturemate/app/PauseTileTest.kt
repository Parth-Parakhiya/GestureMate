package com.gesturemate.app

import android.service.quicksettings.Tile
import org.junit.Assert.assertEquals
import org.junit.Test

/** The GestureMate tile: on, paused, or off when the service isn't running. */
class PauseTileTest {

    @Test
    fun runningAndNotPausedIsActiveOn() =
        assertEquals(TileLook(Tile.STATE_ACTIVE, R.string.tile_on), tileLook(serviceRunning = true, paused = false))

    @Test
    fun pausedIsInactivePaused() =
        assertEquals(TileLook(Tile.STATE_INACTIVE, R.string.tile_paused), tileLook(serviceRunning = true, paused = true))

    @Test
    fun serviceOffIsInactiveOffEvenWhenPaused() {
        // Not "unavailable": Quick Settings ignores taps on those, and a tap must open GestureMate.
        assertEquals(TileLook(Tile.STATE_INACTIVE, R.string.tile_off), tileLook(serviceRunning = false, paused = false))
        assertEquals(TileLook(Tile.STATE_INACTIVE, R.string.tile_off), tileLook(serviceRunning = false, paused = true))
    }
}
