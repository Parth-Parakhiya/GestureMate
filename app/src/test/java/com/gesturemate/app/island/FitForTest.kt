package com.gesturemate.app.island

import org.junit.Assert.assertEquals
import org.junit.Test

class FitForTest {
    private val nudged = Fit(3, -2, 4)

    @Test
    fun keptOnTheSamePhone() {
        assertEquals(nudged, fitFor(nudged, savedDevice = "komodo", device = "komodo"))
    }

    @Test
    fun droppedOnAnotherPhone() {
        // A restore from a backup made on a different phone: its camera is somewhere else.
        assertEquals(Fit(0, 0, 0), fitFor(nudged, savedDevice = "komodo", device = "tokay"))
    }

    @Test
    fun keptWhenWrittenBeforePhonesWereRecorded() {
        assertEquals(nudged, fitFor(nudged, savedDevice = null, device = "komodo"))
    }
}
