package com.gestura.app.island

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
