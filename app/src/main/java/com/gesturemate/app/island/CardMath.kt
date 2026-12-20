package com.gesturemate.app.island

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** The tallest an expanded card's body (below the camera band) gets; the window is sized for it. */
const val MAX_CARD_BODY_DP = 232

private const val BUTTON_ROW_DP = 56
private const val MEDIA_VOLUME_DP = 36
private const val MEDIA_OUTPUT_DP = 18
private const val STREAM_ROW_DP = 44

/** The open stack covers at most this share of the screen's height, and scrolls beyond it. */
const val STACK_MAX_PERCENT = 75

/** Space between the stack's cards, in dp. */
const val STACK_GAP_DP = 8

/** Above each stack card's body but the first (which has the camera band), in dp. */
const val STACK_CARD_TOP_DP = 16

/** Below a widget, inside its card, in dp. */
const val WIDGET_BOTTOM_DP = 12

/**
 * How much of the open stack shows, in px: all [contentPx] of it, or as much as fits from [top]
 * down to [STACK_MAX_PERCENT] of [screenH], keeping [marginPx] for the window's own edge.
 */
fun stackShownPx(contentPx: Int, top: Int, screenH: Int, marginPx: Int): Int =
    min(contentPx, screenH * STACK_MAX_PERCENT / 100 - top - marginPx).coerceAtLeast(0)

/** A widget card in the stack is never shorter than this, in dp; nor taller than [MAX_CARD_BODY_DP]. */
const val MIN_WIDGET_CARD_DP = 96

/**
 * How tall a widget's card is in the stack, in dp: the provider's [targetCells] (Android 12's
 * targetCellHeight; a launcher cell is about 73 dp, less 16 for its padding) or else its
 * [minHeightDp], within [MIN_WIDGET_CARD_DP]..[MAX_CARD_BODY_DP].
 */
fun widgetCardDp(minHeightDp: Float, targetCells: Int): Int {
    val want = if (targetCells > 0) targetCells * 73 - 16 else minHeightDp.toInt()
    return want.coerceIn(MIN_WIDGET_CARD_DP, MAX_CARD_BODY_DP)
}

/** How tall [c]'s expanded card body is, in dp. */
fun cardBodyDp(c: IslandContent): Int {
    val buttons = if (c.actions.isNotEmpty() && c.live !is LiveDetail.Media) BUTTON_ROW_DP else 0
    val body = when (c.live) {
        is LiveDetail.Media -> 176 + (if (c.live.volume != null) MEDIA_VOLUME_DP else 0) + (if (c.live.output != null) MEDIA_OUTPUT_DP else 0)
        is LiveDetail.Charging -> 120
        is LiveDetail.Torch -> 116
        is LiveDetail.Navigation -> 112
        // Big ticking digits under the name; with no clock it reads like any other card.
        is LiveDetail.Clock -> if (c.live.base != null) 108 else 88
        // The caller's larger photo beside the name and the call's time as a headline.
        is LiveDetail.Call -> 96
        is LiveDetail.Volume -> if (c.live.streams.isEmpty()) 88 else 12 + c.live.streams.size * STREAM_ROW_DP + (if (c.live.ringer != null) 52 else 0)
        null -> if (c.detail != null) 96 else 80
        else -> 88
    }
    return min(MAX_CARD_BODY_DP, body + buttons)
}

/**
 * A dark container colour from a picture's colour, so white text always reads on it: same hue,
 * saturation capped, lightness set to 0.22.
 */
fun cardTint(argb: Int): Int {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val hi = max(r, max(g, b))
    val lo = min(r, min(g, b))
    val l = (hi + lo) / 2
    val d = hi - lo
    val s = if (d == 0f) 0f else d / (1 - abs(2 * l - 1))
    val h = when {
        d == 0f -> 0f
        hi == r -> 60 * (((g - b) / d) % 6)
        hi == g -> 60 * ((b - r) / d + 2)
        else -> 60 * ((r - g) / d + 4)
    }.let { if (it < 0) it + 360 else it }
    return hsl(h, min(s, 0.6f), 0.22f)
}

private fun hsl(h: Float, s: Float, l: Float): Int {
    val c = (1 - abs(2 * l - 1)) * s
    val x = c * (1 - abs((h / 60) % 2 - 1))
    val m = l - c / 2
    val (r, g, b) = when ((h / 60).toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun ch(v: Float) = ((v + m) * 255 + 0.5f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
}

/** What a chronometer shows at [now]: time since [base], or left until it when counting down. */
fun clockMs(base: Long, countDown: Boolean, now: Long): Long =
    if (countDown) max(0, base - now) else max(0, now - base)

/** One music bar's height (0.25..1) at [tMs]: up for [halfMs], then down again. */
fun barLevel(tMs: Long, halfMs: Int): Float {
    val phase = (tMs % (2L * halfMs)).toFloat() / halfMs // 0..2
    val up = if (phase <= 1f) phase else 2f - phase
    return 0.25f + 0.75f * up
}

private val BAR_HALVES = intArrayOf(520, 380, 610, 450)

/** All four bars at [tMs]; each bounces at its own pace so they never line up. */
fun barLevels(tMs: Long): List<Float> = BAR_HALVES.map { barLevel(tMs, it) }
