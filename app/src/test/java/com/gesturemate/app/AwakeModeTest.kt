package com.gesturemate.app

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

    // ---- consent is per gesture ----

    private val chop = Feature.CHOP.name
    private val twist = Feature.TWIST.name

    /** Agreeing in chop's dialog doesn't start twist's restored "Screen off too", nor the reverse. */
    @Test fun consentIsPerGesture() {
        val chopAgreed = awakeConsent(stored = null, screenOffOn = emptySet()) + chop
        assertEquals(ScreenOffMode.AWAKE, screenOffMode(true, false, chop in chopAgreed))
        assertEquals(ScreenOffMode.OFF, screenOffMode(true, false, twist in chopAgreed))
        val twistAgreed = awakeConsent(stored = setOf(twist), screenOffOn = setOf(chop, twist))
        assertEquals(ScreenOffMode.OFF, screenOffMode(true, false, chop in twistAgreed))
        assertEquals(ScreenOffMode.AWAKE, screenOffMode(true, false, twist in twistAgreed))
    }

    /** The old one-for-both true: consent for whichever gesture has "Screen off too" on now. */
    @Test fun oldConsentCoversWhatIsOnNow() {
        assertEquals(setOf(chop), awakeConsent(stored = true, screenOffOn = setOf(chop)))
        assertEquals(setOf(chop, twist), awakeConsent(stored = true, screenOffOn = setOf(chop, twist)))
        assertEquals(emptySet<String>(), awakeConsent(stored = true, screenOffOn = emptySet()))
        assertEquals(emptySet<String>(), awakeConsent(stored = false, screenOffOn = setOf(chop, twist)))
    }

    /** Nothing stored, or a stored set, is read as it is; the screen-off switches don't widen it. */
    @Test fun storedSetIsReadAsItIs() {
        assertEquals(emptySet<String>(), awakeConsent(stored = null, screenOffOn = setOf(chop, twist)))
        assertEquals(setOf(twist), awakeConsent(stored = setOf(twist), screenOffOn = setOf(chop, twist)))
    }

    @Test fun offWhenNotWanted() = assertEquals(ScreenOffMode.OFF, screenOffMode(false, false, true))

    // ---- the lock and stillness, as MotionHub.update decides them ----

    private val awake = ScreenOffMode.AWAKE
    private val off = ScreenOffMode.OFF

    private fun decide(
        screenOn: Boolean = false,
        chopOff: ScreenOffMode = awake,
        twistOff: ScreenOffMode = off,
        significantMotion: Boolean = true,
        stillToo: Boolean = false,
        stillnessReached: Boolean = false,
        budgetExhausted: Boolean = false,
        pocketed: Boolean = false,
    ) = awakeDecision(screenOn, chopOff, twistOff, significantMotion, stillToo, stillnessReached, budgetExhausted, pocketed)

    /** "Screen off too" restored from a backup, without this phone's consent: no lock. */
    @Test fun noConsentNoLock() {
        val restored = screenOffMode(wanted = true, hasWakeSensor = false, awakeOk = false)
        assertEquals(AwakeDecision(holdLock = false, watchStill = false, endStillness = false, watchPocket = false), decide(chopOff = restored, twistOff = restored))
    }

    @Test fun wakeUpSensorNeedsNoLock() =
        assertFalse(decide(chopOff = ScreenOffMode.WAKE_UP_SENSOR, twistOff = ScreenOffMode.WAKE_UP_SENSOR).holdLock)

    @Test fun neverHeldWithTheScreenOn() =
        assertEquals(AwakeDecision(holdLock = false, watchStill = false, endStillness = false, watchPocket = false), decide(screenOn = true))

    @Test fun screenOffHoldsTheLockAndWatchesForStillness() =
        assertEquals(AwakeDecision(holdLock = true, watchStill = true, endStillness = false, watchPocket = true), decide())

    @Test fun twistAloneIsEnough() = assertTrue(decide(chopOff = off, twistOff = awake).holdLock)

    @Test fun stillLetsGoUntilSignificantMotion() =
        assertEquals(AwakeDecision(holdLock = false, watchStill = false, endStillness = false, watchPocket = true), decide(stillnessReached = true))

    @Test fun screenOnEndsStillness() =
        assertEquals(AwakeDecision(holdLock = false, watchStill = false, endStillness = true, watchPocket = false), decide(screenOn = true, stillnessReached = true))

    @Test fun switchedOffEndsStillness() =
        assertEquals(AwakeDecision(holdLock = false, watchStill = false, endStillness = true, watchPocket = false), decide(chopOff = off, stillnessReached = true))

    /** "Also while it lies still": no release, and turning it on while still takes the lock again. */
    @Test fun stillTooKeepsTheLock() {
        assertEquals(AwakeDecision(holdLock = true, watchStill = false, endStillness = false, watchPocket = true), decide(stillToo = true))
        assertEquals(AwakeDecision(holdLock = true, watchStill = false, endStillness = true, watchPocket = true), decide(stillToo = true, stillnessReached = true))
    }

    /** Nothing could bring the lock back, so it's never let go for stillness. */
    @Test fun withoutSignificantMotionNoStillnessRelease() =
        assertEquals(AwakeDecision(holdLock = true, watchStill = false, endStillness = false, watchPocket = true), decide(significantMotion = false))

    /** Budget gone: no lock, no stillness watch, and no proximity listener either. */
    @Test fun budgetExhaustedReleasesEverything() =
        assertEquals(AwakeDecision(holdLock = false, watchStill = false, endStillness = false, watchPocket = false), decide(budgetExhausted = true))

    /** In a pocket: no lock, but proximity stays on to notice the phone coming out. */
    @Test fun pocketedReleasesTheLockButWatchesProximity() =
        assertEquals(AwakeDecision(holdLock = false, watchStill = false, endStillness = false, watchPocket = true), decide(pocketed = true))

    @Test fun noPocketWatchWhenNotWanted() {
        assertFalse(decide(screenOn = true, pocketed = true).watchPocket)
        assertFalse(decide(chopOff = off, twistOff = off).watchPocket)
    }

    /** The consent is about this phone, so it isn't restored from a backup; the second switch is. */
    @Test fun consentStaysOnThisPhone() {
        assertTrue(Prefs.isDeviceKey(Prefs.KEY_MOTION_AWAKE_OK))
        assertFalse(Prefs.isDeviceKey(GesturePrefs.MOTION_STILL_TOO))
        assertFalse(Prefs.isStateKey(GesturePrefs.MOTION_STILL_TOO))
        assertTrue(GesturePrefs.isGestureKey(GesturePrefs.MOTION_STILL_TOO))
        assertFalse(GesturePrefs.defaultOn(GesturePrefs.MOTION_STILL_TOO))
    }
}
