package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** Home's status card shows the first that applies: off, paused, attention, all off, ready. */
class HomeCardTest {

    @Test
    fun offBeatsEverything() {
        OffReason.entries.forEach {
            assertEquals(HomeCard.OFF, homeCard(it, paused = true, attention = 3, anyEnabled = false))
        }
    }

    @Test
    fun pausedBeatsAttention() = assertEquals(HomeCard.PAUSED, homeCard(null, paused = true, attention = 2, anyEnabled = true))

    @Test
    fun attentionBeatsAllOff() = assertEquals(HomeCard.ATTENTION, homeCard(null, paused = false, attention = 1, anyEnabled = false))

    @Test
    fun allOffBeatsReady() = assertEquals(HomeCard.ALL_OFF, homeCard(null, paused = false, attention = 0, anyEnabled = false))

    @Test
    fun readyWhenNothingElse() = assertEquals(HomeCard.READY, homeCard(null, paused = false, attention = 0, anyEnabled = true))
}
