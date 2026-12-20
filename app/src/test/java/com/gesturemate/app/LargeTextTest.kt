package com.gesturemate.app

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LargeTextTest {
    @Test fun segmentsStackOnlyWhenTextIsLarge() {
        assertFalse(stackSegments(1.0f, 3))
        assertFalse(stackSegments(1.3f, 3))
        assertTrue(stackSegments(1.3f, 4))
        assertTrue(stackSegments(1.5f, 2))
        assertTrue(stackSegments(2.0f, 3))
    }

    @Test fun islandCapsFontScaleButKeepsDensity() {
        val big = cappedDensity(Density(3f, 2f), 1f)
        assertEquals(3f, big.density)
        assertEquals(1f, big.fontScale)
        assertEquals(0.85f, cappedDensity(Density(3f, 0.85f), 1f).fontScale)
    }
}
