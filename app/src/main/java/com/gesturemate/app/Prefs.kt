package com.gesturemate.app

import android.content.Context
import android.content.SharedPreferences

/**
 * Two files:
 *  - [of] ("gesturemate"): the user's choices. Backed up (data_extraction_rules.xml),
 *    so they come back on a new phone.
 *  - [state] ("gesturemate_state"): facts about this install on this phone (setup
 *    done, quick checks, reminder state, rating prompt). Not backed up: on a new
 *    phone the user must go through setup and turn the service on again.
 *  - [device] ("gesturemate_device"): places on this phone's screen (the floating
 *    button, edge handle positions) and the island's widget id. Not backed up:
 *    another phone's screen and widget ids would be wrong. See [forKey].
 */
object Prefs {
    private const val FILE = "gesturemate"
    private const val STATE_FILE = "gesturemate_state"
    private const val DEVICE_FILE = "gesturemate_device"

    const val KEY_HOME = "home_double_tap"
    const val KEY_LOCK_SCREEN = "lock_screen_double_tap"
    const val KEY_STATUS_BAR = "status_bar_in_apps"
    private const val KEY_DOUBLE_TAP_SAVED = "double_tap_saved"
    const val KEY_IGNORE_GAMES = "ignore_games"
    const val KEY_EXCLUDED_APPS = "excluded_apps"
    const val KEY_TIMEOUT = "double_tap_ms"
    /** The old "Vibrate" switch; read only, see [feedback]. */
    const val KEY_HAPTICS = "haptics"
    /** The Feedback choice, a [FeedbackMode] name. */
    const val KEY_FEEDBACK = "feedback"
    const val KEY_FADE = "fade_before_lock"
    const val KEY_DOUBLE_ACTION = "double_action"
    const val KEY_TRIPLE_ACTION = "triple_action"
    const val KEY_REMIND = "remind_when_off"

    // Device state, in the state file.
    const val KEY_ONBOARDED = "onboarded"
    const val KEY_SUCCESS_COUNT = "success_count"
    const val KEY_REVIEW_ASKED = "review_asked"
    /** The service has connected at least once on this phone. */
    const val KEY_EVER_ENABLED = "ever_enabled"
    /** The user tapped Agree on the accessibility disclosure, on this phone. Only this skips it later. */
    const val KEY_DISCLOSURE_AGREED = "disclosure_agreed"
    /** The quiet mode a face-down flip turned on (a FlipQuiet name), until face up undoes it. */
    const val KEY_FLIP_QUIET = "flip_quiet"
    /** The brightness slide turned Adaptive brightness off; it comes back when the screen turns off. */
    const val KEY_ADAPTIVE_RESTORE = "brightness_adaptive_restore"

    /** Keys that moved from the settings file to the state file (and their prefixes). */
    private val STATE_KEYS = setOf(KEY_ONBOARDED, KEY_SUCCESS_COUNT, KEY_REVIEW_ASKED, "watchdog_last_notified")
    private val STATE_PREFIXES = listOf("check_", "checks_")
    private const val KEY_MIGRATED = "migrated_v1"

    fun isStateKey(key: String): Boolean =
        key in STATE_KEYS || key == KEY_EVER_ENABLED || key == KEY_DISCLOSURE_AGREED || key == KEY_FLIP_QUIET || key == KEY_ADAPTIVE_RESTORE ||
            STATE_PREFIXES.any { key.startsWith(it) } ||
            key.startsWith("watchdog_")

    /** Every gesture paused (the GestureMate tile, the Status page): about this phone, now, so in [device]. */
    const val KEY_PAUSED = "paused"

    /**
     * The gestures (a string set of [Feature] names) the user agreed, on this phone, may keep it
     * partly awake with the screen off (awake mode). Kept in [device]: a restored backup's
     * "Screen off too" mustn't drain a new phone unasked. See [awakeConsent].
     */
    const val KEY_MOTION_AWAKE_OK = "motion_awake_ok"

    /** The gestures agreed to for awake mode. Turns an older version's one-for-both true into a set. */
    fun awakeConsent(context: Context): Set<String> {
        val device = device(context)
        val stored = device.all[KEY_MOTION_AWAKE_OK]
        val screenOffOn = buildSet {
            if (GesturePrefs.on(context, GesturePrefs.CHOP_SCREEN_OFF)) add(Feature.CHOP.name)
            if (GesturePrefs.on(context, GesturePrefs.TWIST_SCREEN_OFF)) add(Feature.TWIST.name)
        }
        val consent = com.gesturemate.app.awakeConsent(stored, screenOffOn)
        if (stored is Boolean) setAwakeConsent(context, consent)
        return consent
    }

    /** The user agreed in [feature]'s dialog: awake mode for that gesture only. */
    fun agreeAwake(context: Context, feature: Feature) = setAwakeConsent(context, awakeConsent(context) + feature.name)

    fun setAwakeConsent(context: Context, consent: Set<String>) {
        val edit = device(context).edit().remove(KEY_MOTION_AWAKE_OK)
        if (consent.isNotEmpty()) edit.putStringSet(KEY_MOTION_AWAKE_OK, consent)
        edit.apply()
    }

    /**
     * Awake mode's daily budget ([AwakeBudget]): the local day counted and the lock's time on it.
     * About this phone's battery, so in [device].
     */
    const val KEY_AWAKE_BUDGET_DAY = "awake_budget_day"
    const val KEY_AWAKE_BUDGET_MS = "awake_budget_ms"

    /** As stored: call [AwakeBudget.on] with today before reading it. */
    fun awakeBudget(context: Context): AwakeBudget {
        val device = device(context)
        return AwakeBudget(device.getString(KEY_AWAKE_BUDGET_DAY, null).orEmpty(), device.getLong(KEY_AWAKE_BUDGET_MS, 0L))
    }

    fun setAwakeBudget(context: Context, budget: AwakeBudget) {
        device(context).edit().putString(KEY_AWAKE_BUDGET_DAY, budget.day).putLong(KEY_AWAKE_BUDGET_MS, budget.usedMs).apply()
    }

    /** Keys that hold places on this phone's screen, or this phone's widget id: kept in [device]. */
    private val DEVICE_KEYS = setOf(
        "edge_left_position", "edge_right_position", "bubble_side", "bubble_y", "bubble_tucked", "bubble_hidden_until",
        "island_widgets", "island_widget_id", "island_widget_pkg", KEY_PAUSED, KEY_MOTION_AWAKE_OK,
        KEY_AWAKE_BUDGET_DAY, KEY_AWAKE_BUDGET_MS,
    )
    private const val KEY_DEVICE_MIGRATED = "migrated_device_v1"

    fun isDeviceKey(key: String): Boolean = key in DEVICE_KEYS || key.startsWith(AppShortcuts.PREFIX)

    /**
     * What the one-time move writes into the device file: the device keys found in
     * [settings], except those the device file already has. Nothing once [migrated].
     */
    internal fun deviceMoves(settings: Map<String, *>, device: Map<String, *>, migrated: Boolean): Map<String, Any?> =
        if (migrated) emptyMap()
        else settings.filterKeys { isDeviceKey(it) && it !in device }

    const val MIN_TIMEOUT = 200
    const val MAX_TIMEOUT = 600
    const val TIMEOUT_STEP = 25
    const val DEFAULT_TIMEOUT = 350

    fun of(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun state(context: Context): SharedPreferences {
        val state = context.getSharedPreferences(STATE_FILE, Context.MODE_PRIVATE)
        if (!state.getBoolean(KEY_MIGRATED, false)) migrate(of(context), state)
        return state
    }

    fun device(context: Context): SharedPreferences {
        val device = context.getSharedPreferences(DEVICE_FILE, Context.MODE_PRIVATE)
        if (!device.getBoolean(KEY_DEVICE_MIGRATED, false)) migrateDevice(of(context), device)
        return device
    }

    /** The file [key] lives in: [device] for places on this screen, else [of]. */
    fun forKey(context: Context, key: String): SharedPreferences =
        if (isDeviceKey(key)) device(context) else of(context)

    /** One-time move of screen places out of the backed-up settings file (6b; older versions kept them there). */
    private fun migrateDevice(settings: SharedPreferences, device: SharedPreferences) {
        val all = settings.all
        val toDevice = device.edit()
        deviceMoves(all, device.all, migrated = false).forEach { (key, value) ->
            when (value) {
                is Boolean -> toDevice.putBoolean(key, value)
                is Int -> toDevice.putInt(key, value)
                is Long -> toDevice.putLong(key, value)
                is Float -> toDevice.putFloat(key, value)
                is String -> toDevice.putString(key, value)
            }
        }
        toDevice.putBoolean(KEY_DEVICE_MIGRATED, true).commit()
        val fromSettings = settings.edit()
        all.keys.filter(::isDeviceKey).forEach { fromSettings.remove(it) }
        fromSettings.apply()
    }

    /** One-time move of device state out of the backed-up settings file (older versions kept it there). */
    private fun migrate(settings: SharedPreferences, state: SharedPreferences) {
        val toState = state.edit()
        val fromSettings = settings.edit()
        settings.all.filterKeys(::isStateKey).forEach { (key, value) ->
            when (value) {
                is Boolean -> toState.putBoolean(key, value)
                is Int -> toState.putInt(key, value)
                is Long -> toState.putLong(key, value)
                is String -> toState.putString(key, value)
            }
            fromSettings.remove(key)
        }
        toState.putBoolean(KEY_MIGRATED, true).commit()
        fromSettings.apply()
    }

    fun homeEnabled(context: Context): Boolean = of(context).getBoolean(KEY_HOME, true)

    fun lockScreen(context: Context): Boolean = of(context).getBoolean(KEY_LOCK_SCREEN, true)

    fun statusBar(context: Context): Boolean = of(context).getBoolean(KEY_STATUS_BAR, false)

    /** Keys that decide whether double-tap is on anywhere. */
    val DOUBLE_TAP_KEYS = arrayOf(KEY_HOME, KEY_LOCK_SCREEN, KEY_STATUS_BAR)

    fun doubleTapOn(context: Context): Boolean = homeEnabled(context) || lockScreen(context) || statusBar(context)

    /**
     * The double-tap row's switch. Off remembers which places were on; on brings
     * them back (home and lock screen the first time).
     */
    fun setDoubleTap(context: Context, on: Boolean) {
        val prefs = of(context)
        if (on) {
            val saved = prefs.getStringSet(KEY_DOUBLE_TAP_SAVED, null) ?: setOf(KEY_HOME, KEY_LOCK_SCREEN)
            prefs.edit().apply { DOUBLE_TAP_KEYS.forEach { putBoolean(it, it in saved) } }.apply()
        } else {
            val saved = DOUBLE_TAP_KEYS.filter { prefs.getBoolean(it, it != KEY_STATUS_BAR) }.toSet()
            prefs.edit().apply {
                putStringSet(KEY_DOUBLE_TAP_SAVED, saved.ifEmpty { setOf(KEY_HOME, KEY_LOCK_SCREEN) })
                DOUBLE_TAP_KEYS.forEach { putBoolean(it, false) }
            }.apply()
        }
    }

    fun ignoreGames(context: Context): Boolean = of(context).getBoolean(KEY_IGNORE_GAMES, true)

    fun excludedApps(context: Context): Set<String> =
        of(context).getStringSet(KEY_EXCLUDED_APPS, emptySet()).orEmpty()

    fun setExcluded(context: Context, packageName: String, excluded: Boolean) {
        val now = excludedApps(context).toMutableSet()
        if (excluded) now += packageName else now -= packageName
        of(context).edit().putStringSet(KEY_EXCLUDED_APPS, now).apply()
    }

    fun timeout(context: Context): Long =
        of(context).getInt(KEY_TIMEOUT, DEFAULT_TIMEOUT).toLong()

    /**
     * The Feedback choice. Before Stage 7 this was the "Vibrate" switch ([KEY_HAPTICS]): with no
     * choice stored, Vibrate off reads as Off and anything else as [FeedbackMode.ALL]. Derived on
     * read rather than migrated, so an old backup restored later converts too.
     */
    internal fun feedbackMode(stored: String?, haptics: Boolean?): FeedbackMode =
        FeedbackMode.entries.firstOrNull { it.name == stored }
            ?: if (haptics == false) FeedbackMode.OFF else FeedbackMode.ALL

    fun feedback(context: Context): FeedbackMode {
        val prefs = of(context)
        val haptics = if (prefs.contains(KEY_HAPTICS)) prefs.getBoolean(KEY_HAPTICS, true) else null
        return feedbackMode(prefs.getString(KEY_FEEDBACK, null), haptics)
    }

    /** Any vibration at all (Feedback isn't Off): also the edge handles' and panel tiles' own haptics. */
    fun vibrates(context: Context): Boolean = feedback(context) != FeedbackMode.OFF

    fun fade(context: Context): Boolean = of(context).getBoolean(KEY_FADE, true)

    fun paused(context: Context): Boolean = device(context).getBoolean(KEY_PAUSED, false)

    /** Pauses or resumes every gesture, and has the GestureMate tile show it. */
    fun setPaused(context: Context, on: Boolean) {
        device(context).edit().putBoolean(KEY_PAUSED, on).apply()
        PauseTile.refresh(context)
    }

    val DOUBLE_TAP = Slot(KEY_DOUBLE_ACTION, ActionChoice.of(TapAction.LOCK))
    val TRIPLE_TAP = Slot(KEY_TRIPLE_ACTION, ActionChoice.NONE)

    fun doubleAction(context: Context): ActionChoice = GesturePrefs.action(context, DOUBLE_TAP)

    fun tripleAction(context: Context): ActionChoice = GesturePrefs.action(context, TRIPLE_TAP)

    fun remind(context: Context): Boolean = of(context).getBoolean(KEY_REMIND, true)

    fun onboarded(context: Context): Boolean = state(context).getBoolean(KEY_ONBOARDED, false)

    fun disclosureAgreed(context: Context): Boolean = state(context).getBoolean(KEY_DISCLOSURE_AGREED, false)

    fun agreeToDisclosure(context: Context) {
        state(context).edit().putBoolean(KEY_DISCLOSURE_AGREED, true).apply()
    }

    fun everEnabled(context: Context): Boolean = state(context).getBoolean(KEY_EVER_ENABLED, false)

    fun recordSuccess(context: Context) {
        val s = state(context)
        s.edit().putInt(KEY_SUCCESS_COUNT, s.getInt(KEY_SUCCESS_COUNT, 0) + 1).apply()
    }
}
