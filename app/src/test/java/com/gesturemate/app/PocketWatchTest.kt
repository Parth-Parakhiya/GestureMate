package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Awake mode's pocket watch: [PocketWatch.pocketed] true means no awake lock. */
class PocketWatchTest {
    private fun started() = PocketWatch().apply { begin() }

    @Test fun waitingForTheFirstReadingTakesNoLock() = assertTrue(started().pocketed)

    @Test fun coveredAtScreenOffTakesNoLockUntilUncovered() {
        val w = started()
        assertFalse(w.onReading(0, near = true))
        assertTrue(w.pocketed)
        assertNull(w.recheckInMs(0))
        assertFalse(w.onCheck(60_000))
        assertTrue(w.pocketed)
        assertTrue(w.onReading(60_000, near = false))
        assertFalse(w.pocketed)
    }

    @Test fun firstReadingFarTakesTheLock() {
        val w = started()
        assertTrue(w.onReading(0, near = false))
        assertFalse(w.pocketed)
        assertNull(w.recheckInMs(0))
    }

    @Test fun fallbackWithNoReadingTakesTheLock() {
        val w = started()
        assertTrue(w.onWaitOver())
        assertFalse(w.pocketed)
        assertFalse(w.onWaitOver())
    }

    @Test fun nearAfterTheFallbackReleasesOnlyAfterTenSeconds() {
        val w = started()
        w.onWaitOver()
        assertFalse(w.onReading(1_000, near = true))
        assertFalse(w.pocketed)
        assertEquals(10_000L, w.recheckInMs(1_000))
        assertFalse(w.onCheck(10_999))
        assertEquals(1L, w.recheckInMs(10_999))
        assertTrue(w.onCheck(11_000))
        assertTrue(w.pocketed)
    }

    @Test fun coveredTenSecondsThenFarTakesTheLockAgain() {
        val w = started()
        w.onReading(0, near = false)
        assertFalse(w.onReading(1_000, near = true))
        assertTrue(w.onCheck(11_000))
        assertTrue(w.pocketed)
        assertNull(w.recheckInMs(11_000))
        assertTrue(w.onReading(12_000, near = false))
        assertFalse(w.pocketed)
        assertNull(w.recheckInMs(12_000))
    }

    @Test fun briefCoverKeepsTheLock() {
        val w = started()
        w.onReading(0, near = false)
        w.onReading(1_000, near = true)
        assertFalse(w.onReading(5_000, near = false))
        assertFalse(w.onCheck(11_000))
        assertFalse(w.pocketed)
    }

    @Test fun anotherNearValueKeepsTheDeadline() {
        val w = started()
        w.onReading(0, near = false)
        w.onReading(1_000, near = true)
        assertFalse(w.onReading(4_000, near = true))
        assertEquals(7_000L, w.recheckInMs(4_000))
    }

    @Test fun aReadingAfterTheFirstEndsTheWaitSoTheFallbackDoesNothing() {
        val w = started()
        w.onReading(0, near = false)
        assertFalse(w.onWaitOver())
        assertFalse(w.pocketed)
    }

    @Test fun beginStartsAfresh() {
        val w = started()
        w.onWaitOver()
        w.onReading(0, near = true)
        w.onCheck(10_000)
        w.begin()
        assertTrue(w.pocketed)
        assertFalse(w.onReading(20_000, near = true))
        assertTrue(w.pocketed)
    }
}
