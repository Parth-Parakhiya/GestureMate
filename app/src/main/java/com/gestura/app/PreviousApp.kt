package com.gestura.app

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

enum class PrevPlan { DOUBLE_RECENTS, LAUNCH, NOTHING }

/**
 * How to switch back: on a verified Launcher3, Recents pressed twice opens the previous task
 * exactly (it knows tasks we never saw); elsewhere launch the remembered app; else nothing.
 */
fun prevAppPlan(launcherVerified: Boolean, previous: String?): PrevPlan = when {
    launcherVerified -> PrevPlan.DOUBLE_RECENTS
    previous != null -> PrevPlan.LAUNCH
    else -> PrevPlan.NOTHING
}
