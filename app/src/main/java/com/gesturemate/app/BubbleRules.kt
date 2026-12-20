package com.gesturemate.app

import kotlin.math.roundToInt

/** Tucking the floating button into a screen edge, leaving a part of it showing. */
object BubbleTuck {
    /** The share of the button that stays on screen while tucked. */
    const val VISIBLE = 0.4f

    /** More than half the button is past the left or the right edge. */
    fun shouldTuck(leftPx: Float, sizePx: Int, screenW: Int): Boolean =
        leftPx < -sizePx / 2f || leftPx > screenW - sizePx / 2f

    fun tuckedLeft(rightSide: Boolean, sizePx: Int, screenW: Int): Int {
        val shown = (sizePx * VISIBLE).roundToInt()
        return if (rightSide) screenW - shown else shown - sizePx
    }
}

/** Keeping the floating button clear of the keyboard. */
object BubbleKeyboard {
    const val HIDE = "hide"
    const val ABOVE = "above"
    const val SHOW = "show"

    /** The button's top: unchanged unless the keyboard (top at [imeTop]) would cover it. */
    fun y(buttonY: Int, sizePx: Int, imeTop: Int?, marginPx: Int): Int =
        if (imeTop == null || buttonY + sizePx + marginPx <= imeTop) buttonY
        else (imeTop - sizePx - marginPx).coerceAtLeast(0)
}

/** What the keyboard setting reads as: the new choice, else what the old hide-while-typing switch said. */
object BubbleKeyboardChoice {
    fun resolve(saved: String?, oldHideSwitch: Boolean): String = when (saved) {
        BubbleKeyboard.HIDE, BubbleKeyboard.ABOVE, BubbleKeyboard.SHOW -> saved
        else -> if (oldHideSwitch) BubbleKeyboard.HIDE else BubbleKeyboard.SHOW
    }
}

/** How the idle floating button fades. */
object BubbleFade {
    const val IDLE_MS = 3000L
    const val FADE_MS = 1000L
    const val MIN_ALPHA = 20

    /** Percent: the chosen one but never below [MIN_ALPHA], and fully visible with TalkBack on. */
    fun alpha(chosenPercent: Int, touchExploration: Boolean): Int =
        if (touchExploration) 100 else chosenPercent.coerceAtLeast(MIN_ALPHA)
}

/** When the floating button is hidden on purpose: for a while, or in some apps. */
object BubbleHide {
    /** "Hide for 1 hour" lasts this long. */
    const val HOUR_MS = 60L * 60 * 1000

    /** Hidden until [untilMs] has passed, or while [pkg] is one of [hiddenApps]. */
    fun hiddenNow(untilMs: Long, nowMs: Long, pkg: String?, hiddenApps: Set<String>): Boolean =
        nowMs < untilMs || (pkg != null && pkg in hiddenApps)

    /**
     * The app "Hide in this app" would hide the button in, or null when it isn't offered: on the lock
     * screen, on the launcher, with no app in front, or in GestureMate itself.
     */
    fun hideAppTarget(pkg: String?, isHome: Boolean, locked: Boolean, ownPkg: String): String? =
        pkg?.takeIf { !locked && !isHome && it != ownPkg }

    /** How long to wait before the button comes back, or null if no timed hide is running. */
    fun returnDelayMs(untilMs: Long, nowMs: Long): Long? = (untilMs - nowMs).takeIf { it > 0 }
}
