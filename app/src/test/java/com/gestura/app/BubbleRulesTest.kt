package com.gestura.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleRulesTest {
    @Test fun tuckWhenMoreThanHalfPastEitherEdge() {
        assertTrue(BubbleTuck.shouldTuck(-29f, 56, 1080)); assertFalse(BubbleTuck.shouldTuck(-27f, 56, 1080))
        assertTrue(BubbleTuck.shouldTuck(1080f - 27f, 56, 1080)); assertFalse(BubbleTuck.shouldTuck(1080f - 29f, 56, 1080))
    }

    @Test fun tuckedLeavesFortyPercentVisible() {
        assertEquals(-60, BubbleTuck.tuckedLeft(false, 100, 1080)); assertEquals(1040, BubbleTuck.tuckedLeft(true, 100, 1080))
    }

    @Test fun keyboardPushesButtonUpOnlyWhenCovered() {
        assertEquals(500, BubbleKeyboard.y(500, 100, 1200, 16))
        assertEquals(1084, BubbleKeyboard.y(1150, 100, 1200, 16))
        assertEquals(1150, BubbleKeyboard.y(1150, 100, null, 16))
        assertEquals(0, BubbleKeyboard.y(1150, 100, 50, 16))
    }

    @Test fun fadeNeverBelowTwentyAndNotWithTalkBack() {
        assertEquals(20, BubbleFade.alpha(10, false)); assertEquals(45, BubbleFade.alpha(45, false)); assertEquals(100, BubbleFade.alpha(45, true))
    }

    @Test fun keyboardChoiceMigratesFromTheOldSwitch() {
        assertEquals("above", BubbleKeyboardChoice.resolve("above", true))
        assertEquals("hide", BubbleKeyboardChoice.resolve(null, true))
        assertEquals("show", BubbleKeyboardChoice.resolve(null, false))
        assertEquals("hide", BubbleKeyboardChoice.resolve("nonsense", true))
    }
}
