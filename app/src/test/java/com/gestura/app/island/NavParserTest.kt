package com.gestura.app.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavParserTest {

    @Test fun metricTitleAndInstruction() {
        val n = navInfo("250 m", "Turn left onto Main St", null, null)
        assertEquals("250 m", n.distance)
        assertEquals("Turn left onto Main St", n.instruction)
        assertNull(n.arrive)
        assertNull(n.left)
    }

    @Test fun kilometresWithDecimals() = assertEquals("1.2 km", navInfo("1.2 km", "Keep right", null, null).distance)

    @Test fun commaDecimals() = assertEquals("1,2 km", navInfo("1,2 km", "Rechts halten", null, null).distance)

    @Test fun imperial() {
        assertEquals("0.3 mi", navInfo("0.3 mi", "Turn right", null, null).distance)
        assertEquals("500 ft", navInfo("500 ft", "Turn right", null, null).distance)
    }

    @Test fun distanceAndInstructionInOneLine() {
        val n = navInfo("250 m · Turn left", null, null, null)
        assertEquals("250 m", n.distance)
        assertEquals("Turn left", n.instruction)
    }

    @Test fun mapsTimeLine24h() {
        val n = navInfo("250 m", "Turn left onto Main St", "12 min · 3.4 km · 10:42 ETA", null)
        assertEquals("250 m", n.distance) // the next turn's, not what's left of the trip
        assertEquals("12 min", n.left)
        assertEquals("10:42", n.arrive)
    }

    @Test fun twelveHourTimesAndHours() {
        val n = navInfo("0.3 mi", "Turn right onto Oak Ave", "1 hr 5 min - 42 mi - 3:05 PM", null)
        assertEquals("1 hr 5 min", n.left)
        assertEquals("3:05 PM", n.arrive)
        assertEquals("0.3 mi", n.distance)
    }

    @Test fun arriveWordAndBullets() {
        val n = navInfo("500 ft", "Head north", "Arrive 10:42 • 12 min", null)
        assertEquals("10:42", n.arrive)
        assertEquals("12 min", n.left)
    }

    @Test fun shortTextWinsForDistance() {
        val n = navInfo("Turn left onto Main St", "toward Centre", null, "250 m")
        assertEquals("250 m", n.distance)
        assertEquals("Turn left onto Main St", n.instruction)
    }

    @Test fun missingPartsAreNull() {
        val n = navInfo(null, null, null, null)
        assertNull(n.distance)
        assertNull(n.instruction)
        assertNull(n.arrive)
        assertNull(n.left)
        val m = navInfo("Rerouting…", null, null, null)
        assertNull(m.distance)
        assertEquals("Rerouting…", m.instruction)
    }

    @Test fun leadingInBeforeDistance() = assertEquals("250 m", navInfo("In 250 m", "Turn left", null, null).distance)
}
