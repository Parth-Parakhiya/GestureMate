package com.gesturemate.app

import com.gesturemate.app.island.AlertGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavTest {
    @Test fun popAtRootStays() {
        val s = BackStack()
        assertFalse(s.pop())
        assertEquals(Page.Home, s.top)
    }

    @Test fun pushThenPop() {
        val s = BackStack()
        s.push(Page.Gesture(Feature.CHOP))
        s.push(Page.Exclusions)
        assertTrue(s.pop())
        assertEquals(Page.Gesture(Feature.CHOP), s.top)
        assertEquals(2, s.depth)
    }

    @Test fun statusPageRoundTrips() {
        val s = BackStack(listOf(Page.Home, Page.Status))
        assertEquals(Page.Status, BackStack.decode(s.encode()).top)
        assertEquals(Page.Status, decodePage(Page.Status.encode()))
    }

    @Test fun recordPageRoundTrips() {
        assertEquals(Page.Record, decodePage(Page.Record.encode()))
        assertEquals(Page.Record, BackStack.decode(BackStack(listOf(Page.Home, Page.Record)).encode()).top)
    }

    @Test fun stackRoundTrips() {
        val s = BackStack(listOf(Page.Home, Page.Gesture(Feature.ISLAND), Page.Exclusions))
        assertEquals(s.encode(), BackStack.decode(s.encode()).encode())
        assertEquals(Page.Exclusions, BackStack.decode(s.encode()).top)
    }

    @Test fun unreadableStackIsHome() {
        assertEquals(Page.Home, BackStack.decode("Gesture:NOPE|??").top)
        assertEquals(1, BackStack.decode(null).depth)
    }

    @Test fun stackNeverStartsWithoutHome() =
        assertEquals(Page.Home, BackStack.decode(Page.Exclusions.encode()).pages.first())

    @Test fun alertPageRoundTrips() {
        val s = BackStack(listOf(Page.Home, Page.Gesture(Feature.ISLAND), Page.IslandAlerts(AlertGroup.CONNECTIONS)))
        assertEquals(Page.IslandAlerts(AlertGroup.CONNECTIONS), BackStack.decode(s.encode()).top)
    }

    // The panel's Edit button asks for a page; Android may bring GestureMate back without the new intent.

    @Test fun aPageRequestIsTakenOnce() {
        PageRequest.ask(Feature.DOUBLE_TAP)
        assertEquals(Feature.DOUBLE_TAP, PageRequest.take())
        assertEquals(null, PageRequest.take())
    }

    @Test fun theLatestPageRequestWins() {
        PageRequest.ask(Feature.FLIP)
        PageRequest.ask(Feature.CHOP)
        assertEquals(Feature.CHOP, PageRequest.take())
    }

    @Test fun failedStartClearsThePageRequest() {
        PageRequest.take()
        var threw = false
        try {
            PageRequest.offer(Feature.CHOP) { throw IllegalStateException("no activity") }
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue(threw)
        assertEquals(null, PageRequest.take())
    }

    @Test fun offeredPageIsTaken() {
        PageRequest.take()
        PageRequest.offer(Feature.CHOP) { }
        assertEquals(Feature.CHOP, PageRequest.take())
    }

    @Test fun disclosurePageRoundTrips() {
        val s = BackStack.decode(BackStack(listOf(Page.Home, Page.Disclosure)).encode())
        assertEquals(Page.Disclosure, s.top)
    }

    // Search opening a Home row rebuilds [Home] with a new opening: Home must not slide onto itself.
    @Test fun samePageDoesNotSlide() {
        val home = BackStack()
        assertEquals(0, pageSlide(home, BackStack()))
        val chop = BackStack(listOf(Page.Home, Page.Gesture(Feature.CHOP)))
        assertEquals(1, pageSlide(home, chop))
        assertEquals(-1, pageSlide(chop, home))
        assertEquals(0, pageSlide(chop, BackStack(listOf(Page.Home, Page.Gesture(Feature.CHOP)))))
    }
}
