package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietRestoreTest {

    @Test
    fun flipUndoRestoresWhatItSet() {
        assertEquals(Undo.FILTER_ALL, flipUndo(FlipQuiet.PRIORITY, filter = 2, ringer = 2))
        assertEquals(Undo.FILTER_ALL, flipUndo(FlipQuiet.ALARMS, filter = 4, ringer = 2))
        assertEquals(Undo.RINGER_NORMAL, flipUndo(FlipQuiet.VIBRATE, filter = 1, ringer = 1))
    }

    @Test
    fun flipUndoLeavesAModeTheUserChanged() {
        assertEquals(Undo.NOTHING, flipUndo(FlipQuiet.PRIORITY, filter = 1, ringer = 2))
        assertEquals(Undo.NOTHING, flipUndo(FlipQuiet.VIBRATE, filter = 1, ringer = 2))
    }

    @Test
    fun nothingSavedNothingToDo() {
        assertEquals(Undo.NOTHING, flipUndo(null, filter = 2, ringer = 1))
    }

    @Test
    fun adaptiveComesBackOnlyIfWeTurnedItOffAndItIsStillManual() {
        assertTrue(restoreAdaptive(weTurnedItOff = true, modeNow = 0))
        assertFalse(restoreAdaptive(weTurnedItOff = true, modeNow = 1))
        assertFalse(restoreAdaptive(weTurnedItOff = false, modeNow = 0))
    }
}
