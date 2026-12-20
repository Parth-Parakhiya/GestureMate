package com.gesturemate.app

import kotlin.math.min

// Geometry of the edge strip, the narrow form of the shortcuts panel. Pure, so it can be tested.

const val STRIP_COLUMN_DP = 72
const val STRIP_PAD_DP = 16
const val STRIP_EDGE_GAP_DP = 8
const val STRIP_MAX_HEIGHT = 0.8f
const val STRIP_MIN_HEIGHT_DP = 120

/** The strip's width for one or two columns of tiles, padding included. */
fun stripWidthDp(columns: Int): Int = columns.coerceIn(1, 2) * STRIP_COLUMN_DP + STRIP_PAD_DP

/** The edge the strip sits on. Opened from no edge (a tap action or the preview), it uses the right. */
fun stripSide(side: Side?): Side = side ?: Side.RIGHT

/**
 * The strip's top, centred on the thumb and kept between the status and navigation bars. Without a
 * thumb it is centred on the screen. A strip taller than the room left starts under the status bar.
 */
fun stripTop(thumbY: Float?, height: Float, screenH: Float, top: Float, bottom: Float): Float {
    val low = top
    val high = screenH - bottom - height
    if (high < low) return top
    val centre = thumbY ?: (screenH / 2f)
    return (centre - height / 2f).coerceIn(low, high)
}

/** The tallest the strip may be: most of the screen, and never under the bars. */
fun stripMaxHeight(screenH: Float, top: Float, bottom: Float): Float =
    min(screenH * STRIP_MAX_HEIGHT, screenH - top - bottom)

/** The strip has room for two rows of recent apps. */
fun <T> stripRecents(list: List<T>, columns: Int): List<T> = list.take(columns.coerceIn(1, 2) * 2)
