package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which Status rows show for which settings, and which of them need attention. */
class StatusChecksTest {

    private fun uses(
        vararg actions: TapAction,
        listener: Boolean = false,
        flip: Boolean = false,
        slide: Boolean = false,
        reminder: Boolean = true,
    ) = Uses(actions.toSet(), listener, flip, slide, reminder)

    private val always = listOf(Check.ACCESSIBILITY, Check.NOTIFICATIONS, Check.BATTERY)
    private val allGranted = Granted(accessibility = true, notifications = true, listener = true, dnd = true, write = true, notRestricted = true)

    @Test
    fun accessibilityNotificationsAndBatteryAlwaysShow() = assertEquals(always, checksShown(uses()))

    @Test
    fun listenerRowOnlyWithAListenerFeature() {
        assertFalse(Check.NOTIFICATION_ACCESS in checksShown(uses(TapAction.FLASHLIGHT)))
        assertTrue(Check.NOTIFICATION_ACCESS in checksShown(uses(listener = true)))
    }

    @Test
    fun dndRowForDndSilentRingerOrFlip() {
        listOf(uses(TapAction.DO_NOT_DISTURB), uses(TapAction.SILENT), uses(TapAction.RING_VIBRATE), uses(flip = true)).forEach {
            assertTrue("$it", Check.DND_ACCESS in checksShown(it))
        }
        assertFalse(Check.DND_ACCESS in checksShown(uses(TapAction.FLASHLIGHT, TapAction.LOCK)))
    }

    @Test
    fun writeRowForRotateBrightnessOrTheSlide() {
        listOf(uses(TapAction.AUTO_ROTATE), uses(TapAction.AUTO_BRIGHTNESS), uses(slide = true)).forEach {
            assertTrue("$it", Check.WRITE_SETTINGS in checksShown(it))
        }
    }

    @Test
    fun keepAwakeNeedsNoWriteRow() = assertFalse(Check.WRITE_SETTINGS in checksShown(uses(TapAction.KEEP_AWAKE)))

    @Test
    fun rowsKeepOneOrder() = assertEquals(Check.entries, checksShown(uses(TapAction.SILENT, TapAction.AUTO_ROTATE, listener = true)))

    @Test
    fun panelItemsCountOnlyWhenThePanelIsReachable() {
        val panel = listOf(PanelItem.Action(TapAction.DO_NOT_DISTURB), PanelItem.App("com.x"))
        assertEquals(
            setOf(TapAction.FLASHLIGHT),
            chosenActions(listOf(ActionChoice.of(TapAction.FLASHLIGHT)), panel),
        )
        assertEquals(
            setOf(TapAction.SHORTCUTS_PANEL, TapAction.DO_NOT_DISTURB),
            chosenActions(listOf(ActionChoice.of(TapAction.SHORTCUTS_PANEL), ActionChoice.NONE), panel),
        )
    }

    @Test
    fun problemsAreShownChecksNotGranted() {
        val shown = checksShown(uses(TapAction.SILENT))
        assertEquals(emptyList<Check>(), problems(shown, allGranted))
        assertEquals(listOf(Check.DND_ACCESS), problems(shown, allGranted.copy(dnd = false, write = false)))
        assertEquals(listOf(Check.NOTIFICATIONS, Check.BATTERY), problems(shown, allGranted.copy(notifications = false, notRestricted = false)))
    }

    @Test
    fun attentionLeavesOutAccessibility() {
        assertEquals(0, attentionCount(listOf(Check.ACCESSIBILITY)))
        assertEquals(2, attentionCount(listOf(Check.ACCESSIBILITY, Check.DND_ACCESS, Check.BATTERY)))
    }

    @Test
    fun notificationsRowOnlyWithTheStopReminder() {
        // The notification permission is only for "Tell me if GestureMate stops": turned off, nothing to nag about.
        assertFalse(Check.NOTIFICATIONS in checksShown(uses(reminder = false)))
        val denied = allGranted.copy(notifications = false)
        assertEquals(emptyList<Check>(), problems(checksShown(uses(reminder = false)), denied))
        assertEquals(listOf(Check.NOTIFICATIONS), problems(checksShown(uses()), denied))
    }
}
