package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BubbleShapeTest {
    @Test fun nothingBeforeSixteenDp() {
        assertNull(bubbleShape(15f, false))
    }

    @Test fun tabGrowsBeforeArming() {
        assertEquals(26f, bubbleShape(36f, false)!!.widthDp, 0.01f)
        assertEquals(52f, bubbleShape(56f, false)!!.widthDp, 0.01f)
        assertEquals(52f, bubbleShape(80f, false)!!.widthDp, 0.01f)
        val tab = bubbleShape(56f, false)!!
        assertEquals(46f, tab.heightDp, 0.01f)
        assertEquals(16f, tab.edgeRadiusDp, 0.01f)
        assertEquals(20f, tab.farRadiusDp, 0.01f)
    }

    @Test fun armedIsACircle() {
        assertEquals(BubbleSize(48f, 48f, 24f, 24f), bubbleShape(60f, true))
    }

    @Test fun armedStretches() {
        assertEquals(54f, bubbleShape(124f, true)!!.widthDp, 0.01f)
        assertEquals(60f, bubbleShape(200f, true)!!.widthDp, 0.01f)
    }
}
