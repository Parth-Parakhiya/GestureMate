package com.gesturemate.app.island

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
        assertEquals("toward Centre", n.detail)
    }

    @Test fun leftoverTextIsKeptAsDetail() {
        val n = navInfo("Head north", "Main St toward 5th Ave", null, null)
        assertEquals("Head north", n.instruction)
        assertEquals("Main St toward 5th Ave", n.detail)
        assertEquals(null, navInfo("250 m", "Turn left", "12 min", null).detail)
    }

    @Test fun aSpacedDashInsideAnInstructionIsKept() {
        assertEquals("Turn left onto A1 - Great North Rd", navInfo("Turn left onto A1 - Great North Rd", null, null, null).instruction)
        val n = navInfo("Turn left", null, "12 min - 3.4 km", null)
        assertEquals("12 min", n.left)
    }

    @Test fun theAppsLanguagesParse() {
        // German
        val de = navInfo("In 250 m", "Links abbiegen auf Hauptstraße", "12 Min. · 3,4 km · Ankunft 10:42", null)
        assertEquals("250 m", de.distance)
        assertEquals("Links abbiegen auf Hauptstraße", de.instruction)
        assertEquals("12 Min.", de.left)
        assertNull(de.detail)
        assertEquals("1 Std. 5 Min.", navInfo("Rechts", null, "1 Std. 5 Min.", null).left)
        // French, Spanish, Portuguese
        assertEquals("250 m", navInfo("Dans 250 m", "Tourner à gauche", null, null).distance)
        assertEquals("1 h 05", navInfo("Tourner à gauche", null, "1 h 05 · 12 km", null).left)
        assertEquals("1,2 km", navInfo("En 1,2 km", "Gira a la izquierda", null, null).distance)
        assertEquals("15 minutos", navInfo("Vire à esquerda", null, "15 minutos", null).left)
        assertEquals("1,2 km", navInfo("Em 1,2 km", "Vire à esquerda", null, null).distance)
        // Hindi and Japanese
        val hi = navInfo("250 मी", "बाएं मुड़ें", "12 मिनट", null)
        assertEquals("250 मी", hi.distance)
        assertEquals("बाएं मुड़ें", hi.instruction)
        assertEquals("12 मिनट", hi.left)
        assertEquals("1 घंटा 5 मिनट", navInfo("दाएं मुड़ें", null, "1 घंटा 5 मिनट", null).left)
        val ja = navInfo("250 m", "左方向です", "12 分 · 1 時間 5 分", null)
        assertEquals("左方向です", ja.instruction)
        assertEquals("12 分", ja.left)
        assertNull(ja.detail)
    }

    @Test fun noBreakSpacesParse() {
        val n = navInfo("250\u00A0m", "Turn left", "Arrive 3:05\u202FPM · 12\u00A0min", null)
        assertEquals("250 m", n.distance)
        assertEquals("3:05 PM", n.arrive)
        assertEquals("12 min", n.left)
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
