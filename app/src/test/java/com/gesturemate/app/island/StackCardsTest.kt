package com.gesturemate.app.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StackCardsTest {

    private fun media() = IslandActivity(
        "media", IslandPriority.MEDIA, 0,
        IslandContent(null, "Song", live = LiveDetail.Media("Song", null, null, null, true, 0, 1f, 0, 0, null)),
    )
    private fun timer() = IslandActivity(
        "timer", IslandPriority.TIMER, 0,
        IslandContent(null, "Tea", live = LiveDetail.Clock(LiveKind.TIMER, 1_000L, true)),
    )
    private fun charging() = IslandActivity(
        "charging", IslandPriority.CHARGING, 0,
        IslandContent(null, "57%", live = LiveDetail.Charging(57, null, null, null, null)),
    )

    private val m = media()
    private val t = timer()
    private val c = charging()

    @Test fun liveInRankOrderThenWidgets() =
        assertEquals(
            listOf(StackCard.Live(t), StackCard.Live(m), StackCard.Widget(12)),
            stackCards(listOf(t, m), null, listOf(12), lockScreen = false),
        )

    @Test fun chargingJoinsEvenWithOthers() =
        assertEquals(listOf("timer", "charging"), stackCards(listOf(t), c, emptyList(), false).map { (it as StackCard.Live).key })

    @Test fun chargingNotDuplicatedWhenAlreadyRanked() =
        assertEquals(1, stackCards(listOf(c), c, emptyList(), false).size)

    @Test fun widgetsHiddenOnLockScreen() =
        assertEquals(listOf(StackCard.Live(m)), stackCards(listOf(m), null, listOf(12), lockScreen = true))

    @Test fun dragClosesOnlyPastThresholdWhenListCannotScroll() {
        assertTrue(stackClosesOnDrag(0f, 49f, 48f))
        assertFalse(stackClosesOnDrag(0f, 47f, 48f))
        assertFalse(stackClosesOnDrag(30f, 20f, 48f))
    }

    @Test fun widgetCardHeightComesFromTheProviderClamped() {
        assertEquals(96, widgetCardDp(minHeightDp = 40f, targetCells = 0))
        assertEquals(180, widgetCardDp(minHeightDp = 180f, targetCells = 0))
        assertEquals(232, widgetCardDp(minHeightDp = 400f, targetCells = 0))
        // The provider's own cell count wins over its minimum when it gives one.
        assertEquals(130, widgetCardDp(minHeightDp = 40f, targetCells = 2))
        assertEquals(232, widgetCardDp(minHeightDp = 40f, targetCells = 4))
    }

    @Test fun stackGrowsToFitUpToThreeQuartersOfTheScreen() {
        assertEquals(500, stackShownPx(contentPx = 500, top = 50, screenH = 2000, marginPx = 40))
        assertEquals(1410, stackShownPx(contentPx = 3000, top = 50, screenH = 2000, marginPx = 40))
    }

    @Test fun stackOpensOnlyWithTwoCardsAndNoAlert() {
        val s = IslandState(expandTimeoutMs = 6000)
        s.upsert(t)
        s.widgets = listOf(12)
        s.expand(0, stack = true)
        assertTrue(s.view.stackOpen)
        assertEquals(listOf(StackCard.Live(t), StackCard.Widget(12)), s.view.stack)
        s.collapse(1)
        assertFalse(s.view.stackOpen)
        // On the lock screen the widget stays hidden: one card, today's single card.
        s.lockScreen = true
        s.expand(2, stack = true)
        assertTrue(s.view.expanded)
        assertFalse(s.view.stackOpen)
    }

    @Test fun chargingJoinsTheStackEvenWithKeepChargingOff() {
        val s = IslandState(expandTimeoutMs = 6000)
        s.keepCharging = false
        s.upsert(t)
        s.upsert(c)
        // The pill still hides charging behind the timer...
        assertEquals(1, s.view.count)
        // ...but the stack the user opens shows it.
        s.expand(0, stack = true)
        assertTrue(s.view.stackOpen)
        assertEquals(listOf("timer", "charging"), s.view.stack.map { (it as StackCard.Live).key })
    }

    @Test fun drawWindowFlagsFollowWhatIsOpen() {
        fun has(flags: Int, f: Int) = flags and f == f
        val notTouchable = android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val notFocusable = android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        val altIme = android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
        val watchOutside = android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        val notModal = android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        // Closed (and what a hidden window goes back to): draws only.
        val closed = drawWindowFlags(widgetOpen = false, stackOpen = false)
        assertTrue(has(closed, notTouchable) && has(closed, notFocusable))
        assertFalse(has(closed, altIme) || has(closed, watchOutside))
        // The lone widget card: touchable (beside the card closes it), never focused.
        val widget = drawWindowFlags(widgetOpen = true, stackOpen = false)
        assertFalse(has(widget, notTouchable))
        assertTrue(has(widget, notFocusable))
        // The stack: touchable and focused for Back, but leaves the app's keyboard alone,
        // hears touches beyond it, and lets them through.
        val stack = drawWindowFlags(widgetOpen = false, stackOpen = true)
        assertFalse(has(stack, notTouchable) || has(stack, notFocusable))
        assertTrue(has(stack, altIme) && has(stack, watchOutside) && has(stack, notModal))
    }

    @Test fun outsideTouchesWithHiddenCoordinatesCountAsOutside() {
        val band = Box(100, 0, 300, 40)
        assertTrue(outsideClosesStack(0f, 0f, band))
        assertTrue(outsideClosesStack(150f, 900f, band))
        // A touch on the band (the touch window, above the stack's) is the band's own.
        assertFalse(outsideClosesStack(150f, 20f, band))
    }

    @Test fun talkBackMovingThroughTheStackKeepsItOpen() {
        assertTrue(pokesStack(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED))
        assertTrue(pokesStack(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED))
        assertFalse(pokesStack(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED))
    }

    @Test fun stackFallsBackToTheSingleCardWhenItShrinks() {
        val s = IslandState(expandTimeoutMs = 6000)
        s.upsert(t)
        s.upsert(m)
        s.expand(0, stack = true)
        assertTrue(s.view.stackOpen)
        s.remove("timer")
        assertTrue(s.view.expanded)
        assertFalse(s.view.stackOpen)
        assertEquals("media", s.view.main?.key)
    }

    @Test fun stackWithAWidgetLeftBecomesTheWidgetCard() {
        val s = IslandState(expandTimeoutMs = 6000)
        s.widget = true
        s.widgets = listOf(12)
        s.upsert(m)
        s.expand(0, stack = true)
        assertTrue(s.view.stackOpen)
        s.remove("media")
        assertTrue(s.view.expanded)
        assertFalse(s.view.stackOpen)
        assertTrue(s.view.widgetOpen)
    }

    @Test fun stackTimesOutLikeAnyCard() {
        val s = IslandState(expandTimeoutMs = 6000)
        s.upsert(t)
        s.upsert(m)
        s.expand(0, stack = true)
        s.touch(5000)
        s.tick(10_000)
        assertTrue(s.view.stackOpen)
        s.tick(11_000)
        assertFalse(s.view.expanded)
        assertFalse(s.view.stackOpen)
    }
}
