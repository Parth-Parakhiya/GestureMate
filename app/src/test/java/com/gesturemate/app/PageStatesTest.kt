package com.gesturemate.app

import androidx.compose.material3.ExperimentalMaterial3Api
import com.gesturemate.app.island.AlertGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalMaterial3Api::class)
class PageStatesTest {
    private val island = Page.Gesture(Feature.ISLAND)
    private val stack = BackStack(listOf(Page.Home, island))

    @Test
    fun aPageKeepsItsStateWhileAnotherIsOnTop() {
        val states = PageStates()
        val s = states.of(stack, 1, island)
        s.scroll.dispatchRawDelta(500f)
        states.keep(stack.copy().also { it.push(Page.IslandAlerts(AlertGroup.CONNECTIONS)) })
        assertSame(s, states.of(stack, 1, island))
        assertEquals(500, states.of(stack, 1, island).scroll.value)
    }

    @Test
    fun aPageOpenedAgainStartsAtTheTop() {
        val states = PageStates()
        states.of(stack, 1, island).scroll.dispatchRawDelta(500f)
        states.keep(BackStack(listOf(Page.Home)))
        assertEquals(0, states.of(stack, 1, island).scroll.value)
    }

    @Test
    fun theSamePageInAnotherPlaceHasItsOwnState() {
        val states = PageStates()
        states.of(stack, 1, island).scroll.dispatchRawDelta(500f)
        assertEquals(0, states.of(stack, 2, island).scroll.value)
    }

    @Test
    fun positionsSurviveSaving() {
        val states = PageStates()
        val s = states.of(stack, 1, island)
        s.scroll.dispatchRawDelta(500f)
        s.bar.heightOffset = -120f
        val restored = PageStates(states.save()).of(BackStack.decode(stack.encode()), 1, island)
        assertEquals(500, restored.scroll.value)
        assertEquals(-120f, restored.bar.heightOffset, 0f)
    }

    // A page restored fully collapsed has a zero-height big title, so the bar never measures its
    // limit again: without the saved limit it counts as expanded and shows no title at all.
    @Test
    fun aCollapsedTitleBarStaysCollapsedAfterRotating() {
        val states = PageStates()
        val s = states.of(stack, 1, island)
        s.bar.heightOffsetLimit = -300f
        s.bar.heightOffset = -300f
        val restored = PageStates(states.save()).of(BackStack.decode(stack.encode()), 1, island)
        assertEquals(1f, restored.bar.collapsedFraction, 0.001f)
    }

    @Test
    fun aPageOpenedAnewFromOutsideStartsAtTheTop() {
        val states = PageStates()
        states.of(stack, 1, island).scroll.dispatchRawDelta(500f)
        val fromEditButton = BackStack(listOf(Page.Home, island))
        states.keep(fromEditButton)
        assertEquals(0, states.of(fromEditButton, 1, island).scroll.value)
    }

    @Test
    fun pushAndPopKeepTheOpening() {
        val pushed = stack.copy().also { it.push(Page.Exclusions) }
        val popped = pushed.copy().also { it.pop() }
        assertEquals(stack.opening, popped.opening)
        assertNotEquals(stack.opening, BackStack(listOf(Page.Home, island)).opening)
    }
}
