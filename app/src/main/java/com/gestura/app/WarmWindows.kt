package com.gestura.app

import android.os.SystemClock
import android.util.Log
import android.view.View

/** Overlay windows built ahead of their first use, so opening them only has to show them. */
enum class WarmWindow { PANEL, HUD }

/**
 * Which windows to keep ready. The panel only when a gesture opens it; the message pill only when
 * the island isn't there to show messages instead. Nothing while the screen is off (nobody can use
 * them, and Android seldom asks a running accessibility service for memory back), while paused,
 * or after Android did ask (until the screen next turns on).
 */
fun warmWindows(
    panelReachable: Boolean,
    islandOn: Boolean,
    paused: Boolean,
    trimmed: Boolean,
    screenOn: Boolean = true,
): Set<WarmWindow> {
    if (paused || trimmed || !screenOn) return emptySet()
    return buildSet {
        if (panelReachable) add(WarmWindow.PANEL)
        if (!islandOn) add(WarmWindow.HUD)
    }
}

/** Does any chosen action open the panel? Recomputed from the settings whenever one of them changes. */
fun panelReachable(slots: List<ActionChoice>): Boolean = slots.any { it.action == TapAction.SHORTCUTS_PANEL }

/**
 * Can this setting change what [warmWindows] decides? The gesture settings (see
 * [GesturePrefs.isGestureKey]) and the double and triple tap's own on switches and actions.
 */
fun changesWarm(key: String?): Boolean = GesturePrefs.isGestureKey(key) ||
    key == Prefs.KEY_HOME || key == Prefs.KEY_LOCK_SCREEN || key == Prefs.KEY_STATUS_BAR ||
    key == Prefs.KEY_DOUBLE_ACTION || key == Prefs.KEY_TRIPLE_ACTION

/** Debug builds: logs how long [what] took from [startUptime] to its first frame on screen. */
fun logFirstFrame(view: View, what: String, startUptime: Long) {
    if (!BuildConfig.DEBUG) return
    view.viewTreeObserver.registerFrameCommitCallback {
        Log.d("Gestura", "first frame $what ${SystemClock.uptimeMillis() - startUptime} ms")
    }
    view.invalidate()
}
