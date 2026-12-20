package com.gesturemate.app

import android.os.VibrationEffect
import android.view.HapticFeedbackConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/** The feedback language: each outcome's vibration and whether its message shows (spec §1). */
class FeedbackTest {

    private fun r(o: Outcome, mode: FeedbackMode = FeedbackMode.ALL, screenOn: Boolean = true, panel: Boolean = false, silent: Boolean = false) =
        respond(o, mode, screenOn, panelToggle = panel, silentDone = silent)

    @Test
    fun doneClicksWithoutMessage() {
        // A done action's message rule is mode ALL; done actions simply carry no message.
        assertEquals(Haptic.CLICK, r(Outcome.DONE).haptic)
    }

    @Test
    fun doneHiddenClicksAndShowsMessage() = assertEquals(Response(Haptic.CLICK, true), r(Outcome.DONE_HIDDEN))

    @Test
    fun turnedOnAndOffUseToggleHaptics() {
        assertEquals(Response(Haptic.TOGGLE_ON, true), r(Outcome.TURNED_ON))
        assertEquals(Response(Haptic.TOGGLE_OFF, true), r(Outcome.TURNED_OFF))
    }

    @Test
    fun needsAccessRejectsAndAlwaysShows() {
        assertEquals(Response(Haptic.REJECT, true), r(Outcome.NEEDS_ACCESS))
        assertEquals(Response(Haptic.REJECT, true), r(Outcome.NEEDS_ACCESS, FeedbackMode.VIBRATION))
        assertEquals(Response(Haptic.NONE, true), r(Outcome.NEEDS_ACCESS, FeedbackMode.OFF))
    }

    @Test
    fun blockedWithTheScreenOnRejectsWithMessage() = assertEquals(Response(Haptic.REJECT, true), r(Outcome.BLOCKED))

    @Test
    fun blockedWithTheScreenOffIsSilent() = assertEquals(Response(Haptic.NONE, false), r(Outcome.BLOCKED, screenOn = false))

    @Test
    fun swallowedIsSilentInEveryMode() {
        FeedbackMode.entries.forEach { mode ->
            listOf(true, false).forEach { on ->
                assertEquals(Response(Haptic.NONE, false), r(Outcome.SWALLOWED, mode, on))
            }
        }
    }

    @Test
    fun nothingIsSilent() = assertEquals(Response(Haptic.NONE, false), r(Outcome.NOTHING))

    @Test
    fun vibrationOnlyHidesMessages() {
        assertEquals(Response(Haptic.CLICK, false), r(Outcome.DONE_HIDDEN, FeedbackMode.VIBRATION))
        assertEquals(Response(Haptic.TOGGLE_ON, false), r(Outcome.TURNED_ON, FeedbackMode.VIBRATION))
        assertEquals(Response(Haptic.REJECT, false), r(Outcome.BLOCKED, FeedbackMode.VIBRATION))
    }

    @Test
    fun offHidesBoth() {
        listOf(Outcome.DONE, Outcome.DONE_HIDDEN, Outcome.TURNED_ON, Outcome.TURNED_OFF, Outcome.BLOCKED).forEach {
            assertEquals(Response(Haptic.NONE, false), r(it, FeedbackMode.OFF))
        }
    }

    @Test
    fun panelToggleDoesntVibrateTwice() = assertEquals(Response(Haptic.NONE, true), r(Outcome.TURNED_ON, panel = true))

    @Test
    fun lockAndScreenshotDontClick() = assertEquals(Haptic.NONE, r(Outcome.DONE, silent = true).haptic)

    @Test
    fun messagesNeedTheScreenOn() {
        listOf(Outcome.DONE_HIDDEN, Outcome.TURNED_ON, Outcome.NEEDS_ACCESS).forEach {
            assertEquals(false, r(it, screenOn = false).showMessage)
        }
        // The vibration itself doesn't need the screen: media works with it off.
        assertEquals(Haptic.CLICK, r(Outcome.DONE_HIDDEN, screenOn = false).haptic)
    }

    @Test
    fun okOutcomes() {
        assertEquals(
            setOf(Outcome.DONE, Outcome.DONE_HIDDEN, Outcome.TURNED_ON, Outcome.TURNED_OFF),
            Outcome.entries.filter { it.ok }.toSet(),
        )
    }

    @Test
    fun fallbackAndConstantsMapEveryHaptic() {
        assertEquals(VibrationEffect.EFFECT_CLICK, fallbackEffect(Haptic.CLICK))
        assertEquals(VibrationEffect.EFFECT_HEAVY_CLICK, fallbackEffect(Haptic.TOGGLE_ON))
        assertEquals(VibrationEffect.EFFECT_CLICK, fallbackEffect(Haptic.TOGGLE_OFF))
        assertEquals(VibrationEffect.EFFECT_DOUBLE_CLICK, fallbackEffect(Haptic.REJECT))
        assertEquals(null, fallbackEffect(Haptic.NONE))
        assertEquals(HapticFeedbackConstants.CONFIRM, hapticConstant(Haptic.CLICK))
        assertEquals(HapticFeedbackConstants.TOGGLE_ON, hapticConstant(Haptic.TOGGLE_ON))
        assertEquals(HapticFeedbackConstants.TOGGLE_OFF, hapticConstant(Haptic.TOGGLE_OFF))
        assertEquals(HapticFeedbackConstants.REJECT, hapticConstant(Haptic.REJECT))
        assertEquals(null, hapticConstant(Haptic.NONE))
    }

    @Test
    fun playPauseSaysTheNewState() {
        assertEquals(R.string.hud_paused, playPauseMessage(playingBefore = true))
        assertEquals(R.string.hud_playing, playPauseMessage(playingBefore = false))
    }

    @Test
    fun unknownPlaybackSaysNothing() = assertEquals(null, playPauseMessage(playingBefore = null))

    @Test fun blockSpeaksOnlyWhereTheScreenIsSeen() {
        assertTrue(blockSpeaks(Block.CALL, displayOn = true, covered = false))
        assertTrue(blockSpeaks(Block.LOCK_SCREEN, displayOn = true, covered = false))
        // At the ear in a call: the proximity sensor turned the display off, the phone is still "interactive".
        assertFalse(blockSpeaks(Block.CALL, displayOn = false, covered = false))
        // Woken in a pocket, lock screen up.
        assertFalse(blockSpeaks(Block.LOCK_SCREEN, displayOn = true, covered = true))
        assertFalse(blockSpeaks(Block.CALL, displayOn = true, covered = true))
        // Never: a pocket or a second read of one movement.
        assertFalse(blockSpeaks(Block.POCKET, displayOn = true, covered = false))
        assertFalse(blockSpeaks(Block.TOO_SOON, displayOn = true, covered = false))
    }

    // ---- actions whose own effect is the feedback ----

    @Test fun silentDoneActions() {
        assertTrue(silentDone(TapAction.LOCK)) // the screen going off
        assertTrue(silentDone(TapAction.SCREENSHOT)) // Android's flash
        assertTrue(silentDone(TapAction.BUTTON_MENU)) // the menu appearing; the long press already buzzed
    }

    /** An app shortcut is judged before it starts, so a launch clicks like Open app. */
    @Test fun appShortcutClicksLikeOpenApp() {
        assertFalse(silentDone(TapAction.APP_SHORTCUT))
        assertFalse(silentDone(TapAction.OPEN_APP))
    }
}
