package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreviousAppTest {
    @Test fun noPreviousBeforeTwoApps() { val p = PreviousApp(); p.onForeground("a", true); assertNull(p.previous) }
    @Test fun switchingSetsPrevious() { val p = PreviousApp(); p.onForeground("a", true); p.onForeground("b", true); assertEquals("a", p.previous) }
    @Test fun launcherBetweenIsIgnored() { val p = PreviousApp(); p.onForeground("a", true); p.onForeground("launcher", false); p.onForeground("b", true); assertEquals("a", p.previous) }
    @Test fun backAndForth() { val p = PreviousApp(); listOf("a", "b", "a").forEach { p.onForeground(it, true) }; assertEquals("b", p.previous) }
    @Test fun sameAppTwiceKeepsPrevious() { val p = PreviousApp(); listOf("a", "b", "b").forEach { p.onForeground(it, true) }; assertEquals("a", p.previous) }
    @Test fun resetForgetsEverything() { val p = PreviousApp(); listOf("a", "b").forEach { p.onForeground(it, true) }; p.reset(); assertNull(p.previous); p.onForeground("c", true); assertNull(p.previous) }
    @Test fun planPrefersDoubleRecentsOnLauncher3() {
        assertEquals(PrevPlan.DOUBLE_RECENTS, prevAppPlan(true, "a"))
        assertEquals(PrevPlan.LAUNCH, prevAppPlan(false, "a"))
        assertEquals(PrevPlan.NOTHING, prevAppPlan(false, null))
        assertEquals(PrevPlan.DOUBLE_RECENTS, prevAppPlan(true, null)) // Launcher3 knows tasks we never saw
    }

    /** Launcher3 never showed its Overview in time: leave it, Home to launch the remembered app, Back when there's none. */
    @Test fun overviewTimeoutExit() {
        assertEquals(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME, overviewExit(hasPrevious = true))
        assertEquals(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK, overviewExit(hasPrevious = false))
    }
}
