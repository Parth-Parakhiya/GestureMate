package com.gesturemate.app

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp

/**
 * The shape that follows a swipe in from an edge handle, in the family of Android's back
 * arrow ([bubbleShape]): a tab grows out of the edge, turns into a circle carrying the
 * action's icon once letting go would run it, stretches a little further on, and shrinks
 * back if the swipe is pulled back. Each property has its own spring; the height follows the
 * finger directly. A full-height strip along the edge that never takes touches.
 */
class EdgeBubble(private val service: AccessibilityService) {

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var view: ComposeView? = null
    private var owner: OverlayLifecycle? = null
    private var attachedSide: Side? = null

    private var side by mutableStateOf(Side.RIGHT)
    private var y by mutableFloatStateOf(0f)
    private var travelDp by mutableFloatStateOf(0f)
    private var icon by mutableStateOf<ImageVector?>(null)
    private var armed by mutableStateOf(false)
    private var showing by mutableStateOf(false)
    private var fired by mutableStateOf(false)

    private val params = WindowManager.LayoutParams(
        1, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
    }

    /** A finger went down on a handle: get the window ready so the first frame isn't late. */
    fun prepare(side: Side) {
        handler.removeCallbacksAndMessages(null)
        if (view != null && attachedSide != side) detach()
        if (view == null && !attach(side)) return
        this.side = side
        fired = false
        armed = false
        travelDp = 0f
        showing = false
    }

    /**
     * The finger moved.
     * @param pull how far in, where 1 is the 40 dp a swipe must cover
     * @param icon what will run, or null to hide the bubble (e.g. a slide along the edge)
     * @param armed whether letting go now would run it
     */
    fun drag(y: Float, pull: Float, icon: ImageVector?, armed: Boolean) {
        if (view == null) return
        this.y = y
        travelDp = pull * SWIPE_DP
        if (icon != null) this.icon = icon
        this.armed = armed && icon != null
        showing = icon != null
    }

    /** The action ran: show its icon and let [release] pop the bubble away. */
    fun fire(icon: ImageVector?) {
        if (view == null) return
        if (icon != null) this.icon = icon
        fired = true
        armed = true
        showing = true
    }

    /** The finger lifted (or the gesture ended): animate out, then remove the window. */
    fun release() {
        if (view == null) return
        showing = false
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ detach() }, LINGER_MS)
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        detach()
    }

    private var warmed = false

    /**
     * The first bubble in a fresh process loads Compose, which can stall the main thread for
     * nearly half a second: done inside a finger-down, that stall swallows the swipe. Build one
     * bubble once, while the main thread is idle, before any finger comes down.
     */
    fun warm(side: Side) {
        if (warmed) return
        warmed = true
        Looper.myQueue().addIdleHandler {
            if (view == null && attach(side)) handler.postDelayed({ if (!showing) detach() }, LINGER_MS)
            false
        }
    }

    @SuppressLint("RtlHardcoded") // the physical edge of the glass
    private fun attach(side: Side): Boolean {
        val density = service.resources.displayMetrics.density
        params.width = (STRIP_DP * density).toInt()
        params.gravity = Gravity.TOP or if (side == Side.LEFT) Gravity.LEFT else Gravity.RIGHT
        val lifecycle = OverlayLifecycle()
        val compose = ComposeView(service).apply {
            // Purely visual; TalkBack users get the action's own feedback.
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            setContent { GestureMateTheme { Bubble() } }
        }
        lifecycle.attachTo(compose)
        if (runCatching { windowManager.addView(compose, params) }.isFailure) {
            lifecycle.destroy()
            return false
        }
        view = compose
        owner = lifecycle
        attachedSide = side
        return true
    }

    private fun detach() {
        val v = view ?: return
        runCatching { windowManager.removeViewImmediate(v) }
        owner?.destroy()
        view = null
        owner = null
        attachedSide = null
        showing = false
        fired = false
    }

    @Composable
    private fun Bubble() {
        val scheme = MaterialTheme.colorScheme
        // Fired: hold the circle it was. Let go early: the shape it would have now collapses.
        val target = when {
            fired -> bubbleShape(maxOf(travelDp, SWIPE_DP), true)
            showing -> bubbleShape(travelDp, armed)
            else -> null
        }
        val width by animateFloatAsState(
            target?.widthDp ?: 0f,
            if (armed) spring(0.75f, 850f) else spring(0.65f, 450f),
            label = "width",
        )
        val height by animateFloatAsState(target?.heightDp ?: 40f, spring(0.8f, 380f), label = "height")
        val edgeRadius by animateFloatAsState(target?.edgeRadiusDp ?: 16f, spring(0.8f, 380f), label = "edgeRadius")
        val farRadius by animateFloatAsState(target?.farRadiusDp ?: 20f, spring(0.8f, 380f), label = "farRadius")
        val margin by animateFloatAsState(if (armed) ARMED_MARGIN_DP else 0f, spring(0.8f, 380f), label = "margin")
        val fill by animateFloatAsState(if (armed) 1f else 0f, spring(1f, 1600f), label = "fill")
        val alpha by animateFloatAsState(
            if (target != null && !(fired && !showing)) 1f else 0f,
            if (fired) tween(FIRE_FADE_MS) else spring(1f, 1600f),
            label = "alpha",
        )
        val pop by animateFloatAsState(if (fired && !showing) 0.85f else 1f, tween(FIRE_FADE_MS), label = "pop")
        // The icon pops in, bouncy, the moment the swipe arms.
        val iconScale = remember { Animatable(1f) }
        LaunchedEffect(armed) {
            if (armed) {
                iconScale.snapTo(0.6f)
                iconScale.animateTo(1f, spring(0.29f, 1500f))
            }
        }
        val painter = icon?.let { rememberVectorPainter(it) }
        val path = remember { Path() }
        Canvas(Modifier.fillMaxSize()) {
            if (alpha <= 0.01f || width <= 0.5f) return@Canvas
            val w = width.dp.toPx()
            val h = height.dp.toPx()
            val gap = margin.dp.toPx()
            val top = (y - h / 2).coerceIn(MIN_TOP_DP.dp.toPx(), maxOf(MIN_TOP_DP.dp.toPx(), size.height - h))
            val left = if (side == Side.LEFT) gap else size.width - gap - w
            val edge = CornerRadius(edgeRadius.dp.toPx())
            val far = CornerRadius(farRadius.dp.toPx())
            val rect = androidx.compose.ui.geometry.Rect(left, top, left + w, top + h)
            path.reset()
            path.addRoundRect(
                if (side == Side.LEFT) {
                    RoundRect(rect, topLeft = edge, bottomLeft = edge, topRight = far, bottomRight = far)
                } else {
                    RoundRect(rect, topLeft = far, bottomLeft = far, topRight = edge, bottomRight = edge)
                },
            )
            val centre = Offset(left + w / 2, top + h / 2)
            val container = lerp(scheme.surfaceContainerHighest, scheme.primary, fill)
            val content = lerp(scheme.onSurfaceVariant, scheme.onPrimary, fill)
            scale(pop, centre) {
                translate(0f, 1.5.dp.toPx()) { drawPath(path, Color.Black.copy(alpha = 0.14f * alpha)) }
                drawPath(path, container.copy(alpha = alpha))
                if (painter != null && w >= ICON_FROM_DP.dp.toPx()) {
                    val s = ICON_DP.dp.toPx() * iconScale.value
                    // Grows in as the tab widens, so it never pokes out of a thin sliver.
                    val reveal = ((w - ICON_FROM_DP.dp.toPx()) / (ICON_DP.dp.toPx())).coerceIn(0f, 1f)
                    translate(centre.x - s / 2, centre.y - s / 2) {
                        with(painter) { draw(Size(s, s), alpha = alpha * reveal, colorFilter = ColorFilter.tint(content)) }
                    }
                }
            }
        }
    }

    private companion object {
        const val STRIP_DP = 96
        const val LINGER_MS = 500L
        const val SWIPE_DP = 40f
        const val ARMED_MARGIN_DP = 14f
        const val MIN_TOP_DP = 64f
        const val ICON_DP = 22f
        const val ICON_FROM_DP = 26f
        const val FIRE_FADE_MS = 120
    }
}
