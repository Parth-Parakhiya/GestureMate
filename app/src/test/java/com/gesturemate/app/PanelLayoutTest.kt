package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelLayoutTest {
    @Test fun stripWidthPerColumns() {
        assertEquals(88, stripWidthDp(1))
        assertEquals(160, stripWidthDp(2))
        assertEquals(160, stripWidthDp(3))
        assertEquals(88, stripWidthDp(0))
    }

    @Test fun noSideUsesTheRightEdge() {
        assertEquals(Side.RIGHT, stripSide(null))
        assertEquals(Side.LEFT, stripSide(Side.LEFT))
    }

    @Test fun stripCentresOnTheThumb() {
        assertEquals(800f, stripTop(1000f, 400f, 2400f, 100f, 100f), 0.01f)
        assertEquals(1000f, stripTop(null, 400f, 2400f, 100f, 100f), 0.01f)
    }

    @Test fun stripStaysBetweenTheBars() {
        assertEquals(100f, stripTop(50f, 400f, 2400f, 100f, 100f), 0.01f)
        assertEquals(1900f, stripTop(2390f, 400f, 2400f, 100f, 100f), 0.01f)
        assertEquals(100f, stripTop(1000f, 2600f, 2400f, 100f, 100f), 0.01f)
    }

    @Test fun emptyStripStillHasRoom() {
        assertTrue(STRIP_MIN_HEIGHT_DP >= 120)
        assertEquals(1920f, stripMaxHeight(2400f, 100f, 100f), 0.01f)
        assertEquals(800f, stripMaxHeight(1200f, 200f, 200f), 0.01f)
    }

    @Test fun recentsCappedByColumns() {
        val twelve = (1..12).map { "app$it" }
        assertEquals(listOf("app1", "app2", "app3", "app4"), stripRecents(twelve, 2))
        assertEquals(listOf("app1", "app2"), stripRecents(twelve, 1))
        assertEquals(listOf("app1"), stripRecents(listOf("app1"), 2))
    }

    @Test fun panelStyleDefaultsToCard() {
        assertEquals(PanelStyle.CARD, PanelStyle.parse(null))
        assertEquals(PanelStyle.CARD, PanelStyle.parse("bogus"))
        assertEquals(PanelStyle.STRIP, PanelStyle.parse("STRIP"))
    }

    @Test fun stripColumnsDefaultTwo() {
        assertEquals(2, GesturePrefs.defaultInt(GesturePrefs.PANEL_STRIP_COLUMNS))
    }
}
