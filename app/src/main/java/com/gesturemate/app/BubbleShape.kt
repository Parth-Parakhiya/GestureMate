package com.gesturemate.app

/** The edge bubble's size: the corners on the screen-edge side and on the far side can differ. */
data class BubbleSize(val widthDp: Float, val heightDp: Float, val edgeRadiusDp: Float, val farRadiusDp: Float)

private const val SHOW_AFTER_DP = 16f
private const val TAB_FULL_AT_DP = 56f
private const val TAB_WIDTH_DP = 52f
private const val CIRCLE_DP = 48f
private const val STRETCH_FROM_DP = 88f
private const val STRETCH_FULL_AT_DP = 160f
private const val STRETCH_WIDTH_DP = 60f

/**
 * The shape family of Android's back arrow, for a swipe [travelDp] in from the edge:
 * nothing for the first 16 dp (so taps never flash), then a tab that grows out of the edge,
 * a circle once the swipe is [armed], stretching a little when pulled further.
 */
fun bubbleShape(travelDp: Float, armed: Boolean): BubbleSize? {
    if (travelDp < SHOW_AFTER_DP) return null
    if (!armed) {
        val grown = ((travelDp - SHOW_AFTER_DP) / (TAB_FULL_AT_DP - SHOW_AFTER_DP)).coerceIn(0f, 1f)
        return BubbleSize(TAB_WIDTH_DP * grown, 46f, 16f, 20f)
    }
    val stretch = ((travelDp - STRETCH_FROM_DP) / (STRETCH_FULL_AT_DP - STRETCH_FROM_DP)).coerceIn(0f, 1f)
    return BubbleSize(CIRCLE_DP + (STRETCH_WIDTH_DP - CIRCLE_DP) * stretch, CIRCLE_DP, CIRCLE_DP / 2, CIRCLE_DP / 2)
}
