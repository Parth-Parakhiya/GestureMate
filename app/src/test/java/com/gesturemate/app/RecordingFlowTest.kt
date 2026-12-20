package com.gesturemate.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecordingFlowTest {
    @get:Rule val tmp = TemporaryFolder()

    private val header = recordingHeader("Google", "Pixel", "17", 37, "1.0", false, false)
    private fun row(i: Int) = recordingRow(Segment.CHOP, 1, i * 1000L, 0.1f, 0.2f, 9.8f) + "\n"

    @Test fun segmentsRunInOrderAndEnd() {
        assertEquals(Segment.TWIST, Segment.CHOP.next())
        assertEquals(Segment.NORMAL, Segment.SHAKE.next())
        assertNull(Segment.NORMAL.next())
        assertNull(Segment.PAUSE.next())
    }

    @Test fun usableStopsReadingAtTheFirstRow() {
        var read = 0
        val lines = (header + row(1)).lineSequence() + generateSequence { read++; "never read" }.take(3)
        assertTrue(isUsableRecording(lines))
        assertEquals(0, read)
    }

    @Test fun headerAloneIsNotUsable() {
        assertEquals(0, dataRowCount(header.lineSequence()))
        assertFalse(isUsableRecording(header.lineSequence()))
        assertFalse(isUsableRecording(emptySequence()))
    }

    @Test fun rowsMakeItUsable() {
        assertEquals(2, dataRowCount((header + row(1) + row(2)).lineSequence()))
        assertTrue(isUsableRecording((header + row(1)).lineSequence()))
    }

    @Test fun noDirectoryOrNoFilesGivesNothing() {
        assertNull(usableRecording(File(tmp.root, "missing")))
        assertNull(usableRecording(tmp.newFolder("empty")))
    }

    @Test fun newestFileWithRowsIsChosen() {
        val dir = tmp.newFolder("r")
        val old = File(dir, "gesturemate-20261219-1000.csv").apply { writeText(header + row(1)); setLastModified(1000) }
        val new = File(dir, "gesturemate-20261219-1100.csv").apply { writeText(header + row(1)); setLastModified(2000) }
        assertEquals(new, usableRecording(dir))
        new.writeText(header) // the newest one has only its header: not usable, and the old one is not offered instead
        new.setLastModified(3000)
        assertNull(usableRecording(dir))
        assertTrue(old.exists())
    }

    @Test fun nonCsvFilesAreIgnored() {
        val dir = tmp.newFolder("r2")
        File(dir, "notes.txt").writeText(header + row(1))
        assertNull(usableRecording(dir))
    }
}

class RecordingViewTest {
    @Test fun recordingWins() {
        assertEquals(RecordingView.RECORDING, recordingView(recording = true, fileChecked = false, hasUsableFile = false))
        assertEquals(RecordingView.RECORDING, recordingView(recording = true, fileChecked = true, hasUsableFile = true))
    }

    @Test fun nothingIsOfferedBeforeTheFolderWasChecked() {
        assertEquals(RecordingView.LOADING, recordingView(recording = false, fileChecked = false, hasUsableFile = false))
        assertEquals(RecordingView.LOADING, recordingView(recording = false, fileChecked = false, hasUsableFile = true))
    }

    @Test fun aFileWithNothingRecordingIsReady() {
        assertEquals(RecordingView.READY, recordingView(recording = false, fileChecked = true, hasUsableFile = true))
    }

    @Test fun otherwiseTheSteps() {
        assertEquals(RecordingView.STEPS, recordingView(recording = false, fileChecked = true, hasUsableFile = false))
    }
}
