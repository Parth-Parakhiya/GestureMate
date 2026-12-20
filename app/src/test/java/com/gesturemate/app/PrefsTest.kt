package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which keys are per-phone state (not backed up) vs the user's settings (backed up). */
class PrefsTest {

    @Test
    fun deviceStateStaysOnThisPhone() {
        listOf(
            Prefs.KEY_ONBOARDED, Prefs.KEY_SUCCESS_COUNT, Prefs.KEY_REVIEW_ASKED, Prefs.KEY_EVER_ENABLED,
            "watchdog_last_notified", "watchdog_stopped_since",
            "checks_build", "checks_dismissed_build", "check_home", "check_drawer",
        ).forEach { assertTrue("$it should be device state", Prefs.isStateKey(it)) }
    }

    @Test
    fun userSettingsAreBackedUp() {
        listOf(
            Prefs.KEY_HOME, Prefs.KEY_LOCK_SCREEN, Prefs.KEY_STATUS_BAR, Prefs.KEY_IGNORE_GAMES,
            Prefs.KEY_EXCLUDED_APPS, Prefs.KEY_TIMEOUT, Prefs.KEY_HAPTICS, Prefs.KEY_FADE,
            Prefs.KEY_DOUBLE_ACTION, Prefs.KEY_TRIPLE_ACTION, Prefs.KEY_REMIND,
        ).forEach { assertFalse("$it should be a backed-up setting", Prefs.isStateKey(it)) }
    }

    @Test
    fun islandIsOffAndItsEventsAreOnExceptUnlock() {
        assertFalse(GesturePrefs.defaultOn(GesturePrefs.ISLAND_ON))
        listOf(
            GesturePrefs.ISLAND_LOCK_SCREEN, GesturePrefs.ISLAND_ACTIONS, GesturePrefs.ISLAND_HAPTICS,
            GesturePrefs.ISLAND_EV_CHARGING, GesturePrefs.ISLAND_EV_BATTERY, GesturePrefs.ISLAND_EV_HEADPHONES,
            GesturePrefs.ISLAND_EV_RINGER, GesturePrefs.ISLAND_EV_DND, GesturePrefs.ISLAND_EV_TORCH,
        ).forEach { assertTrue("$it should default on", GesturePrefs.defaultOn(it)) }
        assertFalse(GesturePrefs.defaultOn(GesturePrefs.ISLAND_EV_UNLOCK))
        assertEquals(6, GesturePrefs.defaultInt(GesturePrefs.ISLAND_COLLAPSE_S))
        assertEquals(0, GesturePrefs.defaultInt(GesturePrefs.ISLAND_FIT_X))
        assertTrue(GesturePrefs.isGestureKey(GesturePrefs.ISLAND_SIZE))
    }

    @Test
    fun islandLiveSourcesAndAllPeeksDefaultOn() {
        listOf(
            GesturePrefs.ISLAND_LIVE_MEDIA, GesturePrefs.ISLAND_LIVE_CALLS, GesturePrefs.ISLAND_LIVE_TIMERS,
            GesturePrefs.ISLAND_LIVE_NAV, GesturePrefs.ISLAND_LIVE_UPDATES, GesturePrefs.ISLAND_PEEKS,
            GesturePrefs.ISLAND_KEEP_CHARGING, GesturePrefs.ISLAND_PEEK_ALL,
        ).forEach { assertTrue("$it should default on", GesturePrefs.defaultOn(it)) }
        assertEquals(30, GesturePrefs.defaultInt(GesturePrefs.ISLAND_MEDIA_TIMEOUT_S))
        assertTrue(GesturePrefs.isGestureKey(GesturePrefs.ISLAND_PEEK_EXCLUDED))
    }

    @Test
    fun islandQuietEventsOnNoisyOnesOff() {
        listOf(
            GesturePrefs.ISLAND_EV_AIRPLANE, GesturePrefs.ISLAND_EV_VPN, GesturePrefs.ISLAND_EV_ROTATE,
            GesturePrefs.ISLAND_EV_DARK,
        ).forEach { assertTrue("$it should default on", GesturePrefs.defaultOn(it)) }
        listOf(
            GesturePrefs.ISLAND_EV_WIFI, GesturePrefs.ISLAND_EV_BRIGHTNESS, GesturePrefs.ISLAND_EV_BLUETOOTH,
            GesturePrefs.ISLAND_EV_USB, GesturePrefs.ISLAND_REPLY,
        ).forEach { assertFalse("$it should default off", GesturePrefs.defaultOn(it)) }
    }

    @Test fun islandVolumeOnByDefault() {
        assertTrue(GesturePrefs.defaultOn(GesturePrefs.ISLAND_VOLUME))
    }

    @Test
    fun phoneSpecificKeysAreDeviceKeys() {
        listOf(
            "edge_left_position", "edge_right_position", "bubble_side", "bubble_y",
            "island_widget_id", "island_widget_pkg",
        ).forEach { assertTrue("$it should stay on this phone", Prefs.isDeviceKey(it)) }
        listOf(
            "edge_left_length_dp", "edge_width_dp", "bubble_size_dp", "island_on", "home_double_tap", "onboarded",
        ).forEach { assertFalse("$it is not a device key", Prefs.isDeviceKey(it)) }
    }

    @Test
    fun backupSplitMovesEachDeviceKeyOnceAndLeavesOthers() {
        val settings = mapOf(
            "edge_left_position" to 300, "bubble_y" to 420, "bubble_side" to "LEFT",
            "island_widget_id" to 7, "island_widget_pkg" to "com.x",
            "edge_left_length_dp" to 120, "home_double_tap" to true,
        )
        assertEquals(
            mapOf(
                "edge_left_position" to 300, "bubble_y" to 420, "bubble_side" to "LEFT",
                "island_widget_id" to 7, "island_widget_pkg" to "com.x",
            ),
            Prefs.deviceMoves(settings, emptyMap<String, Any?>(), migrated = false),
        )
        assertEquals(emptyMap<String, Any?>(), Prefs.deviceMoves(settings, emptyMap<String, Any?>(), migrated = true))
    }

    @Test
    fun deviceValueAlreadyThereIsKept() {
        val moves = Prefs.deviceMoves(mapOf("bubble_y" to 420, "bubble_side" to "LEFT"), mapOf("bubble_y" to 500), migrated = false)
        assertEquals(mapOf("bubble_side" to "LEFT"), moves)
    }

    // ---- Vibrate → Feedback (Stage 7): derived when read, so an old backup still converts ----

    @Test
    fun oldVibrateOffBecomesFeedbackOff() = assertEquals(FeedbackMode.OFF, Prefs.feedbackMode(null, false))

    @Test
    fun oldVibrateOnBecomesAll() = assertEquals(FeedbackMode.ALL, Prefs.feedbackMode(null, true))

    @Test
    fun nothingStoredMeansAll() = assertEquals(FeedbackMode.ALL, Prefs.feedbackMode(null, null))

    @Test
    fun storedFeedbackWins() = assertEquals(FeedbackMode.VIBRATION, Prefs.feedbackMode("VIBRATION", false))

    @Test
    fun unknownStoredFallsBack() = assertEquals(FeedbackMode.OFF, Prefs.feedbackMode("LOUD", false))

    @Test
    fun pausedIsADeviceKey() {
        // Pausing is about this phone, now: a backup must not bring a pause to a new phone.
        assertTrue(Prefs.isDeviceKey(Prefs.KEY_PAUSED))
        assertFalse(Prefs.isStateKey(Prefs.KEY_PAUSED))
    }

    @Test
    fun awakeBudgetStaysOnThisPhone() {
        // This phone's battery use today: a backup must not spend a new phone's budget.
        assertEquals("awake_budget_day", Prefs.KEY_AWAKE_BUDGET_DAY)
        assertEquals("awake_budget_ms", Prefs.KEY_AWAKE_BUDGET_MS)
        assertTrue(Prefs.isDeviceKey(Prefs.KEY_AWAKE_BUDGET_DAY))
        assertTrue(Prefs.isDeviceKey(Prefs.KEY_AWAKE_BUDGET_MS))
        assertFalse(Prefs.isStateKey(Prefs.KEY_AWAKE_BUDGET_MS))
    }
}
