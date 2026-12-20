package com.gesturemate.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Whether a swipe in from an edge handle would run if let go now, with the same give as
 * Android's back arrow: it arms once it's [threshold] in (and not drifting more than 2.5×
 * that sideways), disarms if the finger comes back [hysteresis] toward the edge from its
 * furthest point, and re-arms after [hysteresis] outward again. Pure, so it can be tested.
 */
class EdgePull(private val threshold: Float, private val hysteresis: Float) {

    enum class Change { NONE, ARMED, DISARMED }

    var armed = false
        private set

    private var peak = 0f
    private var trough = 0f
    private var everArmed = false

    /** @param inward distance in from the edge; @param dy vertical distance (sign ignored) */
    fun move(inward: Float, dy: Float): Change {
        val straight = abs(dy) <= inward * 2.5f
        if (armed) {
            peak = max(peak, inward)
            if (!straight || inward <= peak - hysteresis) {
                armed = false
                trough = inward
                return Change.DISARMED
            }
            return Change.NONE
        }
        trough = min(trough, inward)
        val far = inward >= threshold && (!everArmed || inward >= trough + hysteresis)
        if (far && straight) {
            armed = true
            everArmed = true
            peak = inward
            return Change.ARMED
        }
        return Change.NONE
    }

    /**
     * The finger lifts at [inward]: that last sample counts too (a quick flick can lift at the
     * first point past the threshold). Returns whether the swipe runs. No haptics on a lift.
     */
    fun release(inward: Float, dy: Float): Boolean {
        move(inward, dy)
        return armed
    }

    fun reset() {
        armed = false
        everArmed = false
        peak = 0f
        trough = 0f
    }
}
