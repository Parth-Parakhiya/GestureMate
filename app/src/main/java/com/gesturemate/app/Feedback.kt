package com.gesturemate.app

import android.annotation.SuppressLint
import android.os.VibrationEffect
import android.view.HapticFeedbackConstants

/**
 * GestureMate's feedback language: every action a gesture runs ends in one [Outcome], and each
 * outcome has one vibration and one rule for its message. [respond] is the only place that
 * decides, so every gesture behaves the same.
 */

/** The Home "Feedback" choice. */
enum class FeedbackMode { ALL, VIBRATION, OFF }

enum class Outcome {
    /** Ran, and you can see it happen (home, an app opening, the panel…). */
    DONE,
    /** Ran, but nothing on screen shows it (next track, play/pause). */
    DONE_HIDDEN,
    /** A toggle switched something on. */
    TURNED_ON,
    TURNED_OFF,
    /** Needs access the user hasn't granted yet. */
    NEEDS_ACCESS,
    /** Not allowed right now (during a call, on the lock screen). */
    BLOCKED,
    /** Ignored on purpose, without a sound: in a pocket, or one movement firing twice. */
    SWALLOWED,
    /** Nothing to do (no action set, or one that can't run with the screen off). */
    NOTHING,
}

/** The action really happened. */
val Outcome.ok: Boolean
    get() = this == Outcome.DONE || this == Outcome.DONE_HIDDEN || this == Outcome.TURNED_ON || this == Outcome.TURNED_OFF

/**
 * Actions whose own effect is the feedback, so a success doesn't click: lock (the screen going off),
 * screenshot (Android's flash) and the button's menu (it appears; the long press already buzzed).
 * An app shortcut is checked before it starts, so a launch clicks like Open app.
 */
fun silentDone(action: TapAction): Boolean =
    action == TapAction.LOCK || action == TapAction.SCREENSHOT || action == TapAction.BUTTON_MENU

enum class Haptic { NONE, CLICK, TOGGLE_ON, TOGGLE_OFF, REJECT }

data class Response(val haptic: Haptic, val showMessage: Boolean)

/**
 * @param panelToggle a toggle in the open shortcuts panel, which plays its own toggle haptic
 * @param silentDone the action's own effect is the feedback (see [silentDone])
 */
fun respond(
    outcome: Outcome,
    mode: FeedbackMode,
    screenOn: Boolean,
    panelToggle: Boolean = false,
    silentDone: Boolean = false,
): Response {
    val haptic = when {
        mode == FeedbackMode.OFF || panelToggle -> Haptic.NONE
        else -> when (outcome) {
            Outcome.DONE, Outcome.DONE_HIDDEN -> if (silentDone) Haptic.NONE else Haptic.CLICK
            Outcome.TURNED_ON -> Haptic.TOGGLE_ON
            Outcome.TURNED_OFF -> Haptic.TOGGLE_OFF
            Outcome.NEEDS_ACCESS -> Haptic.REJECT
            // With the screen off the phone may be in a pocket or at an ear: never buzz there.
            Outcome.BLOCKED -> if (screenOn) Haptic.REJECT else Haptic.NONE
            Outcome.SWALLOWED, Outcome.NOTHING -> Haptic.NONE
        }
    }
    val message = when {
        !screenOn -> false
        // Otherwise the gesture just looks broken, whatever the Feedback choice.
        outcome == Outcome.NEEDS_ACCESS -> true
        outcome == Outcome.SWALLOWED || outcome == Outcome.NOTHING -> false
        else -> mode == FeedbackMode.ALL
    }
    return Response(haptic, message)
}

/** The predefined vibration for [h], below Android 14 or when no GestureMate view is on screen. */
fun fallbackEffect(h: Haptic): Int? = when (h) {
    Haptic.NONE -> null
    Haptic.CLICK -> VibrationEffect.EFFECT_CLICK
    Haptic.TOGGLE_ON -> VibrationEffect.EFFECT_HEAVY_CLICK
    Haptic.TOGGLE_OFF -> VibrationEffect.EFFECT_CLICK
    Haptic.REJECT -> VibrationEffect.EFFECT_DOUBLE_CLICK
}

/** Android's own haptic constant for [h]. Only used from Android 14, where all of these exist. */
@SuppressLint("InlinedApi")
fun hapticConstant(h: Haptic): Int? = when (h) {
    Haptic.NONE -> null
    Haptic.CLICK -> HapticFeedbackConstants.CONFIRM
    Haptic.TOGGLE_ON -> HapticFeedbackConstants.TOGGLE_ON
    Haptic.TOGGLE_OFF -> HapticFeedbackConstants.TOGGLE_OFF
    Haptic.REJECT -> HapticFeedbackConstants.REJECT
}

/**
 * What play/pause says. It sends one toggle key, so only the state before it tells which way it
 * went; unknown (no notification access, no session) says nothing: a wrong "Paused" is worse.
 */
fun playPauseMessage(playingBefore: Boolean?): Int? = when (playingBefore) {
    true -> R.string.hud_paused
    false -> R.string.hud_playing
    null -> null
}

/**
 * Whether a blocked gesture may vibrate and say why. Only a call or the lock screen, and only
 * where the person can see the screen: the display really on (at the ear in a call the proximity
 * sensor turns it off while the phone still counts as awake) and the phone not covered (woken in a
 * pocket). A pocket or a second read of one movement never speaks.
 */
fun blockSpeaks(block: Block, displayOn: Boolean, covered: Boolean): Boolean =
    (block == Block.CALL || block == Block.LOCK_SCREEN) && displayOn && !covered
