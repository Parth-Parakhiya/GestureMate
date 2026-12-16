package com.gestura.app

import com.gestura.app.MotionHub.Gesture

/**
 * One movement must not fire twice: after a motion gesture runs its action, motion gestures are
 * ignored for [windowMs]. Flip and put-away are states (face down, in a pocket), not taps: they
 * are never blocked and don't start the window.
 */
class TooSoonGuard(private val windowMs: Long = 1500L) {
    private var lastRan = Long.MIN_VALUE

    fun blocked(g: Gesture, now: Long): Boolean =
        g !in EXEMPT && lastRan != Long.MIN_VALUE && now - lastRan < windowMs

    fun ran(g: Gesture, now: Long) {
        if (g !in EXEMPT) lastRan = now
    }

    private companion object {
        val EXEMPT = setOf(Gesture.FLIP_DOWN, Gesture.FLIP_UP, Gesture.PUT_AWAY)
    }
}
