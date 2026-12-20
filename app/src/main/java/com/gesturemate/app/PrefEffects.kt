package com.gesturemate.app

/** What the service does when a setting changes; run in this order. */
enum class PrefEffect { ISLAND_SETTINGS, PAUSE, KEY_FILTER, MOTION, REFRESH, PAUSE_TILE, WARM }

/**
 * Every effect of changing [key], in one place so none can shadow another. WARM (rebuild the
 * ready windows) follows anything that can change which gestures run, including the double and
 * triple tap's switches and actions, whose keys sit outside [GesturePrefs.isGestureKey].
 */
fun prefEffects(key: String?): Set<PrefEffect> = when {
    key == null -> emptySet()
    key == Prefs.KEY_HOME || key == Prefs.KEY_LOCK_SCREEN || key == Prefs.KEY_STATUS_BAR ->
        setOf(PrefEffect.REFRESH, PrefEffect.WARM)
    key == Prefs.KEY_IGNORE_GAMES || key == Prefs.KEY_EXCLUDED_APPS -> setOf(PrefEffect.REFRESH)
    key == Prefs.KEY_DOUBLE_ACTION || key == Prefs.KEY_TRIPLE_ACTION -> setOf(PrefEffect.WARM)
    // Paused: no gesture listens (sensors and volume keys off), handles and button hidden.
    key == Prefs.KEY_PAUSED -> setOf(
        PrefEffect.PAUSE, PrefEffect.KEY_FILTER, PrefEffect.MOTION, PrefEffect.REFRESH,
        PrefEffect.PAUSE_TILE, PrefEffect.WARM,
    )
    // Awake mode agreed to (or, in debug builds, set by a test): screen-off motion may change.
    key == Prefs.KEY_MOTION_AWAKE_OK -> setOf(PrefEffect.MOTION)
    GesturePrefs.isGestureKey(key) -> buildSet {
        if (key.startsWith("island_")) add(PrefEffect.ISLAND_SETTINGS)
        addAll(listOf(PrefEffect.KEY_FILTER, PrefEffect.MOTION, PrefEffect.REFRESH, PrefEffect.WARM))
    }
    else -> emptySet()
}
