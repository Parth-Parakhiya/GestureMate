package com.gesturemate.app

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Thin handles on the left and/or right edge of the screen (Samsung's One Hand
 * Operation+, Sony's Side Sense). Each handle tells swipes in (straight, up,
 * down, and hold) and slides along the edge apart; taps are handed to the
 * service, which passes them through to the app or counts a double tap.
 *
 * With gesture navigation the handle keeps Android's back swipe off its own
 * length only (Android caps that at 200 dp per edge).
 */
class EdgeHandles(
    private val service: AccessibilityService,
    private val listener: Listener,
) {
    interface Listener {
        fun onEdgeMove(side: Side, move: EdgeMove)
        fun onEdgeTap(side: Side, x: Float, y: Float)
        /** A swipe in went far enough to run if let go now. */
        fun onEdgeThreshold()

        /** It came back toward the edge: letting go now runs nothing. */
        fun onEdgeDisarmed()

        /** Live feedback while a finger is on a handle. */
        fun onEdgeDown(side: Side)

        /**
         * @param y finger height on screen
         * @param pull how far in, where 1 is far enough to count as a swipe
         * @param move the swipe it would be if let go now, or null for a slide along the edge
         * @param armed whether letting go now would run it
         */
        fun onEdgeDrag(side: Side, y: Float, pull: Float, move: EdgeMove?, armed: Boolean)
        fun onEdgeRelease(side: Side)

        /** The user moved or resized a handle in adjust mode. */
        fun onEdgeAdjusted(side: Side, positionPermille: Int, lengthDp: Int)
    }

    /** Where one handle sits: its centre (thousandths of the screen height) and its length. */
    data class Span(val positionPermille: Int, val lengthDp: Int)

    /**
     * [left]/[right] null = no handle on that side. [editing] shows the handles
     * large and draggable instead of reacting to gestures.
     */
    data class Config(
        val left: Span?,
        val right: Span?,
        val widthDp: Int,
        val style: HandleStyle,
        val holdSides: Set<Side>,
        val editing: Boolean = false,
        /** True: a long press does not pick the handle up. */
        val lockPosition: Boolean = false,
    ) {
        fun span(side: Side) = if (side == Side.LEFT) left else right
    }

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val handles = Side.entries.associateWith { Handle(it) }

    /** The window's view while it is on screen, for Android's own haptics (see GestureMateService.haptic). */
    val attachedView: android.view.View? get() = handles.values.firstOrNull { it.isAttachedToWindow }
    private var config: Config? = null

    fun show(config: Config) {
        val changed = config != this.config
        // Adjust mode taking over: a handle being carried goes back first.
        if (config.editing) handles.values.forEach { it.revertLift() }
        this.config = config
        handles.forEach { (side, handle) ->
            if (config.span(side) != null) handle.show(changed) else handle.hide()
        }
    }

    /** Re-measure after rotation or a display change. */
    fun relayout() {
        handles.values.forEach { if (it.shown) it.show(force = true) }
    }

    fun hide() = handles.values.forEach { it.hide() }

    /** Put back any handle that is picked up right now (screen off). */
    fun revertLift() = handles.values.forEach { it.revertLift() }

    fun hide(side: Side) = handles[side]?.hide()

    // Physical left/right edges on purpose (not start/end): the handle sits on that side of the glass.
    @SuppressLint("ViewConstructor", "RtlHardcoded")
    private inner class Handle(private val side: Side) : View(service) {
        var shown = false
            private set

        private val density = resources.displayMetrics.density
        private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        private val minSwipe = 40 * density
        private val handler = Handler(Looper.getMainLooper())
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pill = RectF()
        private val exclusion = Rect()
        private val exclusions = listOf(exclusion)

        private var downX = 0f
        private var downY = 0f
        private var anchorX = 0f
        private var anchorY = 0f
        private var pull = 0f
        private var pressed = false
        private val arm = EdgePull(threshold = 40 * density, hysteresis = 32 * density)
        private var consumed = false

        // Adjust mode: the handle's span in window pixels, and what the finger is doing to it.
        private var spanTop = 0f
        private var spanBottom = 0f
        private var drag = Drag.NONE
        private var dragOffset = 0f

        // Touch and hold: the handle picked up and carried by the finger.
        private var lifted = false
        private var downTime = 0L
        private var lastX = 0f
        private var lastY = 0f
        private var pointers = 1
        private var liftStartPermille = 0
        private var liftLengthPx = 0
        private var liftPermille = 0
        private var atLimit = false
        private var inStartBand = true
        private val editGeometry get() = config?.editing == true || lifted

        private val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or if (side == Side.LEFT) Gravity.LEFT else Gravity.RIGHT
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        }

        private val lift = Runnable {
            val c = config ?: return@Runnable
            val travel = hypot(lastX - downX, lastY - downY)
            val held = SystemClock.uptimeMillis() - downTime
            if (pressed && !consumed && !lifted && !c.editing &&
                EdgeLift.shouldLift(held, EdgeLift.timeoutMs(ViewConfiguration.getLongPressTimeout()), travel, slop, pointers, c.lockPosition)
            ) {
                pickUp(c)
            }
        }

        private val hold = Runnable {
            if (pressed && arm.armed && !consumed) {
                consumed = true
                listener.onEdgeMove(side, EdgeMove.SWIPE_IN_HOLD)
                settle()
            }
        }

        init {
            // Invisible gesture area: keep it out of the accessibility tree.
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }

        fun show(force: Boolean) {
            val c = config ?: return
            val span = c.span(side) ?: return
            val bounds = windowManager.currentWindowMetrics.bounds
            val length = min(span.lengthDp * density, bounds.height() * 0.9f).toInt()
            val center = bounds.height() * span.positionPermille / 1000f
            val top = (center - length / 2f).toInt().coerceIn(0, bounds.height() - length)
            if (editGeometry) {
                // The whole edge, wide enough to grab easily; the handle is drawn inside it.
                params.width = (EDIT_WIDTH_DP * density).toInt()
                params.height = bounds.height()
                params.y = 0
                if (drag == Drag.NONE && !lifted) {
                    spanTop = top.toFloat()
                    spanBottom = (top + length).toFloat()
                }
            } else {
                params.width = (c.widthDp * density).toInt()
                params.height = length
                params.y = top
            }
            if (shown) {
                if (force) runCatching { windowManager.updateViewLayout(this, params) }
                invalidate()
                return
            }
            shown = runCatching { windowManager.addView(this, params) }.isSuccess
        }

        fun hide() {
            if (!shown) return
            handler.removeCallbacksAndMessages(null)
            runCatching { windowManager.removeViewImmediate(this) }
            shown = false
            lifted = false
            pressed = false
            pull = 0f
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            // Keep Android's back swipe off this handle (gesture navigation).
            if (editGeometry) {
                systemGestureExclusionRects = emptyList()
            } else {
                exclusion.set(0, 0, width, height)
                systemGestureExclusionRects = exclusions
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (config?.editing == true) return adjust(event)
            val inward = if (side == Side.LEFT) event.rawX - downX else downX - event.rawX
            val dy = event.rawY - downY
            if (lifted) return carry(event, inward, dy)
            lastX = event.rawX
            lastY = event.rawY
            when (event.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN -> {
                    pointers = event.pointerCount
                    handler.removeCallbacks(lift)
                }
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    downTime = SystemClock.uptimeMillis()
                    pointers = 1
                    handler.removeCallbacks(lift)
                    if (config?.lockPosition != true) {
                        handler.postDelayed(lift, EdgeLift.timeoutMs(ViewConfiguration.getLongPressTimeout()))
                    }
                    anchorX = downX
                    anchorY = downY
                    pressed = true
                    arm.reset()
                    consumed = false
                    pull = 0f
                    invalidate()
                    listener.onEdgeDown(side)
                }
                MotionEvent.ACTION_MOVE -> if (!consumed) {
                    if (hypot(event.rawX - downX, event.rawY - downY) > slop) handler.removeCallbacks(lift)
                    pull = (inward / minSwipe).coerceIn(0f, 1f)
                    // Which swipe this is heading for: judge the direction as if it had gone far enough.
                    val heading = if (inward > slop) {
                        (EdgeGesture.classify(maxOf(inward, minSwipe), dy, slop, minSwipe) as? EdgeGesture.Result.Move)
                            ?.move?.takeIf { it in INWARD }
                    } else {
                        null
                    }
                    when (arm.move(inward, dy)) {
                        EdgePull.Change.ARMED -> {
                            haptic(ACTIVATE)
                            listener.onEdgeThreshold()
                        }
                        EdgePull.Change.DISARMED -> {
                            handler.removeCallbacks(hold)
                            haptic(DEACTIVATE)
                            listener.onEdgeDisarmed()
                        }
                        EdgePull.Change.NONE -> Unit
                    }
                    listener.onEdgeDrag(side, event.rawY, inward / minSwipe, heading, arm.armed)
                    if (arm.armed && config?.holdSides?.contains(side) == true &&
                        (hypot(event.rawX - anchorX, event.rawY - anchorY) > slop || !handler.hasCallbacks(hold))
                    ) {
                        anchorX = event.rawX
                        anchorY = event.rawY
                        handler.removeCallbacks(hold)
                        handler.postDelayed(hold, HOLD_MS)
                    }
                    invalidate()
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(hold)
                    handler.removeCallbacks(lift)
                    if (!consumed && EdgeLift.tapAllowed(lifted)) {
                        // Only a swipe still armed runs (pulled back toward the edge, it's let go).
                        val r = if (arm.release(inward, dy)) {
                            EdgeGesture.classify(maxOf(inward, minSwipe), dy, slop, minSwipe)
                        } else {
                            EdgeGesture.classify(inward, dy, slop, minSwipe).let {
                                if (it is EdgeGesture.Result.Move && it.move in INWARD) EdgeGesture.Result.Nothing else it
                            }
                        }
                        when (r) {
                            EdgeGesture.Result.Tap -> listener.onEdgeTap(side, downX, downY)
                            is EdgeGesture.Result.Move -> listener.onEdgeMove(side, r.move)
                            EdgeGesture.Result.Nothing -> Unit
                        }
                    }
                    settle()
                }
                MotionEvent.ACTION_CANCEL -> {
                    // e.g. Android's back gesture took over.
                    handler.removeCallbacks(hold)
                    handler.removeCallbacks(lift)
                    settle()
                }
            }
            return true
        }

        /** Touch and hold worked: the handle follows the finger along the edge until it is let go. */
        private fun pickUp(c: Config) {
            val span = c.span(side) ?: return
            val bounds = windowManager.currentWindowMetrics.bounds
            liftStartPermille = span.positionPermille
            liftPermille = span.positionPermille
            liftLengthPx = min(span.lengthDp * density, bounds.height() * 0.9f).toInt()
            atLimit = false
            inStartBand = true
            lifted = true
            consumed = true // nothing after the pick-up is ever a tap or a swipe
            handler.removeCallbacks(hold)
            if (BuildConfig.DEBUG) Log.d("GestureMate", "edge lift ${side.name.lowercase()}")
            liftHaptic(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.DRAG_START else HapticFeedbackConstants.LONG_PRESS, 0)
            listener.onEdgeRelease(side)
            pressed = true
            placeLifted(bounds.height())
            show(force = true)
        }

        private fun placeLifted(screenH: Int) {
            val centre = liftPermille * screenH / 1000f
            spanTop = centre - liftLengthPx / 2f
            spanBottom = spanTop + liftLengthPx
        }

        private fun carry(event: MotionEvent, inward: Float, dy: Float): Boolean {
            val screenH = windowManager.currentWindowMetrics.bounds.height()
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    liftPermille = EdgeLift.permille(liftStartPermille, dy, screenH, liftLengthPx)
                    placeLifted(screenH)
                    val limit = EdgeLift.atLimit(liftStartPermille, dy, screenH, liftLengthPx)
                    if (limit && !atLimit) liftHaptic(HapticFeedbackConstants.SEGMENT_TICK)
                    atLimit = limit
                    val band = abs(dy) < START_BAND_DP * density
                    if (band && !inStartBand) liftHaptic(HapticFeedbackConstants.SEGMENT_TICK)
                    inStartBand = band
                    invalidate()
                }
                MotionEvent.ACTION_UP -> finishLift(screenH, dy, inward, cancelled = false)
                MotionEvent.ACTION_CANCEL -> finishLift(screenH, dy, inward, cancelled = true)
                else -> Unit
            }
            return true
        }

        private fun finishLift(screenH: Int, dy: Float, inward: Float, cancelled: Boolean) {
            val result = if (cancelled) {
                EdgeLift.Drop.Revert
            } else {
                EdgeLift.drop(liftStartPermille, dy, inward, screenH, liftLengthPx, NO_MOVE_DP * density, CANCEL_INWARD_DP * density)
            }
            if (BuildConfig.DEBUG) {
                Log.d("GestureMate", "edge drop ${side.name.lowercase()} " + when (result) {
                    is EdgeLift.Drop.Save -> "Save ${result.permille}"
                    else -> result.toString().substringAfterLast('.')
                })
            }
            when (result) {
                is EdgeLift.Drop.Save -> {
                    val span = config?.span(side)
                    if (span != null) {
                        listener.onEdgeAdjusted(side, result.permille, span.lengthDp)
                        // The new place right away, before the service has re-read its settings.
                        config = config?.let {
                            val moved = span.copy(positionPermille = result.permille)
                            if (side == Side.LEFT) it.copy(left = moved) else it.copy(right = moved)
                        }
                    }
                    liftHaptic(HapticFeedbackConstants.GESTURE_END)
                }
                EdgeLift.Drop.Revert -> liftHaptic(HapticFeedbackConstants.REJECT)
                EdgeLift.Drop.Keep -> Unit
            }
            lifted = false
            pressed = false
            pull = 0f
            if (shown) show(force = true)
            invalidate()
        }

        /** Put a picked-up handle back where it was (screen off). */
        fun revertLift() {
            if (!lifted) return
            if (BuildConfig.DEBUG) Log.d("GestureMate", "edge drop ${side.name.lowercase()} Revert")
            lifted = false
            pressed = false
            if (shown) show(force = true)
            invalidate()
        }

        private fun liftHaptic(constant: Int, minSdk: Int = 0) {
            if (Build.VERSION.SDK_INT >= minSdk && Prefs.vibrates(context)) performHapticFeedback(constant)
        }

        /** Adjust mode: drag the handle to move it, or one of its ends to resize it. */
        private fun adjust(event: MotionEvent): Boolean {
            val y = event.y
            val minLength = MIN_LENGTH_DP * density
            val maxLength = GesturePrefs.MAX_EXCLUSION_DP * density
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val grab = GRAB_DP * density
                    drag = when {
                        abs(y - spanTop) <= grab -> Drag.TOP
                        abs(y - spanBottom) <= grab -> Drag.BOTTOM
                        else -> Drag.MOVE
                    }
                    if (drag == Drag.MOVE && (y < spanTop || y > spanBottom)) {
                        // Pressed off the handle: bring it under the finger.
                        val half = (spanBottom - spanTop) / 2
                        spanTop = y - half
                        spanBottom = y + half
                    }
                    dragOffset = y - spanTop
                    // Picked up: Android's drag-start haptic (14+), the tick before.
                    if (Build.VERSION.SDK_INT >= 34) haptic(HapticFeedbackConstants.DRAG_START) else listener.onEdgeThreshold()
                }
                MotionEvent.ACTION_MOVE -> {
                    val h = height.toFloat()
                    when (drag) {
                        Drag.MOVE -> {
                            val length = spanBottom - spanTop
                            spanTop = (y - dragOffset).coerceIn(0f, h - length)
                            spanBottom = spanTop + length
                        }
                        Drag.TOP -> spanTop = y.coerceIn(
                            maxOf(0f, spanBottom - maxLength),
                            spanBottom - minLength,
                        )
                        Drag.BOTTOM -> spanBottom = y.coerceIn(
                            spanTop + minLength,
                            minOf(h, spanTop + maxLength),
                        )
                        Drag.NONE -> Unit
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (drag != Drag.NONE && height > 0) {
                        val center = (spanTop + spanBottom) / 2
                        listener.onEdgeAdjusted(
                            side,
                            (center / height * 1000).toInt().coerceIn(0, 1000),
                            ((spanBottom - spanTop) / density).toInt(),
                        )
                    }
                    drag = Drag.NONE
                }
            }
            pressed = drag != Drag.NONE
            invalidate()
            return true
        }

        /** Android's own back-arrow haptics (14+), only when letting go would now do something else. */
        private fun haptic(constant: Int) {
            if (Build.VERSION.SDK_INT >= 34 && Prefs.vibrates(context)) performHapticFeedback(constant)
        }

        private fun settle() {
            pressed = false
            arm.reset()
            pull = 0f
            invalidate()
            listener.onEdgeRelease(side)
        }

        override fun onDraw(canvas: Canvas) {
            val c = config ?: return
            val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            if (c.editing || lifted) return drawEditing(canvas, dark)
            val baseAlpha = when (c.style) {
                HandleStyle.HIDDEN -> 0f
                HandleStyle.SUBTLE -> 0.35f
                HandleStyle.VISIBLE -> 0.75f
            }
            val alpha = if (pressed) maxOf(baseAlpha, 0.5f + 0.45f * pull) else baseAlpha
            if (alpha <= 0f) return
            paint.color = context.getColor(
                if (arm.armed || c.style == HandleStyle.VISIBLE) {
                    if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600
                } else {
                    if (dark) android.R.color.system_neutral1_100 else android.R.color.system_neutral1_700
                },
            )
            paint.alpha = (alpha * 255).toInt()
            val thickness = (if (c.style == HandleStyle.VISIBLE) 5f else 4f) * density + pull * 4 * density
            val inset = 3 * density + pull * 3 * density
            val vPad = height * 0.12f
            if (side == Side.LEFT) {
                pill.set(inset, vPad, inset + thickness, height - vPad)
            } else {
                pill.set(width - inset - thickness, vPad, width - inset, height - vPad)
            }
            canvas.drawRoundRect(pill, thickness, thickness, paint)
        }

        /** Adjust mode: a faint track along the edge, the handle in the accent colour, and grips on its ends. */
        private fun drawEditing(canvas: Canvas, dark: Boolean) {
            val accent = context.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
            val thickness = (if (pressed) 10f else 8f) * density
            // Far enough in that the round grips aren't cut off by a curved screen edge.
            val inset = 14 * density
            val left = if (side == Side.LEFT) inset else width - inset - thickness
            // Track.
            paint.color = accent
            paint.alpha = 50
            val track = 2 * density
            val trackX = left + thickness / 2 - track / 2
            pill.set(trackX, 0f, trackX + track, height.toFloat())
            canvas.drawRoundRect(pill, track, track, paint)
            // Handle.
            paint.alpha = 255
            pill.set(left, spanTop, left + thickness, spanBottom)
            canvas.drawRoundRect(pill, thickness, thickness, paint)
            // Grips at both ends.
            val r = 7 * density
            val cx = left + thickness / 2
            paint.color = context.getColor(if (dark) android.R.color.system_neutral1_900 else android.R.color.white)
            canvas.drawCircle(cx, spanTop, r, paint)
            canvas.drawCircle(cx, spanBottom, r, paint)
            paint.color = accent
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f * density
            canvas.drawCircle(cx, spanTop, r, paint)
            canvas.drawCircle(cx, spanBottom, r, paint)
            paint.style = Paint.Style.FILL
        }
    }

    private enum class Drag { NONE, MOVE, TOP, BOTTOM }

    companion object {
        const val HOLD_MS = 380L
        private const val EDIT_WIDTH_DP = 44
        private const val NO_MOVE_DP = 8
        private const val CANCEL_INWARD_DP = 96
        private const val START_BAND_DP = 12
        private const val MIN_LENGTH_DP = 64
        private const val GRAB_DP = 28
        private val ACTIVATE = if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else 0
        private val DEACTIVATE = if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE else 0
        private val INWARD = setOf(EdgeMove.SWIPE_IN, EdgeMove.SWIPE_IN_UP, EdgeMove.SWIPE_IN_DOWN)
    }
}
