package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a settings change makes the service do: every old effect kept, plus the ready windows. */
class PrefEffectsTest {
    private val gesture = setOf(PrefEffect.KEY_FILTER, PrefEffect.MOTION, PrefEffect.REFRESH, PrefEffect.WARM)

    @Test fun gestureKeyKeepsItsFullSetAndWarms() {
        assertEquals(gesture, prefEffects("chop_action"))
        assertEquals(gesture + PrefEffect.ISLAND_SETTINGS, prefEffects("island_on"))
    }

    @Test fun doubleAndTripleTapActionsWarm() {
        assertTrue(PrefEffect.WARM in prefEffects(Prefs.KEY_DOUBLE_ACTION))
        assertTrue(PrefEffect.WARM in prefEffects(Prefs.KEY_TRIPLE_ACTION))
    }

    @Test fun doubleTapSwitchesRefreshAndWarm() {
        assertEquals(setOf(PrefEffect.REFRESH, PrefEffect.WARM), prefEffects(Prefs.KEY_HOME))
        assertEquals(setOf(PrefEffect.REFRESH), prefEffects(Prefs.KEY_EXCLUDED_APPS))
    }

    @Test fun pauseKeepsAllItsEffects() {
        assertEquals(
            setOf(PrefEffect.PAUSE, PrefEffect.KEY_FILTER, PrefEffect.MOTION, PrefEffect.REFRESH, PrefEffect.PAUSE_TILE, PrefEffect.WARM),
            prefEffects(Prefs.KEY_PAUSED),
        )
        assertEquals(setOf(PrefEffect.MOTION), prefEffects(Prefs.KEY_MOTION_AWAKE_OK))
        assertEquals(emptySet<PrefEffect>(), prefEffects("something_else"))
        assertEquals(emptySet<PrefEffect>(), prefEffects(null))
    }
}
