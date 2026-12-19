package com.gestura.app

import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingSessionTest {

    @Test fun fileNameIsStamped() {
        assertEquals("gestura-20261219-1530.csv", recordingFileName(LocalDateTime.of(2026, 12, 19, 15, 30, 59)))
        assertEquals("gestura-20260105-0903.csv", recordingFileName(LocalDateTime.of(2026, 1, 5, 9, 3)))
    }

    @Test fun headerHasDeviceAndColumns() {
        val h = recordingHeader("Google", "Pixel 11", "17", 37, "1.0", wakeAccel = true, wakeGyro = false)
        val lines = h.trimEnd().lines()
        assertTrue(lines.dropLast(1).all { it.startsWith("#") })
        assertEquals("segment,type,t_ns,x,y,z", lines.last())
        assertTrue(h.contains("Pixel 11"))
        assertTrue(h.contains("Google"))
        assertTrue(h.contains("sdk=37"))
        assertTrue(h.contains("wake_accel=true"))
        assertTrue(h.contains("wake_gyro=false"))
        assertTrue(h.endsWith("\n"))
    }

    @Test fun headerKeepsModelOnOneLine() {
        val h = recordingHeader("A\nB", "C\rD", "17", 37, "1.0", false, false)
        assertTrue(h.lines().dropLast(2).all { it.startsWith("#") })
    }

    @Test fun rowUsesRootLocale() {
        val old = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            assertEquals("CHOP,1,123456789,0.5,-1.25,9.81", recordingRow(Segment.CHOP, 1, 123456789L, 0.5f, -1.25f, 9.81f))
            assertEquals("BACK_TAP,4,5,0.0,0.0,0.0", recordingRow(Segment.BACK_TAP, 4, 5L, 0f, 0f, 0f))
        } finally {
            Locale.setDefault(old)
        }
    }

    @Test fun segmentDurations() {
        assertEquals(listOf(30, 30, 30, 30, 60), Segment.entries.map { it.seconds })
        assertEquals(listOf("CHOP", "TWIST", "BACK_TAP", "SHAKE", "NORMAL"), Segment.entries.map { it.name })
    }
}

class RecordingFlushTest {
    @Test fun flushesOncePerSecondOfSensorTime() {
        assertTrue(shouldFlush(lastNs = 0L, nowNs = 1_000_000_000L))
        assertTrue(!shouldFlush(lastNs = 0L, nowNs = 999_999_999L))
        assertTrue(shouldFlush(lastNs = 5_000_000_000L, nowNs = 6_500_000_000L))
    }

    @Test fun firstRowAlwaysFlushes() {
        assertTrue(shouldFlush(lastNs = null, nowNs = 42L))
    }
}
