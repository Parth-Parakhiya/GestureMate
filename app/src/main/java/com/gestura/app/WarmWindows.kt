package com.gestura.app

import android.os.SystemClock
import android.util.Log
import android.view.View

/** Overlay windows built ahead of their first use, so opening them only has to show them. */
enum class WarmWindow { PANEL, HUD }

/**
 * Which windows to keep ready. The panel only when a gesture opens it; the message pill only when
 * the island isn't there to show messages instead. Nothing while paused or after Android asked
 * for memory back (until the screen next turns on).
 */
fun warmWindows(panelReachable: Boolean, islandOn: Boolean, paused: Boolean, trimmed: Boolean): Set<WarmWindow> {
    if (paused || trimmed) return emptySet()
    return buildSet {
        if (panelReachable) add(WarmWindow.PANEL)
        if (!islandOn) add(WarmWindow.HUD)
    }
}

/** Debug builds: logs how long [what] took from [startUptime] to its first frame on screen. */
fun logFirstFrame(view: View, what: String, startUptime: Long) {
    if (!BuildConfig.DEBUG) return
    view.viewTreeObserver.registerFrameCommitCallback {
        Log.d("Gestura", "first frame $what ${SystemClock.uptimeMillis() - startUptime} ms")
    }
    view.invalidate()
}
