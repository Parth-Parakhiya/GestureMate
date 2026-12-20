package com.gesturemate.app.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandMoveTest {

    private val act = IslandActivity("m", IslandPriority.MEDIA, 0, IslandContent(null, "Song"))
    private val peek = IslandAlert("p", IslandContent(null, "Sam"), 5000, expandable = true)
    private val plain = IslandAlert("a", IslandContent(null, "Ring"), 2000)

    private fun v(main: IslandActivity? = null, alert: IslandAlert? = null, expanded: Boolean = false) =
        IslandState.View(main, null, alert, expanded)

    @Test
    fun tapOpensTheCardThenTheApp() {
        assertEquals(IslandMove.EXPAND, islandMove(IslandGesture.TAP, v(main = act)))
        assertEquals(IslandMove.OPEN_MAIN, islandMove(IslandGesture.TAP, v(main = act, expanded = true)))
        assertEquals(IslandMove.EXPAND, islandMove(IslandGesture.TAP, v(main = act, alert = peek)))
        assertEquals(IslandMove.OPEN_ALERT, islandMove(IslandGesture.TAP, v(alert = peek, expanded = true)))
    }

    @Test
    fun tapOnAPlainAlertDismissesIt() = assertEquals(IslandMove.DISMISS, islandMove(IslandGesture.TAP, v(main = act, alert = plain)))

    @Test
    fun holdOpensTheAppStraightAway() {
        assertEquals(IslandMove.OPEN_MAIN, islandMove(IslandGesture.LONG_PRESS, v(main = act)))
        assertEquals(IslandMove.OPEN_ALERT, islandMove(IslandGesture.LONG_PRESS, v(alert = peek)))
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.LONG_PRESS, v(main = act, expanded = true)))
    }

    @Test
    fun swipesExpandCollapseAndClear() {
        assertEquals(IslandMove.EXPAND, islandMove(IslandGesture.SWIPE_DOWN, v(main = act)))
        assertEquals(IslandMove.COLLAPSE, islandMove(IslandGesture.SWIPE_UP, v(main = act, expanded = true)))
        assertEquals(IslandMove.DISMISS, islandMove(IslandGesture.SWIPE_UP, v(alert = plain)))
        assertEquals(IslandMove.CLEAR, islandMove(IslandGesture.SWIPE_LEFT, v(alert = peek)))
    }

    private val nav = IslandActivity("n", IslandPriority.NAVIGATION, 0, IslandContent(null, "Turn left"))
    private val song = IslandActivity(
        "media", IslandPriority.MEDIA, 0,
        IslandContent(
            null, "Song",
            live = LiveDetail.Media("Song", null, null, null, true, 0, 1f, 0, 0, null, skip = {}),
        ),
    )
    private fun many(main: IslandActivity, alert: IslandAlert? = null, expanded: Boolean = false, count: Int = 2) =
        IslandState.View(main, nav, alert, expanded, count = count, index = 0)

    @Test
    fun theCircleOnlyEverSwitchesActivities() {
        assertEquals(IslandMove.NEXT, islandMove(IslandGesture.NEXT_ACTIVITY, many(song)))
        assertEquals(IslandMove.PREVIOUS, islandMove(IslandGesture.PREVIOUS_ACTIVITY, many(song)))
        // A peek that arrived mid-tap, or the second activity that just ended: nothing, never clear or skip.
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.NEXT_ACTIVITY, many(song, alert = peek)))
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.NEXT_ACTIVITY, many(song, count = 1)))
    }

    @Test
    fun sidewaysSwipeTable() {
        // A showing alert or peek is cleared.
        assertEquals(IslandMove.CLEAR, islandMove(IslandGesture.SWIPE_LEFT, many(song, alert = plain)))
        assertEquals(IslandMove.CLEAR, islandMove(IslandGesture.SWIPE_RIGHT, many(song, alert = peek, expanded = true)))
        // Two or more activities: next and previous, on the pill or on an open card.
        assertEquals(IslandMove.NEXT, islandMove(IslandGesture.SWIPE_LEFT, many(song)))
        assertEquals(IslandMove.PREVIOUS, islandMove(IslandGesture.SWIPE_RIGHT, many(song)))
        assertEquals(IslandMove.NEXT, islandMove(IslandGesture.SWIPE_LEFT, many(nav, expanded = true)))
        // A single song: skip tracks.
        assertEquals(IslandMove.SKIP_NEXT, islandMove(IslandGesture.SWIPE_LEFT, many(song, count = 1)))
        assertEquals(IslandMove.SKIP_PREVIOUS, islandMove(IslandGesture.SWIPE_RIGHT, many(song, count = 1)))
        // Anything else: nothing.
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.SWIPE_LEFT, many(nav, count = 1)))
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.SWIPE_LEFT, v()))
        val noSkip = song.copy(content = song.content.copy(live = (song.content.live as LiveDetail.Media).copy(skip = null)))
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.SWIPE_LEFT, many(noSkip, count = 1)))
        val widgetOpen = IslandState.View(song, nav, null, true, widget = true, widgetOpen = true, count = 2)
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.SWIPE_LEFT, widgetOpen))
    }

    @Test fun nothingToDoWhenIdle() = assertEquals(IslandMove.NONE, islandMove(IslandGesture.TAP, v()))

    @Test
    fun idleTapOpensTheWidgetOnlyWhenOneIsSet() {
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.TAP, v()))
        assertEquals(IslandMove.EXPAND, islandMove(IslandGesture.TAP, IslandState.View(null, null, null, false, widget = true)))
        assertEquals(IslandMove.EXPAND, islandMove(IslandGesture.SWIPE_DOWN, IslandState.View(null, null, null, false, widget = true)))
    }

    @Test
    fun expandWithTwoItemsOpensStack() {
        val s = IslandState()
        s.upsert(song)
        s.upsert(nav)
        assertEquals(IslandMove.EXPAND, islandMove(IslandGesture.TAP, s.view))
        s.expand(0, stack = true)
        assertTrue(s.view.expanded)
        assertTrue(s.view.stackOpen)
        assertEquals(listOf("n", "media"), s.view.stack.map { (it as StackCard.Live).key })
    }

    @Test
    fun expandWithAlertKeepsAlertCard() {
        val s = IslandState()
        s.upsert(song)
        s.upsert(nav)
        s.post(peek, 0)
        assertEquals(IslandMove.EXPAND, islandMove(IslandGesture.TAP, s.view))
        s.expand(0, stack = true)
        assertTrue(s.view.expanded)
        assertFalse(s.view.stackOpen)
        assertEquals("p", s.view.alert?.key)
        assertEquals(IslandMove.OPEN_ALERT, islandMove(IslandGesture.TAP, s.view))
    }

    @Test
    fun oneActivityNoWidgetsIsTodaysCard() {
        val s = IslandState()
        s.upsert(song)
        s.expand(0, stack = true)
        assertTrue(s.view.expanded)
        assertFalse(s.view.stackOpen)
        assertEquals("media", s.view.main?.key)
        assertEquals(IslandMove.OPEN_MAIN, islandMove(IslandGesture.TAP, s.view))
    }

    @Test
    fun theOpenStackHasNoSidewaysMovesAndTheBandClosesIt() {
        val open = IslandState.View(song, nav, null, true, count = 2, stackOpen = true)
        assertEquals(IslandMove.COLLAPSE, islandMove(IslandGesture.TAP, open))
        assertEquals(IslandMove.COLLAPSE, islandMove(IslandGesture.SWIPE_UP, open))
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.SWIPE_LEFT, open))
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.SWIPE_RIGHT, open))
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.NEXT_ACTIVITY, open))
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.LONG_PRESS, open))
    }

    @Test
    fun tapOnTheOpenWidgetClosesIt() {
        val open = IslandState.View(act, null, null, true, widget = true, widgetOpen = true)
        assertEquals(IslandMove.COLLAPSE, islandMove(IslandGesture.TAP, open))
        assertEquals(IslandMove.NONE, islandMove(IslandGesture.LONG_PRESS, open))
    }
}
