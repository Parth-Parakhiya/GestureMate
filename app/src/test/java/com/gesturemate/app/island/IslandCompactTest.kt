package com.gesturemate.app.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IslandCompactTest {

    @Test
    fun peekWithALabelShowsOnlyTheLabel() {
        val c = compactOf(IslandContent(null, "Title", "Body", label = "Chat"), activity = false)
        assertNull(c.title)
        assertEquals(Trailing.Words("Chat", false), c.trailing)
    }

    @Test
    fun peekWithoutALabelIsUnchanged() {
        val c = compactOf(IslandContent(null, "Title", "Body"), activity = false)
        assertEquals("Title", c.title)
        assertEquals(Trailing.Words("Body", true), c.trailing)
    }

    @Test
    fun chargingShowsNoPercentInThePill() {
        val live = LiveDetail.Charging(76, null, null, null, null)
        val c = compactOf(IslandContent(null, "76%", progress = 0.76f, live = live), activity = true)
        assertNull(c.title)
        assertEquals(Trailing.Empty, c.trailing)
    }
}
