package com.gesturemate.app

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * A movable button over other apps (Apple's AssistiveTouch, Xiaomi's Quick
 * Ball). Tap, double-tap and long-press each run an action. Drag it anywhere;
 * on release it springs to the nearest side. It fades while not in use.
 */
class FloatingButton(
    private val service: AccessibilityService,
    private val listener: Listener,
) {
    enum class Press { TAP, DOUBLE, LONG }

    interface Listener {
        fun onBubble(press: Press, side: Side)
        fun hasAction(press: Press): Boolean
        /** The button came to rest on [side], at [yFraction] of the screen height, tucked into the edge or not. */
        fun onBubbleMoved(side: Side, yFraction: Float, tucked: Boolean)

        /** TalkBack's "Hide for 1 hour". */
        fun onBubbleHideHour()

        /** TalkBack's "Open menu". */
        fun onBubbleOpenMenu()
    }

    /** [leftInsetDp]/[rightInsetDp]: room to leave for an edge handle so the button never covers it. */
    data class Config(
        val sizeDp: Int,
        val idleAlpha: Float,
        val side: Side,
        val yFraction: Float,
        val leftInsetDp: Int = 0,
        val rightInsetDp: Int = 0,
        /** Tucked into its edge, with only part of it showing. */
        val tucked: Boolean = false,
        /** Top of the keyboard when the button should stay above it, else null. */
        val imeTop: Int? = null,
    )

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val view = Bubble()

    /** The window's view while it is on screen, for Android's own haptics (see GestureMateService.haptic). */
    val attachedView: android.view.View? get() = view.takeIf { it.isAttachedToWindow }
    private var config: Config? = null
    private var shown = false
    private var tucked = false
    private val accessibility = service.getSystemService(AccessibilityManager::class.java)

    @SuppressLint("RtlHardcoded") // x is measured from the physical left edge
    private val params = WindowManager.LayoutParams(
        1, 1,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
    }

    fun show(config: Config) {
        val sizeChanged = config.sizeDp != this.config?.sizeDp
        val old = this.config
        val moved = config.side != old?.side || config.yFraction != old.yFraction ||
            config.leftInsetDp != old.leftInsetDp || config.rightInsetDp != old.rightInsetDp ||
            config.tucked != old.tucked
        val keyboardMoved = old != null && config.imeTop != old.imeTop
        this.config = config
        val px = (config.sizeDp * view.density).toInt()
        params.width = px
        params.height = px
        if (!shown || sizeChanged || moved) {
            tucked = config.tucked
            place(config.side, config.yFraction)
        } else if (keyboardMoved) {
            // The keyboard came or went: slide out of its way, or back.
            view.glide(params.x, y(config.yFraction), overshoot = false)
        }
        if (shown) {
            runCatching { windowManager.updateViewLayout(view, params) }
            view.idle()
            return
        }
        shown = runCatching { windowManager.addView(view, params) }.isSuccess
        if (shown) view.idle()
    }

    fun hide() {
        if (!shown) return
        view.cancel()
        runCatching { windowManager.removeViewImmediate(view) }
        shown = false
    }

    fun relayout() {
        val c = config ?: return
        if (shown) {
            place(c.side, c.yFraction)
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private fun bounds() = windowManager.currentWindowMetrics.bounds

    private fun margin(side: Side): Int {
        val inset = config?.let { if (side == Side.LEFT) it.leftInsetDp else it.rightInsetDp } ?: 0
        return ((6 + inset) * view.density).toInt()
    }

    /** Middle of the button, in screen pixels from the top (the panel opens beside it). */
    val centerY: Float get() = params.y + params.height / 2f

    /** Where the button is now, in screen pixels (the menu opens beside it). */
    val frame: android.graphics.Rect get() = android.graphics.Rect(params.x, params.y, params.x + params.width, params.y + params.height)

    /** Springs to the other screen side (the menu's "Move to other side"). */
    fun moveToOtherSide() = view.moveToOtherSide()

    /** Left of the button when resting against [side]'s edge, tucked in or not. */
    private fun restX(side: Side, tucked: Boolean): Int {
        val b = bounds()
        return when {
            tucked -> BubbleTuck.tuckedLeft(side == Side.RIGHT, params.width, b.width())
            side == Side.LEFT -> margin(side)
            else -> b.width() - params.width - margin(side)
        }
    }

    /** Top of the button for [yFraction], moved above the keyboard when the choice says so. */
    private fun y(yFraction: Float): Int {
        val b = bounds()
        val base = (yFraction * b.height()).toInt().coerceIn(0, b.height() - params.height)
        val above = BubbleKeyboard.y(base, params.height, config?.imeTop, (KEYBOARD_GAP_DP * view.density).toInt())
        if (above != base) log("bubble above keyboard y=$above")
        return above
    }

    private fun place(side: Side, yFraction: Float) {
        params.x = restX(side, tucked)
        params.y = y(yFraction)
    }

    private fun log(message: String) {
        if (BuildConfig.DEBUG) android.util.Log.d("GestureMate", message)
    }

    @SuppressLint("ViewConstructor")
    private inner class Bubble : View(service) {
        val density = resources.displayMetrics.density
        private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        private val handler = Handler(Looper.getMainLooper())
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false
        private var longFired = false
        private var tapsPending = 0
        private var snap: ValueAnimator? = null

        private val longPress = Runnable {
            if (!dragging && !tucked && listener.hasAction(Press.LONG)) {
                longFired = true
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                listener.onBubble(Press.LONG, currentSide())
            }
        }
        private val singleTap = Runnable {
            tapsPending = 0
            listener.onBubble(Press.TAP, currentSide())
        }
        private val fade = Runnable {
            animate().alpha(idleAlpha()).scaleX(1f).scaleY(1f).setDuration(BubbleFade.FADE_MS).start()
        }

        init {
            contentDescription = context.getString(R.string.bubble_label)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        }

        /** The resting look, as a fraction: the chosen one, kept clear of invisible, and full with TalkBack. */
        private fun idleAlpha(): Float =
            BubbleFade.alpha(((config?.idleAlpha ?: 0.5f) * 100).roundToInt(), accessibility.isTouchExplorationEnabled) / 100f

        fun currentSide(): Side = if (params.x + params.width / 2 < bounds().width() / 2) Side.LEFT else Side.RIGHT

        fun idle() {
            handler.removeCallbacks(fade)
            animate().cancel()
            alpha = 1f
            handler.postDelayed(fade, BubbleFade.IDLE_MS)
        }

        fun cancel() {
            handler.removeCallbacksAndMessages(null)
            snap?.cancel()
            tapsPending = 0
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snap?.cancel()
                    handler.removeCallbacks(fade)
                    animate().alpha(1f).scaleX(0.9f).scaleY(0.9f).setDuration(90).start()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    longFired = false
                    handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && hypot(dx, dy) > slop) {
                        dragging = true
                        handler.removeCallbacks(longPress)
                        handler.removeCallbacks(singleTap)
                        tapsPending = 0
                        animate().scaleX(1.08f).scaleY(1.08f).setDuration(120).start()
                    }
                    if (dragging) {
                        params.x = (startX + dx).toInt()
                        params.y = (startY + dy).toInt()
                        runCatching { windowManager.updateViewLayout(this, params) }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPress)
                    animate().scaleX(1f).scaleY(1f).setDuration(150).start()
                    when {
                        dragging -> settle()
                        tucked -> untuck()
                        longFired -> Unit
                        else -> onTap()
                    }
                    handler.postDelayed(fade, BubbleFade.IDLE_MS)
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                    if (dragging) settle()
                    handler.postDelayed(fade, BubbleFade.IDLE_MS)
                }
            }
            return true
        }

        private fun onTap() {
            if (!listener.hasAction(Press.DOUBLE)) {
                listener.onBubble(Press.TAP, currentSide())
                return
            }
            tapsPending++
            if (tapsPending >= 2) {
                handler.removeCallbacks(singleTap)
                tapsPending = 0
                listener.onBubble(Press.DOUBLE, currentSide())
            } else {
                handler.postDelayed(singleTap, ViewConfiguration.getDoubleTapTimeout().toLong() + 40)
            }
        }

        /** Slides to [toX], [toY] (the spring only for the move to an edge); [onEnd] runs once it has landed. */
        fun glide(toX: Int, toY: Int, overshoot: Boolean, onEnd: () -> Unit = {}) {
            snap?.cancel()
            val fromX = params.x
            val fromY = params.y
            snap = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 320
                interpolator = if (overshoot) OvershootInterpolator(1.2f) else DecelerateInterpolator()
                addUpdateListener {
                    val t = it.animatedValue as Float
                    params.x = (fromX + (toX - fromX) * t).toInt()
                    params.y = (fromY + (toY - fromY) * t).toInt()
                    runCatching { windowManager.updateViewLayout(this@Bubble, params) }
                }
                // Save once it has landed, so saving doesn't move it mid-animation.
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: android.animation.Animator) { cancelled = true }
                    override fun onAnimationEnd(animation: android.animation.Animator) { if (!cancelled) onEnd() }
                })
                start()
            }
        }

        /** After a drag: tuck into the edge when mostly past it, else spring to the nearest side. */
        private fun settle() {
            val b = bounds()
            val side = currentSide()
            val y = params.y.coerceIn(0, b.height() - params.height)
            tucked = BubbleTuck.shouldTuck(params.x.toFloat(), params.width, b.width())
            val tuckedNow = tucked
            if (tuckedNow) log("bubble tuck")
            glide(restX(side, tuckedNow), y, overshoot = !tuckedNow) {
                listener.onBubbleMoved(side, y.toFloat() / b.height(), tuckedNow)
            }
        }

        /** A tap on the tucked button brings it out to its normal place at the edge. */
        private fun untuck() = restAt(currentSide(), "bubble untuck")

        /** TalkBack's alternative to dragging. */
        fun moveToOtherSide() = restAt(if (currentSide() == Side.LEFT) Side.RIGHT else Side.LEFT, "bubble move side")

        private fun restAt(side: Side, logged: String) {
            log(logged)
            tucked = false
            val b = bounds()
            // Keep the saved height, not the one the keyboard pushed the button to.
            val saved = config?.yFraction ?: (params.y.toFloat() / b.height())
            glide(restX(side, false), params.y, overshoot = true) { listener.onBubbleMoved(side, saved, false) }
        }

        override fun onDraw(canvas: Canvas) {
            val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val r = width / 2f
            // Outer disc, ring and centre dot in the wallpaper colours.
            paint.style = Paint.Style.FILL
            paint.color = context.getColor(if (dark) android.R.color.system_neutral1_800 else android.R.color.system_neutral1_900)
            paint.alpha = 225
            canvas.drawCircle(r, r, r, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * 0.1f
            paint.color = context.getColor(android.R.color.system_accent1_200)
            paint.alpha = 150
            canvas.drawCircle(r, r, r * 0.62f, paint)
            paint.style = Paint.Style.FILL
            paint.alpha = 255
            canvas.drawCircle(r, r, r * 0.36f, paint)
        }

        // TalkBack: tap and long-press as accessibility actions.
        override fun performClick(): Boolean {
            super.performClick()
            if (tucked) untuck() else listener.onBubble(Press.TAP, currentSide())
            return true
        }

        override fun performLongClick(): Boolean {
            super.performLongClick()
            if (listener.hasAction(Press.LONG)) listener.onBubble(Press.LONG, currentSide())
            return true
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            // TalkBack says what a tap does, and offers the double-tap action in its actions menu.
            info.contentDescription = context.getString(
                R.string.bubble_label_action, actionName(GesturePrefs.action(context, GesturePrefs.BUBBLE_TAP)),
            )
            info.isClickable = true
            info.isLongClickable = listener.hasAction(Press.LONG)
            info.addAction(
                AccessibilityNodeInfo.AccessibilityAction(R.id.bubble_open_menu_action, context.getString(R.string.s8_bubble_open_menu)),
            )
            info.addAction(
                AccessibilityNodeInfo.AccessibilityAction(R.id.bubble_move_side_action, context.getString(R.string.s8_bubble_move_side)),
            )
            info.addAction(
                AccessibilityNodeInfo.AccessibilityAction(R.id.bubble_hide_hour_action, context.getString(R.string.s8_bubble_hide_hour)),
            )
            if (listener.hasAction(Press.DOUBLE)) {
                info.addAction(
                    AccessibilityNodeInfo.AccessibilityAction(
                        R.id.bubble_double_action,
                        context.getString(
                            R.string.bubble_double_action, actionName(GesturePrefs.action(context, GesturePrefs.BUBBLE_DOUBLE)),
                        ),
                    ),
                )
            }
        }

        override fun performAccessibilityAction(action: Int, arguments: android.os.Bundle?): Boolean {
            if (action == R.id.bubble_double_action && listener.hasAction(Press.DOUBLE)) {
                listener.onBubble(Press.DOUBLE, currentSide())
                return true
            }
            if (action == R.id.bubble_open_menu_action) {
                listener.onBubbleOpenMenu()
                return true
            }
            if (action == R.id.bubble_move_side_action) {
                moveToOtherSide()
                return true
            }
            if (action == R.id.bubble_hide_hour_action) {
                listener.onBubbleHideHour()
                return true
            }
            return super.performAccessibilityAction(action, arguments)
        }

        private fun actionName(choice: ActionChoice): String =
            if (choice.action == TapAction.OPEN_APP && choice.app != null) {
                context.getString(R.string.action_open_app_named, ShortcutsPanel.appLabel(context, choice.app))
            } else {
                context.getString(choice.action.label)
            }
    }

    companion object {
        private const val KEYBOARD_GAP_DP = 8
    }
}
