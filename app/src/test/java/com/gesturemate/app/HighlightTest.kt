package com.gesturemate.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightTest {
    @Test fun aHighlightShowsOnce() {
        val h = Highlight("Tap speed")
        assertTrue(h.wants("Tap speed"))
        h.done()
        assertFalse(h.wants("Tap speed")) // the row coming back later doesn't flash again
    }

    @Test fun pickingTheSameRowAgainShowsAgain() {
        Highlight("Tap speed").done()
        assertTrue(Highlight("Tap speed").wants("Tap speed"))
    }

    @Test fun onlyItsOwnRow() = assertFalse(Highlight("Tap speed").wants("Vibrate"))
}
