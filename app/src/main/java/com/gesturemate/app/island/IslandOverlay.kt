package com.gesturemate.app.island

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import com.gesturemate.app.ISLAND_CARD_FONT_CAP
import com.gesturemate.app.cappedDensity
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.gesturemate.app.OverlayLifecycle
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Does this accessibility event from inside the open stack restart its idle timer? TalkBack's
 * swipe-to-next moves focus without touching the screen, so focus moves count as touches, and
 * so do scrolls and clicks.
 */
fun pokesStack(eventType: Int): Boolean = eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED ||
    eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED || eventType == AccessibilityEvent.TYPE_VIEW_CLICKED

/**
 * The drawing window's flags. Closed it only draws. The lone widget card's window takes touches
 * (those beside the card close it). The open stack's also takes focus, so Back reaches it, but
 * leaves the app's keyboard alone ([FLAG_ALT_FOCUSABLE_IM]); touches beyond it still go through,
 * and it hears them (FLAG_WATCH_OUTSIDE_TOUCH) so it can close.
 */
fun drawWindowFlags(widgetOpen: Boolean, stackOpen: Boolean): Int {
    var f = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    if (widgetOpen || stackOpen) f = f and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
    if (stackOpen) {
        f = (f and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()) or
            WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
    }
    return f
}

/**
 * Does a touch outside the open stack's window close it? Yes, unless it is on the band (the
 * touch window, whose own gestures count). Android hides where a touch in another app's window
 * landed (0, 0): that is outside too.
 */
fun outsideClosesStack(rawX: Float, rawY: Float, band: Box?): Boolean {
    if (rawX == 0f && rawY == 0f) return true
    val b = band ?: return true
    return !(rawX >= b.left && rawX < b.right && rawY >= b.top && rawY < b.bottom)
}

/** Shared between the touch window and the cards: what can be touched and what is being touched. */
class IslandInput {
    val targets = HitTargets()
    /** The button under the finger, drawn pressed. */
    var pressed by mutableStateOf<String?>(null)
    /** A finger rests on the pill itself (not on one of its buttons or sliders). */
    var held by mutableStateOf(false)
    /** The seek bar being dragged and where to (0..1). */
    var seeking by mutableStateOf<Pair<String, Float>?>(null)
    /** The widgets in the user's order, with their providers' info; a lone widget card shows the first. */
    var widgets by mutableStateOf<List<Pair<WidgetRef, AppWidgetProviderInfo>>>(emptyList())
    /** Makes a view for a widget card coming on screen (null if it can't). */
    var openWidget: (Int) -> AppWidgetHostView? = { null }
    /** Lets a widget card's view go when the card leaves the screen. */
    var closeWidget: (AppWidgetHostView) -> Unit = {}
    /** How tall the open stack is drawn, in px: all of it, or what fits in its window. */
    var stackShown by mutableIntStateOf(0)
    /** The open stack's bounds on screen (null while it is closed): touches beyond them close it. */
    var stackBox: Box? = null
    /** Opens the app of the stack's live card with this activity key. */
    var openCard: (String) -> Unit = {}
    /** Closes the stack, saying why ("drag"). */
    var closeStack: (String) -> Unit = {}
    /** The open stack was touched or scrolled: it stays open a while longer. */
    var poke: () -> Unit = {}
    /** A sideways drag on the island, in px, while the finger is down (0 otherwise). */
    var dragX by mutableFloatStateOf(0f)
    /** The last switch between activities: 1 to the next, -1 to the previous, 0 none lately. */
    var switchDir by mutableIntStateOf(0)
    /** When that switch happened (uptime ms), so the page dots can show for a moment. */
    var switchedAt by mutableLongStateOf(0L)
    /** Moves to the next (1) or previous (-1) activity, e.g. from a tap on the circle beside the pill. */
    var cycle: (Int) -> Unit = {}
}

/**
 * Two windows: a full-width one that only draws (never takes a touch), and a small invisible
 * one kept exactly over the pill that does take touches. So the island never blocks anything
 * outside its own shape, and a tap outside it while expanded comes in as [onOutside].
 * While the stack is open the drawing window takes its own touches and Back, and the touch
 * window keeps only the band at the top: a live card's tap comes in as [onOpenCard] (its key),
 * a drag or Back that closes it as [onStackClose] (why), any touch or scroll as [onStackTouch].
 */
class IslandOverlay(
    private val service: AccessibilityService,
    private val onGesture: (IslandGesture) -> Unit,
    private val onOutside: () -> Unit,
    private val onOpenCard: (String) -> Unit,
    private val onStackClose: (String) -> Unit,
    private val onStackTouch: () -> Unit,
    /** One of the island's windows was just added: anything that must stay on top goes back over it. */
    private val onWindowAdded: () -> Unit = {},
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    // Not "handler": inside TouchView that name would mean View.getHandler(), which is null while detached.
    private val mainHandler = Handler(Looper.getMainLooper())

    private var state by mutableStateOf(IslandState.View(null, null, null, false))
    private var geo by mutableStateOf<IslandGeometry?>(null)
    private var haptics = true
    private val input = IslandInput().apply {
        cycle = { step -> onGesture(if (step > 0) IslandGesture.NEXT_ACTIVITY else IslandGesture.PREVIOUS_ACTIVITY) }
        openCard = { key -> onOpenCard(key) }
        closeStack = { why -> onStackClose(why) }
        poke = { onStackTouch() }
    }
    private val settle = Runnable { input.switchDir = 0 }

    private var drawView: DrawRoot? = null
    private var owner: OverlayLifecycle? = null
    private val touch = TouchView(service)
    private var touchShown = false
    private var bounds: Box? = null

    private val drawParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        1,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        drawWindowFlags(widgetOpen = false, stackOpen = false),
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
        title = "GestureMateIsland"
    }

    private val touchParams = WindowManager.LayoutParams(
        1,
        1,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
        title = "GestureMateIslandTouch"
    }

    val isShown: Boolean get() = drawView != null

    // WindowManager can throw during unbind or display changes; a crash here would make
    // Android switch the accessibility service off, so every call is wrapped.
    fun show(view: IslandState.View, geo: IslandGeometry, haptics: Boolean) {
        this.haptics = haptics
        this.state = view
        this.geo = geo
        touch.describe(view)
        val height = windowHeight(geo, view)
        val v = drawView
        if (v == null) {
            drawParams.height = height
            attach()
        } else if (drawParams.height != height) {
            drawParams.height = height
            runCatching { windowManager.updateViewLayout(v, drawParams) }
        }
        // An open widget card or stack shows its own views to TalkBack; otherwise the touch window
        // speaks for the island. Android only reports windows that take touches to accessibility
        // services, so the drawing window takes them while the widget card is open (a touch that
        // lands on it, beside the card, closes the card like any touch outside), and while the
        // stack is open (its cards take their own touches; see DrawRoot).
        val dv = drawView ?: return
        val open = view.widgetOpen || view.stackOpen
        dv.stackOpen = view.stackOpen
        dv.importantForAccessibility =
            if (open) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val flags = drawWindowFlags(view.widgetOpen, view.stackOpen)
        if (flags != drawParams.flags) {
            drawParams.flags = flags
            runCatching { windowManager.updateViewLayout(dv, drawParams) }
        }
    }

    /** The island is moving to the next (1) or previous (-1) activity: content slides that way. */
    fun switched(dir: Int) {
        input.switchDir = dir
        input.switchedAt = android.os.SystemClock.uptimeMillis()
        mainHandler.removeCallbacks(settle)
        mainHandler.postDelayed(settle, 700)
    }

    fun setWidgets(
        widgets: List<Pair<WidgetRef, AppWidgetProviderInfo>>,
        open: (Int) -> AppWidgetHostView?,
        close: (AppWidgetHostView) -> Unit,
    ) {
        input.openWidget = open
        input.closeWidget = close
        input.widgets = widgets
    }

    fun hide() {
        mainHandler.removeCallbacksAndMessages(null)
        removeTouch()
        input.targets.clear()
        input.pressed = null
        input.held = false
        input.seeking = null
        input.dragX = 0f
        input.switchDir = 0
        input.stackBox = null
        hovering = null
        // The next window starts closed: never touchable or focused before show() says so.
        drawParams.flags = drawWindowFlags(widgetOpen = false, stackOpen = false)
        val v = drawView ?: return
        v.stackOpen = false
        runCatching { windowManager.removeViewImmediate(v) }
        owner?.destroy()
        drawView = null
        owner = null
        bounds = null
    }

    /** Puts the touch window back on top, e.g. after the status bar strip was added above it. */
    fun raise() {
        if (!touchShown) return
        runCatching { windowManager.removeViewImmediate(touch) }
        touchShown = runCatching { windowManager.addView(touch, touchParams) }.isSuccess
    }

    /** Tall enough for the tallest single card, or for the open stack up to [STACK_MAX_PERCENT] of the screen. */
    private fun windowHeight(g: IslandGeometry, view: IslandState.View): Int {
        val metrics = service.resources.displayMetrics
        val d = metrics.density
        val top = g.centerY - g.compactHeight / 2
        val margin = (32 * d).roundToInt()
        val card = top + g.compactHeight + (EXPANDED_BODY.value * d).roundToInt() + margin
        if (!view.stackOpen) return card
        val content = stackContentPx(view.stack, g.compactHeight, d, input.widgets)
        input.stackShown = stackShownPx(content, top, metrics.heightPixels, margin)
        return top + input.stackShown + margin
    }

    /** The widget a hovering pointer (TalkBack's touch exploration) is over. */
    private var hovering: HitTargets.Forward? = null

    /**
     * TalkBack's touch exploration arrives as hover events. Over a widget they go to the widget's
     * own views, so TalkBack can focus and read them; false when the pointer is over no widget.
     */
    private fun hoverWidget(event: MotionEvent): Boolean {
        val over = input.targets.hit(event.rawX, event.rawY) as? HitTargets.Forward
        val was = hovering
        if (was != null && was.id != over?.id) {
            val exit = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_HOVER_EXIT }
            was.onEvent(exit)
            exit.recycle()
        }
        hovering = over
        if (over == null) return false
        over.onEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_HOVER_EXIT) hovering = null
        return true
    }

    private fun attach() {
        val lifecycle = OverlayLifecycle()
        val compose = ComposeView(service).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(lifecycle))
            setContent {
                MaterialTheme(colorScheme = dynamicDarkColorScheme(service)) {
                    // Large text grows the island's cards only so far: they sit in a fixed band at the top.
                    CompositionLocalProvider(LocalDensity provides cappedDensity(LocalDensity.current, ISLAND_CARD_FONT_CAP)) {
                        val g = geo
                        if (g != null) IslandUi(state, g, input, ::onBounds)
                    }
                }
            }
        }
        val root = DrawRoot(service).apply {
            // TalkBack reads the touch window instead (one node, with a live region).
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(compose)
        }
        lifecycle.attachTo(root)
        lifecycle.attachTo(compose)
        if (runCatching { windowManager.addView(root, drawParams) }.isSuccess) {
            drawView = root
            owner = lifecycle
            mainHandler.post(onWindowAdded)
        } else {
            lifecycle.destroy()
        }
    }

    /**
     * The drawing window's root. It only gets touches while the widget card is open (those land
     * beside the card: they close it) or the stack is open. In the stack, a touch that starts on a
     * slider or a widget goes to it the way the touch window sends them; any other touch on the
     * stack goes to its cards (taps, buttons, scrolling); one beyond it closes it. Back closes it.
     */
    @SuppressLint("ViewConstructor")
    private inner class DrawRoot(context: Context) : FrameLayout(context) {
        /**
         * Whether the stack is open. Closing it mid-touch (a drag that closed it, the timer…)
         * cancels whatever that touch was going to, so no button or widget stays pressed; after
         * the event in hand, as closing can happen while it is being handled.
         */
        var stackOpen = false
            set(value) {
                if (field && !value && route != Route.NONE) {
                    val r = route
                    route = Route.NONE
                    mainHandler.post { cancel(r) }
                }
                field = value
            }
        private var route = Route.NONE

        private fun cancel(r: Route) {
            val now = android.os.SystemClock.uptimeMillis()
            val e = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
            when (r) {
                Route.TARGET -> touch.stackTarget(e)
                Route.STACK -> super.dispatchTouchEvent(e)
                Route.OUTSIDE, Route.NONE -> Unit
            }
            e.recycle()
        }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (!stackOpen) {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) onOutside()
                return true
            }
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                if (outsideClosesStack(event.rawX, event.rawY, bounds)) onStackClose("outside")
                return true
            }
            input.poke()
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                route = when {
                    touch.stackTarget(event) -> Route.TARGET
                    input.stackBox?.let { event.rawX >= it.left && event.rawX < it.right && event.rawY >= it.top && event.rawY < it.bottom } == true ->
                        Route.STACK
                    else -> Route.OUTSIDE
                }
                if (route == Route.OUTSIDE) onStackClose("outside")
                if (route == Route.STACK) super.dispatchTouchEvent(event)
                return true
            }
            val r = route
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) route = Route.NONE
            when (r) {
                Route.TARGET -> touch.stackTarget(event)
                Route.STACK -> super.dispatchTouchEvent(event)
                Route.OUTSIDE, Route.NONE -> Unit
            }
            return true
        }

        override fun dispatchHoverEvent(event: MotionEvent): Boolean {
            if (stackOpen) {
                input.poke()
                if (hoverWidget(event)) return true
            }
            return super.dispatchHoverEvent(event)
        }

        // TalkBack's swipe-to-next moves focus without a touch: that keeps the stack open too.
        override fun requestSendAccessibilityEvent(child: View, event: AccessibilityEvent): Boolean {
            if (stackOpen && pokesStack(event.eventType)) input.poke()
            return super.requestSendAccessibilityEvent(child, event)
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (stackOpen && event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) onStackClose("back")
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }

    private enum class Route { NONE, TARGET, STACK, OUTSIDE }

    private fun onBounds(b: Box?) {
        if (drawView == null) return
        if (b == null) {
            bounds = null
            removeTouch()
            return
        }
        val old = bounds
        if (old != null && touchShown &&
            kotlin.math.abs(old.left - b.left) < 1 && kotlin.math.abs(old.top - b.top) < 1 &&
            kotlin.math.abs(old.right - b.right) < 1 && kotlin.math.abs(old.bottom - b.bottom) < 1
        ) return
        bounds = b
        touchParams.x = b.left
        touchParams.y = b.top
        touchParams.width = b.width.coerceAtLeast(1)
        touchParams.height = b.height.coerceAtLeast(1)
        if (touchShown) {
            runCatching { windowManager.updateViewLayout(touch, touchParams) }
        } else {
            touchShown = runCatching { windowManager.addView(touch, touchParams) }.isSuccess
            if (touchShown) mainHandler.post(onWindowAdded)
        }
    }

    private fun removeTouch() {
        touch.cancel()
        if (!touchShown) return
        runCatching { windowManager.removeViewImmediate(touch) }
        touchShown = false
    }

    private fun haptic(constant: Int) {
        if (haptics) touch.performHapticFeedback(constant)
    }

    @SuppressLint("ViewConstructor")
    private inner class TouchView(context: Context) : View(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        private val targetSlop = (8 * context.resources.displayMetrics.density).roundToInt()
        private var target: HitTargets.Target? = null
        private var actions: List<IslandAction> = emptyList()
        // TalkBack lists every button a card can show.
        private val actionIds = IntArray(MAX_CARD_ACTIONS) { generateViewId() }
        private val nextId = generateViewId()
        private val previousId = generateViewId()
        /** Two or more activities and nothing in front of them: next and previous make sense. */
        private var canCycle = false
        /** What a sideways swipe would do now; the content follows the finger only if it does something. */
        private var sideways = false
        private var ticked = false
        private val longPressMs = ViewConfiguration.getLongPressTimeout().toLong()
        private var downX = 0f
        private var downY = 0f
        private var downAt = 0L
        private var maxTravel = 0f
        private var longFired = false
        private var widgetOpen = false
        private var stackOpen = false
        private val longPress = Runnable {
            longFired = true
            haptic(HapticFeedbackConstants.LONG_PRESS)
            onGesture(IslandGesture.LONG_PRESS)
        }

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
            isClickable = true
            isLongClickable = true
        }

        fun describe(view: IslandState.View) {
            widgetOpen = view.widgetOpen
            stackOpen = view.stackOpen
            // While the widget card or the stack is open its own views speak (touch exploration
            // reaches a lone widget card through onHoverEvent, the stack through its own window).
            importantForAccessibility = if (widgetOpen || stackOpen) IMPORTANT_FOR_ACCESSIBILITY_NO else IMPORTANT_FOR_ACCESSIBILITY_YES
            val c = when {
                view.widgetOpen || view.stackOpen -> null
                view.alert != null -> view.alert.content
                else -> view.main?.content
            }
            val text = c?.let { listOfNotNull(it.app, it.text, it.detail).distinct().joinToString(", ") }
                ?: if (view.widget && !view.widgetOpen) context.getString(com.gesturemate.app.R.string.island_widget) else null
            if (contentDescription?.toString() != text) contentDescription = text
            actions = c?.actions.orEmpty().take(actionIds.size)
            canCycle = view.count >= 2 && view.alert == null && !view.widgetOpen && !view.stackOpen
            sideways = islandMove(IslandGesture.SWIPE_LEFT, view) != IslandMove.NONE
        }

        fun cancel() {
            mainHandler.removeCallbacks(longPress)
            target = null
            input.pressed = null
            input.held = false
            input.seeking = null
            input.dragX = 0f
        }

        // The card's buttons, for TalkBack and switch access (the card itself isn't in the tree).
        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            actions.forEachIndexed { i, a -> info.addAction(AccessibilityNodeInfo.AccessibilityAction(actionIds[i], a.label)) }
            if (canCycle) {
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(nextId, context.getString(com.gesturemate.app.R.string.island_next)))
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(previousId, context.getString(com.gesturemate.app.R.string.island_previous)))
            }
        }

        override fun performAccessibilityAction(action: Int, arguments: android.os.Bundle?): Boolean {
            val i = actionIds.indexOf(action)
            if (i in actions.indices) {
                actions[i].run()
                onGesture(IslandGesture.NONE)
                return true
            }
            if (canCycle && (action == nextId || action == previousId)) {
                onGesture(if (action == nextId) IslandGesture.NEXT_ACTIVITY else IslandGesture.PREVIOUS_ACTIVITY)
                return true
            }
            return super.performAccessibilityAction(action, arguments)
        }

        /**
         * A touch on the open stack's own window: one that starts on a slider or a widget goes to
         * it as on a single card (buttons are the stack's own); true while it does.
         */
        fun stackTarget(event: MotionEvent): Boolean {
            if (event.actionMasked != MotionEvent.ACTION_DOWN) return targetTouch(event)
            val t = input.targets.hit(event.rawX, event.rawY)?.takeIf { it is HitTargets.Forward || it is HitTargets.Seek }
                ?: input.targets.hit(event.rawX, event.rawY, targetSlop) as? HitTargets.Seek
                ?: return false
            downX = event.rawX
            downY = event.rawY
            target = t
            when (t) {
                is HitTargets.Seek -> input.seeking = t.id to seekFraction(event.rawX, t.box)
                is HitTargets.Forward -> t.onEvent(event)
                is HitTargets.Button -> Unit
            }
            return true
        }

        /** A touch that started on a card button or seek bar; true if it was one. */
        private fun targetTouch(event: MotionEvent): Boolean {
            val t = target ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> when (t) {
                    is HitTargets.Button ->
                        if (hypot(event.rawX - downX, event.rawY - downY) > slop) input.pressed = null
                    is HitTargets.Seek -> {
                        val f = seekFraction(event.rawX, t.box)
                        input.seeking = t.id to f
                        if (t.live) t.onSeek(f)
                    }
                    is HitTargets.Forward -> t.onEvent(event)
                }
                MotionEvent.ACTION_UP -> {
                    when (t) {
                        is HitTargets.Button -> if (input.pressed == t.id) {
                            haptic(HapticFeedbackConstants.CLOCK_TICK)
                            t.run()
                        }
                        is HitTargets.Seek -> {
                            haptic(HapticFeedbackConstants.GESTURE_END)
                            t.onSeek(seekFraction(event.rawX, t.box))
                        }
                        is HitTargets.Forward -> t.onEvent(event)
                    }
                    target = null
                    input.pressed = null
                    input.seeking = null
                    onGesture(IslandGesture.NONE) // keeps an open card open
                }
                MotionEvent.ACTION_CANCEL -> {
                    (t as? HitTargets.Forward)?.onEvent?.invoke(event)
                    target = null
                    input.pressed = null
                    input.seeking = null
                }
            }
            return true
        }

        /**
         * TalkBack's touch exploration arrives as hover events. Over the widget card they go to the
         * widget's own views, so TalkBack can focus and read them; elsewhere the island handles them.
         */
        override fun onHoverEvent(event: MotionEvent): Boolean {
            if (com.gesturemate.app.BuildConfig.DEBUG && event.actionMasked != MotionEvent.ACTION_HOVER_MOVE) {
                android.util.Log.d("GestureMate", "island hover ${MotionEvent.actionToString(event.actionMasked)} widget=$widgetOpen")
            }
            if (widgetOpen && hoverWidget(event)) return true
            return super.onHoverEvent(event)
        }

        // Accessibility services activate the island through these.
        override fun performClick(): Boolean {
            super.performClick()
            onGesture(IslandGesture.TAP)
            return true
        }

        override fun performLongClick(): Boolean {
            onGesture(IslandGesture.LONG_PRESS)
            return true
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                // While the stack is open its own window hears touches beyond it and decides.
                MotionEvent.ACTION_OUTSIDE -> if (!stackOpen) onOutside()
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    downAt = event.eventTime
                    maxTravel = 0f
                    longFired = false
                    ticked = false
                    input.dragX = 0f
                    target = input.targets.hit(event.rawX, event.rawY, targetSlop)
                    input.held = target == null
                    when (val t = target) {
                        is HitTargets.Button -> input.pressed = t.id
                        is HitTargets.Seek -> input.seeking = t.id to seekFraction(event.rawX, t.box)
                        is HitTargets.Forward -> t.onEvent(event)
                        null -> mainHandler.postDelayed(longPress, longPressMs)
                    }
                }
                else -> if (targetTouch(event)) return true
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    maxTravel = maxOf(maxTravel, hypot(event.rawX - downX, event.rawY - downY))
                    if (maxTravel > slop) mainHandler.removeCallbacks(longPress)
                    // A sideways drag: the content follows the finger, with one tick where a swipe counts.
                    val dx = event.rawX - downX
                    if (sideways && maxTravel > slop && abs(dx) > abs(event.rawY - downY)) {
                        input.dragX = dx
                        if (!ticked && abs(dx) > 3 * slop) {
                            ticked = true
                            haptic(HapticFeedbackConstants.CLOCK_TICK)
                        }
                    } else if (input.dragX != 0f) {
                        input.dragX = 0f
                    }
                }
                MotionEvent.ACTION_UP -> {
                    input.dragX = 0f
                    input.held = false
                    mainHandler.removeCallbacks(longPress)
                    if (!longFired) {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        maxTravel = maxOf(maxTravel, hypot(dx, dy))
                        val g = classify(dx, dy, event.eventTime - downAt, maxTravel, slop, longPressMs)
                        when (g) {
                            IslandGesture.NONE -> Unit
                            IslandGesture.TAP -> {
                                haptic(HapticFeedbackConstants.CLOCK_TICK)
                                onGesture(g)
                            }
                            else -> {
                                haptic(HapticFeedbackConstants.GESTURE_END)
                                onGesture(g)
                            }
                        }
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    input.dragX = 0f
                    input.held = false
                    mainHandler.removeCallbacks(longPress)
                }
            }
            return true
        }
    }
}
