package com.gesturemate.app

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The floating button's menu: a small Material 3 list in its own overlay window, beside the button
 * on the screen side, level with it. It closes on a touch outside, on Back, or after Android's
 * recommended time for controls (longer with TalkBack or a larger time-to-read setting).
 */
class BubbleMenu(private val service: AccessibilityService) {

    enum class Item(val logName: String, val icon: ImageVector, val label: Int) {
        HIDE_HOUR("hide_hour", Icons.Rounded.Schedule, R.string.s8_bubble_hide_hour),
        HIDE_APP("hide_app", Icons.Rounded.VisibilityOff, R.string.s8_menu_hide_app),
        MOVE_SIDE("move_side", Icons.Rounded.SwapHoriz, R.string.s8_bubble_move_side),
        SETTINGS("settings", Icons.Rounded.Settings, R.string.s8_menu_settings),
    }

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val accessibility = service.getSystemService(AccessibilityManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var lifecycle: OverlayLifecycle? = null
    private val close = Runnable { close() }

    val isOpen: Boolean get() = root != null

    /**
     * Opens beside [button]. [items] are the rows, in order; [onPick] runs after the menu has closed.
     * Returns false if the window could not be added.
     */
    @SuppressLint("RtlHardcoded") // x is measured from the physical left edge
    fun open(button: Rect, items: List<Item>, onPick: (Item) -> Unit): Boolean {
        close()
        val density = service.resources.displayMetrics.density
        val screen = windowManager.currentWindowMetrics.bounds
        val width = (WIDTH_DP * density).toInt()
        val gap = (GAP_DP * density).toInt()
        // The menu goes on the side of the button that has the room: the button sits at one edge.
        val onRightSide = button.centerX() >= screen.width() / 2
        val x = if (onRightSide) button.left - gap - width else button.right + gap
        val estimate = ((items.size * ROW_DP + 16) * density).toInt()

        val params = WindowManager.LayoutParams(
            width,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Focusable, so Back reaches it (and not the keyboard's, so an open keyboard stays); a touch outside is seen but still goes to what is under it.
            WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
            this.x = x.coerceIn(0, (screen.width() - width).coerceAtLeast(0))
            this.y = centred(button, estimate, screen.height())
        }

        val owner = OverlayLifecycle()
        val frame = Frame()
        val compose = ComposeView(service).apply {
            setContent {
                GestureMateTheme {
                    MenuList(items) { item ->
                        close()
                        onPick(item)
                    }
                }
            }
        }
        frame.addView(compose)
        // TalkBack announces the menu when it opens.
        frame.accessibilityPaneTitle = service.getString(R.string.action_button_menu)
        owner.attachTo(frame)
        owner.attachTo(compose)
        // Once it has been measured, centre it on the button for real and keep it on screen.
        frame.addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
            val y = centred(button, bottom - top, screen.height())
            if (y != params.y && root === v) {
                params.y = y
                runCatching { windowManager.updateViewLayout(v, params) }
            }
        }
        if (runCatching { windowManager.addView(frame, params) }.isFailure) {
            owner.destroy()
            return false
        }
        root = frame
        lifecycle = owner
        frame.requestFocus()
        handler.postDelayed(close, accessibility.getRecommendedTimeoutMillis(TIMEOUT_MS, AccessibilityManager.FLAG_CONTENT_CONTROLS).toLong())
        log("bubble menu open")
        return true
    }

    fun close() {
        handler.removeCallbacks(close)
        val r = root ?: return
        root = null
        runCatching { windowManager.removeViewImmediate(r) }
        lifecycle?.destroy()
        lifecycle = null
    }

    private fun centred(button: Rect, height: Int, screenH: Int): Int =
        (button.centerY() - height / 2).coerceIn(0, (screenH - height).coerceAtLeast(0))

    private fun log(message: String) {
        if (BuildConfig.DEBUG) android.util.Log.d("GestureMate", message)
    }

    @SuppressLint("ViewConstructor")
    private inner class Frame : FrameLayout(service) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) close()
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) close()
            return super.onTouchEvent(event)
        }
    }

    companion object {
        private const val WIDTH_DP = 240
        private const val ROW_DP = 56
        private const val GAP_DP = 8
        private const val TIMEOUT_MS = 8000
    }
}

@Composable
private fun MenuList(items: List<BubbleMenu.Item>, onPick: (BubbleMenu.Item) -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth().padding(8.dp),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            items.forEach { item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { onPick(item) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Icon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        stringResource(item.label),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
            }
        }
    }
}
