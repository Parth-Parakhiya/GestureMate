package com.gestura.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
