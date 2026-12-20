package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** The recent-gestures list: what it keeps, for how long, and that a line holds nothing else. */
class RecentGesturesTest {

    private val hour = 3_600_000L
    private fun e(at: Long, block: Block? = null) = RecentEvent(at, Feature.CHOP, ActionChoice.of(TapAction.FLASHLIGHT), block)

    @Test
    fun keepsTheLast30() {
        var list = emptyList<RecentEvent>()
        (1..31).forEach { list = RecentGestures.added(list, e(it.toLong()), now = 100) }
        assertEquals(30, list.size)
        assertEquals(2L, list.first().at)
        assertEquals(31L, list.last().at)
    }

    @Test
    fun dropsEventsOlderThan24Hours() {
        val now = 100 * hour
        val list = listOf(e(now - 25 * hour), e(now - 24 * hour), e(now - hour))
        assertEquals(listOf(now - 24 * hour, now - hour), RecentGestures.fresh(list, now).map { it.at })
        // Adding drops what has aged out, too.
        assertEquals(listOf(now), RecentGestures.added(list.take(1), e(now), now).map { it.at })
    }

    @Test
    fun roundTrips() {
        val list = listOf(
            e(1),
            RecentEvent(2, Feature.EDGE, ActionChoice(TapAction.OPEN_APP, "com.x"), null),
            e(3, Block.TOO_SOON),
            RecentEvent(4, Feature.DOUBLE_TAP, ActionChoice.of(TapAction.DO_NOT_DISTURB), Block.NEEDS_ACCESS),
        )
        assertEquals(list, RecentGestures.decode(RecentGestures.encode(list)))
    }

    @Test
    fun aLineHoldsOnlyTimeGestureActionAndBlock() {
        val text = RecentGestures.encode(listOf(e(1), e(2, Block.POCKET), RecentEvent(3, Feature.BUBBLE, ActionChoice(TapAction.OPEN_APP, "com.x"), null)))
        text.lines().forEach { assertEquals(4, it.split('|').size) }
    }

    @Test
    fun unknownOrTornLinesAreSkipped() {
        val good = RecentGestures.encode(listOf(e(5)))
        val s = listOf("1|NOT_A_FEATURE|FLASHLIGHT|", "2|CHOP|FLASHLIGHT|NOT_A_BLOCK", "3|CHOP|FLASHLIGHT", "x|CHOP|FLASHLIGHT|", "", good)
            .joinToString("\n")
        assertEquals(listOf(e(5)), RecentGestures.decode(s))
        assertTrue(RecentGestures.decode(null).isEmpty())
        assertTrue(RecentGestures.decode("").isEmpty())
    }

    @Test
    fun clearedListDecodesEmpty() = assertTrue(RecentGestures.decode(RecentGestures.encode(emptyList())).isEmpty())

    @Test
    fun labelShowsDayWhenNotToday() {
        val utc = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(DayLabel.TODAY, dayLabel(now - hour, now, utc))
        assertEquals(DayLabel.YESTERDAY, dayLabel(now - 12 * hour, now, utc))
        assertEquals(DayLabel.OLDER, dayLabel(now - 50 * hour, now, utc))
    }

    // ---- what a gesture's run leaves in Recent gestures ----

    /** Previous app with none, or a shortcut that can't start: listed as not run, not as a success. */
    @Test fun blockedRunIsListedAsUnavailable() {
        assertEquals(Block.UNAVAILABLE, recentBlock(Outcome.BLOCKED))
        assertEquals(Block.NEEDS_ACCESS, recentBlock(Outcome.NEEDS_ACCESS))
        assertEquals(null, recentBlock(Outcome.DONE))
        assertTrue(recordsRecent(TapAction.PREVIOUS_APP, Outcome.BLOCKED))
        assertTrue(recordsRecent(TapAction.APP_SHORTCUT, Outcome.BLOCKED))
    }

    @Test fun unavailableSurvivesTheFile() {
        val e = RecentEvent(5, Feature.DOUBLE_TAP, ActionChoice.of(TapAction.PREVIOUS_APP), Block.UNAVAILABLE)
        assertEquals(listOf(e), RecentGestures.decode(RecentGestures.encode(listOf(e))))
    }

    /** Opening the button's menu isn't worth listing; nothing done isn't either. */
    @Test fun buttonMenuNotListed() {
        assertFalse(recordsRecent(TapAction.BUTTON_MENU, Outcome.DONE))
        assertFalse(recordsRecent(TapAction.HOME, Outcome.NOTHING))
        assertTrue(recordsRecent(TapAction.HOME, Outcome.DONE))
    }

    /** A shortcut counts toward the rating prompt once it has really opened, not when it was handed over. */
    @Test fun shortcutCountsOnlyOnceOpened() {
        assertFalse(countsAsSuccess(TapAction.APP_SHORTCUT, Outcome.DONE))
        assertTrue(countsAsSuccess(TapAction.OPEN_APP, Outcome.DONE))
        assertFalse(countsAsSuccess(TapAction.PREVIOUS_APP, Outcome.BLOCKED))
    }
}
