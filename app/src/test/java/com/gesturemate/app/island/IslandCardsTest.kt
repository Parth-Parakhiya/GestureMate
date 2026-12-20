package com.gesturemate.app.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandCardsTest {

    private val pause = listOf(IslandAction("Pause", null) {}, IslandAction("+1:00", null) {})

    @Test fun clockCardMakesRoomForItsBigDigits() {
        val ticking = IslandContent(null, "Tea", live = LiveDetail.Clock(LiveKind.TIMER, 1_000L, true))
        val still = IslandContent(null, "Tea", live = LiveDetail.Clock(LiveKind.TIMER, null, true))
        assertTrue(cardBodyDp(ticking) >= 100)
        assertTrue(cardBodyDp(ticking) > cardBodyDp(still))
        assertTrue(cardBodyDp(ticking.copy(actions = pause)) <= MAX_CARD_BODY_DP)
    }

    @Test fun callCardMakesRoomForTheLargerPhoto() {
        val call = IslandContent(null, "Alex Kim", live = LiveDetail.Call(incoming = false, base = 1_000L), actions = pause)
        assertTrue(cardBodyDp(call) >= 96 + 56)
        assertTrue(cardBodyDp(call) <= MAX_CARD_BODY_DP)
    }

    @Test fun talkBackCanReachEveryMusicButton() {
        // Previous, play and next plus the app's own: the spoken list and the card agree.
        assertTrue(3 + MAX_CUSTOM_MEDIA_ACTIONS <= MAX_CARD_ACTIONS)
    }

    @Test fun onlyTheClosedPillSqueezesUnderAFinger() {
        assertEquals(0.96f, pressScale(held = true, compact = true), 0f)
        assertEquals(1f, pressScale(held = false, compact = true), 0f)
        assertEquals(1f, pressScale(held = true, compact = false), 0f) // a card under a slider drag stays still
    }

    @Test fun monogramIsTheNamesFirstLetter() {
        assertEquals("A", monogram("alex Kim"))
        assertEquals("É", monogram("  émile"))
        assertNull(monogram("+1 555 0100")) // a number: the person icon instead
        assertNull(monogram(null))
        assertNull(monogram(""))
    }
}
