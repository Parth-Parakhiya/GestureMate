package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarmWindowsTest {
    @Test fun panelOnlyWhenReachable() {
        assertEquals(setOf(WarmWindow.PANEL), warmWindows(panelReachable = true, islandOn = true, paused = false, trimmed = false))
        assertEquals(emptySet<WarmWindow>(), warmWindows(panelReachable = false, islandOn = true, paused = false, trimmed = false))
    }

    @Test fun hudOnlyWithoutTheIsland() {
        assertEquals(setOf(WarmWindow.HUD), warmWindows(panelReachable = false, islandOn = false, paused = false, trimmed = false))
        assertEquals(setOf(WarmWindow.PANEL, WarmWindow.HUD), warmWindows(panelReachable = true, islandOn = false, paused = false, trimmed = false))
    }

    @Test fun nothingWhilePausedOrTrimmed() {
        assertEquals(emptySet<WarmWindow>(), warmWindows(panelReachable = true, islandOn = false, paused = true, trimmed = false))
        assertEquals(emptySet<WarmWindow>(), warmWindows(panelReachable = true, islandOn = false, paused = false, trimmed = true))
    }

    @Test fun nothingWhileTheScreenIsOff() {
        assertEquals(emptySet<WarmWindow>(), warmWindows(panelReachable = true, islandOn = false, paused = false, trimmed = false, screenOn = false))
        assertEquals(setOf(WarmWindow.PANEL, WarmWindow.HUD), warmWindows(panelReachable = true, islandOn = false, paused = false, trimmed = false, screenOn = true))
    }

    @Test fun panelReachableFollowsTheChosenActions() {
        val panel = ActionChoice.of(TapAction.SHORTCUTS_PANEL)
        val torch = ActionChoice.of(TapAction.FLASHLIGHT)
        assertTrue(panelReachable(listOf(torch, panel)))
        assertFalse(panelReachable(listOf(torch, ActionChoice.NONE)))
    }
}
