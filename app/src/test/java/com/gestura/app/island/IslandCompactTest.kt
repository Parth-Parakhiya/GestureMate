package com.gestura.app.island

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
}
