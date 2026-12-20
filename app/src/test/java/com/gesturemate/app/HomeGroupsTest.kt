package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeGroupsTest {

    @Test fun everyFeatureButIslandInExactlyOneGroup() {
        val listed = homeGroups().flatMap { it.second }
        assertEquals(Feature.entries.filter { it != Feature.ISLAND }.toSet(), listed.toSet())
        assertEquals(listed.size, listed.toSet().size)
    }

    @Test fun groupsInPixelOrder() = assertEquals(
        listOf(Feature.Section.TAPS_TOUCH, Feature.Section.MOTION, Feature.Section.BUTTONS, Feature.Section.PROTECTION),
        homeGroups().map { it.first },
    )

    @Test fun tapsAndTouchOrder() = assertEquals(
        listOf(Feature.DOUBLE_TAP, Feature.EDGE, Feature.BUBBLE, Feature.BRIGHTNESS, Feature.PANEL),
        homeGroups().first().second,
    )

    @Test fun motionButtonsProtectionOrder() {
        val g = homeGroups().toMap()
        assertEquals(
            listOf(Feature.CHOP, Feature.TWIST, Feature.BACK_TAP, Feature.SHAKE, Feature.FLIP, Feature.PUT_AWAY, Feature.WAVE),
            g[Feature.Section.MOTION],
        )
        assertEquals(listOf(Feature.VOLUME), g[Feature.Section.BUTTONS])
        assertEquals(listOf(Feature.POCKET), g[Feature.Section.PROTECTION])
    }

    @Test fun summaries() {
        val s = { on: Boolean, sw: Boolean, a: String? -> rowSummary(on, sw, a, "On", "Off", { "On · $it" }, "desc") }
        assertEquals("On · Flashlight", s(true, true, "Flashlight"))
        assertEquals("On", s(true, true, null))
        assertEquals("Off", s(false, true, "Flashlight"))
        assertEquals("desc", s(false, false, null))
    }
}
