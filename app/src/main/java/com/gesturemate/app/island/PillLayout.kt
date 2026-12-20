package com.gesturemate.app.island

import kotlin.math.max
import kotlin.math.min

/** The compact pill around the camera: its [left] edge, each [side]'s width, and the total [width]. */
data class PillSides(val left: Int, val side: Int, val width: Int)

/**
 * Lays the compact pill out balanced around the camera: both sides get the larger of what the
 * leading and trailing content want ([leadWant], [trailWant]), at least a [slot] and at most a
 * budget that keeps the pill inside [maxWidth] and [edge] px from either side of the screen. The
 * camera always sits in the middle of the [gap]. Text that wants more than the budget truncates.
 */
fun pillSides(
    leadWant: Int,
    trailWant: Int,
    gap: Int,
    slot: Int,
    centerX: Int,
    screenW: Int,
    maxWidth: Int,
    edge: Int,
): PillSides {
    val budget = max(slot, min((maxWidth - gap) / 2, min(centerX - gap / 2 - edge, screenW - centerX - gap / 2 - gap % 2 - edge)))
    val side = max(leadWant, trailWant).coerceIn(slot, budget)
    return PillSides(left = centerX - gap / 2 - side, side = side, width = 2 * side + gap)
}

/**
 * The widest a notification peek's pill may be: at most [sideMax] on each side of the [gap], half
 * the screen, and [maxWidth]. A peek is one short label, so it stays near the camera.
 */
fun peekCap(gap: Int, sideMax: Int, screenW: Int, maxWidth: Int): Int = minOf(maxWidth, gap + 2 * sideMax, screenW / 2)

/** A label shows (ellipsized) only if at least half of it fits in [room]; otherwise the icon stands alone. */
fun labelFits(textWidth: Int, room: Int): Boolean = 2 * room >= textWidth

/**
 * How far content follows a finger dragged [d] px: one-to-one at first, then ever more
 * resistance, never past [limit]. Like iOS's rubber band.
 */
fun rubberBand(d: Float, limit: Float): Float {
    if (d == 0f || limit <= 0f) return 0f
    val a = kotlin.math.abs(d)
    return kotlin.math.sign(d) * limit * a / (a + limit)
}

private val DIGIT = Regex("""\d""")

/** [s] with every digit a zero: with tabular digits, as wide as any number it will show. */
fun zeroDigits(s: String): String = s.replace(DIGIT, "0")

/**
 * Where a slider's thumb of [radius] sits for a fill of [fill] px on a track [width] px wide. A card
 * that is closing squeezes its sliders narrower than the thumb; then it rests at the start.
 */
fun thumbX(fill: Float, width: Float, radius: Float): Float = fill.coerceIn(radius, max(radius, width - radius))
