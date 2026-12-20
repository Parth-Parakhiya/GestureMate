package com.gesturemate.app

import android.accessibilityservice.AccessibilityService

/**
 * The app you used before this one, for the Previous app action. Kept in memory only, never
 * saved, and only fed while that action is assigned somewhere. Main thread only.
 */
class PreviousApp {
    private var current: String? = null

    /** The last different app before the one in front; null until two apps have been seen. */
    var previous: String? = null
        private set

    /** A window of [pkg] came to the front; [isApp] is false for launchers, keyboards, system UI. */
    fun onForeground(pkg: String, isApp: Boolean) {
        if (!isApp || pkg == current) return
        previous = current
        current = pkg
    }

    fun reset() {
        current = null
        previous = null
    }
}

/**
 * Launcher3's Overview didn't show in time after the first Recents press. Leave whatever it opened:
 * Home before launching the remembered app; Back when there is none, so "No previous app" isn't
 * shown over the Overview.
 */
fun overviewExit(hasPrevious: Boolean): Int =
    if (hasPrevious) AccessibilityService.GLOBAL_ACTION_HOME else AccessibilityService.GLOBAL_ACTION_BACK

enum class PrevPlan { DOUBLE_RECENTS, LAUNCH, NOTHING }

/**
 * How to switch back: on a verified Launcher3, Recents pressed twice opens the previous task
 * exactly (it knows tasks we never saw); elsewhere launch the remembered app; else nothing.
 * On Launcher3 this holds even with nothing remembered, by ruling: GestureMate only sees apps opened
 * while it runs and Previous app is assigned, so an empty memory doesn't mean there is no previous
 * task. "No previous app" therefore shows there only if the Overview never comes up ([overviewExit]).
 */
fun prevAppPlan(launcherVerified: Boolean, previous: String?): PrevPlan = when {
    launcherVerified -> PrevPlan.DOUBLE_RECENTS
    previous != null -> PrevPlan.LAUNCH
    else -> PrevPlan.NOTHING
}
