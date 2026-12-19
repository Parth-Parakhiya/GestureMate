package com.gestura.app

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AwakeBudgetTest {
    @Test fun freshDayResetsUsage() {
        val b = AwakeBudget("2026-12-18", 1_000L)
        assertEquals(AwakeBudget("2026-12-19", 0L), b.on("2026-12-19"))
    }

    @Test fun sameDayKeepsUsage() = assertEquals(AwakeBudget("2026-12-19", 1_000L), AwakeBudget("2026-12-19", 1_000L).on("2026-12-19"))

    @Test fun plusAccumulates() = assertEquals(3_000L, AwakeBudget("d", 1_000L).plus(2_000L).usedMs)

    @Test fun exhaustedAtExactlyTheLimit() {
        assertEquals(5_400_000L, AwakeBudget.LIMIT_MS)
        assertFalse(AwakeBudget("d", 5_399_999L).exhausted)
        assertTrue(AwakeBudget("d", 5_400_000L).exhausted)
    }

    @Test fun remainingFloorsAtZero() {
        assertEquals(5_400_000L, AwakeBudget("d", 0L).remainingMs)
        assertEquals(1L, AwakeBudget("d", 5_399_999L).remainingMs)
        assertEquals(0L, AwakeBudget("d", 6_000_000L).remainingMs)
    }

    @Test fun dayKeyIsIso() = assertEquals("2026-12-19", dayKey(LocalDate.of(2026, 12, 19)))

    @Test fun pocketNeedsTenSecondsCovered() {
        val t = PocketTimer()
        assertFalse(t.onProximity(0, true))
        assertFalse(t.onProximity(9_999, true))
        assertTrue(t.onProximity(10_000, true))
        assertTrue(t.onProximity(20_000, true))
    }

    @Test fun farIsNeverPocketedAndRestartsTheClock() {
        val t = PocketTimer()
        assertFalse(t.onProximity(0, false))
        assertFalse(t.onProximity(50_000, false))
        assertFalse(t.onProximity(60_000, true))
        assertFalse(t.onProximity(69_999, true))
        assertTrue(t.onProximity(70_000, true))
    }

    @Test fun nearFarNearRestarts() {
        val t = PocketTimer()
        t.onProximity(0, true)
        assertFalse(t.onProximity(5_000, false))
        assertFalse(t.onProximity(6_000, true))
        assertFalse(t.onProximity(15_999, true))
        assertTrue(t.onProximity(16_000, true))
    }

    @Test fun resetForgetsTheCover() {
        val t = PocketTimer()
        t.onProximity(0, true)
        t.reset()
        assertFalse(t.onProximity(10_000, true))
        assertTrue(t.onProximity(20_000, true))
    }
}
