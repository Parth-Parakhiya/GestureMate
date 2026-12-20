package com.gesturemate.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelStripTest {
    @Test fun dismissPastThirtyPercent() {
        assertTrue(stripDismiss(48f, 160f, 0f))
        assertFalse(stripDismiss(47f, 160f, 0f))
    }

    @Test fun flingDismisses() {
        assertTrue(stripDismiss(5f, 160f, 1200f))
    }

    @Test fun flingAwayFromTheEdgeDoesNot() {
        assertFalse(stripDismiss(5f, 160f, -1500f))
    }
}
