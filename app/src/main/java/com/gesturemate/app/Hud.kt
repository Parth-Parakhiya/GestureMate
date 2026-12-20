package com.gesturemate.app

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.gesturemate.app.island.IslandAlert
import com.gesturemate.app.island.IslandContent
import com.gesturemate.app.island.routeHud

/**
 * A small pill at the top of the screen confirming what a gesture did
 * ("Do Not Disturb on", brightness level…), styled like Android's own
 * pop-ups. Never takes touches.
 */
class Hud(
    private val service: AccessibilityService,
    /** While the island is on, it takes these messages instead (see [routeHud]). */
    private val router: () -> ((IslandAlert) -> Boolean)? = { null },
) {

    private data class Message(val icon: ImageVector, val text: String, val progress: Float?, val onTap: (() -> Unit)?)

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var view: ComposeView? = null
    private var owner: OverlayLifecycle? = null

    /** The window's view while it is on screen, for Android's own haptics (see GestureMateService.haptic). */
    val attachedView: View? get() = view?.takeIf { it.isAttachedToWindow }
    private var message by mutableStateOf<Message?>(null)
    private var visible = MutableTransitionState(false)

    /** Kept attached, empty and 0×0, between messages (see [prepare]). */
    private var prepared = false

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
    }

    /**
     * [key]: a newer message with the same key replaces the older one in the island.
     * [onTap]: the pill takes a tap while it shows ("Needs access" opens the Status page). The
     * island's passing alert can't be tapped, so there it is just a message.
     */
    fun show(
        icon: ImageVector,
        text: String,
        progress: Float? = null,
        durationMs: Long = 1600,
        key: String = "hud",
        onTap: (() -> Unit)? = null,
    ) {
        // Island alerts last at least 2 s, like its own system alerts.
        // The key only: a message can quote what the user set up, and logs never carry text.
        if (BuildConfig.DEBUG) android.util.Log.d("GestureMate", "hud show $key")
        val start = SystemClock.uptimeMillis()
        val alert = IslandAlert(key, IslandContent(icon, text, progress = progress), maxOf(durationMs, 2000))
        if (routeHud(router(), alert)) return
        message = Message(icon, text, progress, onTap)
        if (view == null && !attach()) return
        // A ready window was placed when it was built; place it for how the screen is now.
        placeBelowStatusBar()
        view?.let { v ->
            runCatching { windowManager.updateViewLayout(v, params) }
            logFirstFrame(v, "hud", start)
        }
        setTouchable(onTap != null)
        visible.targetState = true
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ visible.targetState = false }, durationMs)
        handler.postDelayed({ settle() }, durationMs + 600)
    }

    /** Attaches the empty window now, so the first message only has to draw. */
    fun prepare() {
        if (prepared) return
        prepared = true
        if (view == null && !attach()) prepared = false
    }

    /** Detaches the window, now or (while a message shows) once it is gone. */
    fun release() {
        if (!prepared) return
        prepared = false
        if (message == null) detach()
    }

    /** Touchable only while a message with a tap shows: otherwise touches pass through to the app. */
    private fun setTouchable(touchable: Boolean) {
        val flags = if (touchable) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (flags == params.flags) return
        params.flags = flags
        view?.let { v -> runCatching { windowManager.updateViewLayout(v, params) } }
    }

    /** Where the pill goes now: the status bar's height changes with rotation and full-screen apps. */
    private fun placeBelowStatusBar() {
        val density = service.resources.displayMetrics.density
        val top = windowManager.currentWindowMetrics.windowInsets
            .getInsets(android.view.WindowInsets.Type.statusBars()).top
        params.y = top + (4 * density).toInt()
    }

    private fun attach(): Boolean {
        placeBelowStatusBar()
        visible = MutableTransitionState(false)
        val lifecycle = OverlayLifecycle()
        val compose = ComposeView(service).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setContent { GestureMateTheme { HudContent() } }
        }
        lifecycle.attachTo(compose)
        val ok = runCatching { windowManager.addView(compose, params) }.isSuccess
        if (!ok) {
            lifecycle.destroy()
            return false
        }
        view = compose
        owner = lifecycle
        return true
    }

    @androidx.compose.runtime.Composable
    private fun HudContent() {
        val m = message ?: return
        // Padding so the shadow isn't clipped by the window edge.
        Box(Modifier.padding(12.dp)) {
            AnimatedVisibility(
                visibleState = visible,
                enter = fadeIn() + scaleIn(initialScale = 0.9f) + slideInVertically { -it / 3 },
                exit = fadeOut() + slideOutVertically { -it / 3 },
            ) {
                val tap = m.onTap
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shadowElevation = 6.dp,
                    modifier = if (tap != null) {
                        Modifier.clickable(role = Role.Button) {
                            hide()
                            tap()
                        }
                    } else {
                        Modifier
                    },
                ) {
                    Row(
                        Modifier.padding(start = 16.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            m.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(m.text, style = MaterialTheme.typography.labelLarge)
                            m.progress?.let { p ->
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { p },
                                    modifier = Modifier.width(160.dp),
                                    drawStopIndicator = {},
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        settle()
    }

    /** After a message: a ready pill stays attached and empty; any other is detached. */
    private fun settle() {
        if (!prepared) {
            detach()
            return
        }
        visible.targetState = false
        message = null
        setTouchable(false)
    }

    private fun detach() {
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val v = view ?: return
        runCatching { windowManager.removeViewImmediate(v) }
        owner?.destroy()
        view = null
        owner = null
        visible.targetState = false
    }
}
