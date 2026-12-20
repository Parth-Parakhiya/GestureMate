package com.gesturemate.app.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PillLayoutTest {
    // A 1080 px screen with a 66 px camera in the middle, 32 px edge margin, 104 px slots.
    private val screenW = 1080
    private val centerX = 540
    private val gap = 66
    private val slot = 104
    private val edge = 32
    private val maxWidth = 1000

    private fun sides(lead: Int, trail: Int, cx: Int = centerX, w: Int = screenW, max: Int = maxWidth) =
        pillSides(lead, trail, gap, slot, cx, w, max, edge)

    @Test fun longTextStaysOnScreen() {
        val p = sides(5000, 5000)
        assertTrue("left ${p.left}", p.left >= edge)
        assertTrue("right ${p.left + p.width}", p.left + p.width <= screenW - edge)
        assertEquals(centerX, p.left + p.side + gap / 2)
        assertEquals(2 * p.side + gap, p.width)
    }

    @Test fun smallContentUsesSlot() {
        val p = sides(40, 60)
        assertEquals(slot, p.side)
        assertEquals(centerX - gap / 2 - slot, p.left)
    }

    @Test fun balancedTakesLarger() {
        val p = sides(150, 230)
        assertEquals(230, p.side)
        assertEquals(centerX, p.left + p.side + gap / 2)
    }

    @Test fun maxWidthCapsBothSides() {
        val p = sides(5000, 5000, max = 500)
        assertEquals((500 - gap) / 2, p.side)
    }

    @Test fun offCentreCameraUsesNearerEdge() {
        val p = sides(5000, 5000, cx = 300)
        assertEquals(300 - gap / 2 - edge, p.side)
        assertEquals(edge, p.left)
        assertEquals(300, p.left + p.side + gap / 2)
    }

    @Test fun reservedRightRoomShrinksBothSides() {
        // A detached circle beside the pill takes room on the right: pass a narrower screen.
        val p = sides(5000, 5000, w = screenW - 150)
        assertTrue(p.left + p.width <= screenW - 150 - edge)
        assertEquals(centerX, p.left + p.side + gap / 2)
    }

    @Test fun tinyScreenStillGetsSlot() {
        val p = sides(5000, 5000, w = 200, cx = 100)
        assertEquals(slot, p.side)
    }

    @Test fun rubberBandFollowsThenResists() {
        assertEquals(0f, rubberBand(0f, 80f), 0.001f)
        assertEquals(-rubberBand(30f, 80f), rubberBand(-30f, 80f), 0.001f)
        assertTrue(rubberBand(10f, 80f) > 8f) // almost 1:1 near the start
        assertTrue(rubberBand(10_000f, 80f) < 80f) // never past the limit
        assertTrue(rubberBand(200f, 80f) > rubberBand(100f, 80f))
    }

    @Test fun aSliderSqueezedNarrowerThanItsThumbStillDraws() {
        assertEquals(21f, thumbX(fill = 0f, width = 10f, radius = 21f), 0f) // a closing card: no crash
        assertEquals(21f, thumbX(fill = 0f, width = 300f, radius = 21f), 0f)
        assertEquals(150f, thumbX(fill = 150f, width = 300f, radius = 21f), 0f)
        assertEquals(279f, thumbX(fill = 300f, width = 300f, radius = 21f), 0f)
    }

    @Test fun numbersMeasureAsZeros() {
        assertEquals("000 m", zeroDigits("250 m"))
        assertEquals("0.0 km · 00%", zeroDigits("1.2 km · 45%"))
        assertEquals("Turn left", zeroDigits("Turn left"))
    }

    @Test fun peekCapIsTheSmallestOfTheLimits() {
        assertEquals(540, peekCap(gap = 100, sideMax = 252, screenW = 1080, maxWidth = 1000))
        assertEquals(500, peekCap(gap = 100, sideMax = 200, screenW = 1080, maxWidth = 1000))
        assertEquals(400, peekCap(gap = 100, sideMax = 200, screenW = 1080, maxWidth = 400))
    }

    @Test fun labelThatHalfFitsShows() {
        assertTrue(labelFits(textWidth = 200, room = 100))
        assertFalse(labelFits(textWidth = 201, room = 100))
    }
}
