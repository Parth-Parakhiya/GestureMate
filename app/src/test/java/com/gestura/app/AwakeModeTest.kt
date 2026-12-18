package com.gestura.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a gesture's "Screen off too" runs: on a wake-up sensor, in awake mode, or not at all. */
class AwakeModeTest {
    @Test fun wakeSensorWins() = assertEquals(ScreenOffMode.WAKE_UP_SENSOR, screenOffMode(true, true, false))

    @Test fun awakeModeNeedsLocalConsent() {
        assertEquals(ScreenOffMode.OFF, screenOffMode(true, false, false))
        assertEquals(ScreenOffMode.AWAKE, screenOffMode(true, false, true))
    }

    @Test fun offWhenNotWanted() = assertEquals(ScreenOffMode.OFF, screenOffMode(false, false, true))

    /** The consent is about this phone, so it isn't restored from a backup; the second switch is. */
    @Test fun consentStaysOnThisPhone() {
        assertTrue(Prefs.isDeviceKey(Prefs.KEY_MOTION_AWAKE_OK))
        assertFalse(Prefs.isDeviceKey(GesturePrefs.MOTION_STILL_TOO))
        assertFalse(Prefs.isStateKey(GesturePrefs.MOTION_STILL_TOO))
        assertTrue(GesturePrefs.isGestureKey(GesturePrefs.MOTION_STILL_TOO))
        assertFalse(GesturePrefs.defaultOn(GesturePrefs.MOTION_STILL_TOO))
    }
}
