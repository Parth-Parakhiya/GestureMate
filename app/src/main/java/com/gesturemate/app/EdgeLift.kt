package com.gesturemate.app

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Touch and hold on an edge handle to pick it up, then drag it along its edge.
 * The rules live here so they can be tested without a screen.
 */
object EdgeLift {
    /** At least half a second, so a slow swipe is not mistaken for a hold. */
    fun timeoutMs(systemLongPressMs: Int): Long = maxOf(systemLongPressMs.toLong(), MIN_HOLD_MS)

    /** Held still long enough, with one finger, and not locked. */
    fun shouldLift(heldMs: Long, timeoutMs: Long, travelPx: Float, slopPx: Float, pointers: Int, locked: Boolean): Boolean =
        !locked && pointers == 1 && heldMs >= timeoutMs && travelPx <= slopPx

    /**
     * The handle centre (thousandths of the screen height) after the finger moved [dyPx] from
     * where it picked the handle up, kept so the whole handle stays on screen.
     */
    fun permille(startPermille: Int, dyPx: Float, screenH: Int, lengthPx: Int): Int {
        if (screenH <= 0) return startPermille
        val half = lengthPx / 2f
        val centre = startPermille * screenH / 1000f + dyPx
        val low = half.coerceAtMost(screenH / 2f)
        return (centre.coerceIn(low, screenH - low) * 1000f / screenH).roundToInt()
    }

    /** True when the clamp held the handle back: it is at (or past) the top or bottom limit. */
    fun atLimit(startPermille: Int, dyPx: Float, screenH: Int, lengthPx: Int): Boolean {
        if (screenH <= 0) return false
        val half = (lengthPx / 2f).coerceAtMost(screenH / 2f)
        val centre = startPermille * screenH / 1000f + dyPx
        return centre <= half || centre >= screenH - half
    }

    sealed interface Drop {
        /** Barely moved: leave it where it was. */
        data object Keep : Drop

        /** Dragged far in from the edge: put it back. */
        data object Revert : Drop
        data class Save(val permille: Int) : Drop
    }

    fun drop(
        startPermille: Int,
        dyPx: Float,
        inwardPx: Float,
        screenH: Int,
        lengthPx: Int,
        noMovePx: Float,
        cancelInwardPx: Float,
    ): Drop = when {
        inwardPx > cancelInwardPx -> Drop.Revert
        abs(dyPx) < noMovePx -> Drop.Keep
        else -> Drop.Save(permille(startPermille, dyPx, screenH, lengthPx))
    }

    /** A touch that picked the handle up is never a tap or a swipe. */
    fun tapAllowed(lifted: Boolean): Boolean = !lifted

    const val MIN_HOLD_MS = 500L
}
