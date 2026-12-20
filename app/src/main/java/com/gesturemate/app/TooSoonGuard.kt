package com.gesturemate.app

import com.gesturemate.app.MotionHub.Gesture

/**
 * One movement must not fire twice: after a motion gesture runs its action, motion gestures are
 * ignored for [windowMs]. Flip and put-away are states (face down, in a pocket), not taps: they
 * are never blocked and don't start the window. Times are [android.os.SystemClock.elapsedRealtime],
 * so a suspend in between doesn't stretch the window.
 */
class TooSoonGuard(private val windowMs: Long = 1500L) {
    private var lastRan = Long.MIN_VALUE

    fun blocked(g: Gesture, now: Long): Boolean =
        g !in EXEMPT && lastRan != Long.MIN_VALUE && now - lastRan < windowMs

    fun ran(g: Gesture, now: Long) {
        if (g !in EXEMPT) lastRan = now
    }

    /**
     * [blocked] and [ran] in one step: true lets [g] through and starts the window. A gesture is
     * claimed when it passes the guard, before its action runs, so two detections that arrive
     * close together can't both get through while the first one's action is still running.
     */
    fun tryClaim(g: Gesture, now: Long): Boolean {
        if (blocked(g, now)) return false
        ran(g, now)
        return true
    }

    private companion object {
        val EXEMPT = setOf(Gesture.FLIP_DOWN, Gesture.FLIP_UP, Gesture.PUT_AWAY)
    }
}
