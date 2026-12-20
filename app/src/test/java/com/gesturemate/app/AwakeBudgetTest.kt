package com.gesturemate.app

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

    @Test fun countAddsTheHeldStretchToToday() {
        val c = countAwake(AwakeBudget("2026-12-19", 1_000L), "2026-12-19", sinceMs = 50_000L, nowMs = 80_000L)
        assertEquals(AwakeBudget("2026-12-19", 31_000L), c.budget)
        assertFalse(c.release)
    }

    @Test fun countOnANewDayStartsFromZero() {
        val c = countAwake(AwakeBudget("2026-12-18", 5_400_000L), "2026-12-19", sinceMs = 0L, nowMs = 2_000L)
        assertEquals(AwakeBudget("2026-12-19", 2_000L), c.budget)
        assertFalse(c.release)
    }

    @Test fun countNeverSubtracts() =
        assertEquals(500L, countAwake(AwakeBudget("d", 500L), "d", sinceMs = 9_000L, nowMs = 1_000L).budget.usedMs)

    @Test fun countReachingTheLimitReleases() {
        val c = countAwake(AwakeBudget("d", 5_300_000L), "d", sinceMs = 0L, nowMs = 100_000L)
        assertEquals(5_400_000L, c.budget.usedMs)
        assertTrue(c.release)
    }

    @Test fun nextCountIsFiveMinutesOrWhenTheBudgetRunsOut() {
        assertEquals(300_000L, AwakeBudget.PERSIST_MS)
        assertEquals(300_000L, countAwake(AwakeBudget("d", 0L), "d", 0L, 0L).nextCountMs)
        assertEquals(300_000L, countAwake(AwakeBudget("d", 5_100_000L), "d", 0L, 0L).nextCountMs)
        assertEquals(120_000L, countAwake(AwakeBudget("d", 5_000_000L), "d", 0L, 280_000L).nextCountMs)
        assertEquals(0L, countAwake(AwakeBudget("d", 5_400_000L), "d", 0L, 0L).nextCountMs)
    }

    @Test fun pocketDueInCountsDownFromTheFirstNear() {
        val t = PocketTimer()
        assertEquals(10_000L, t.dueInMs(0))
        t.onProximity(1_000, true)
        assertEquals(6_000L, t.dueInMs(5_000))
        assertEquals(0L, t.dueInMs(12_000))
        t.onProximity(13_000, false)
        assertEquals(10_000L, t.dueInMs(14_000))
    }
}
