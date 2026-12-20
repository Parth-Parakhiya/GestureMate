package com.gesturemate.app.island

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeCardTest {

    @Test fun levelShowsWhenClosedOrOnTheVolumeCard() {
        assertTrue(volumeLevelShowable(expanded = false, alertKey = null))
        assertTrue(volumeLevelShowable(expanded = true, alertKey = VOLUME_KEY))
        assertFalse(volumeLevelShowable(expanded = true, alertKey = null)) // another card: Android's panel
        assertFalse(volumeLevelShowable(expanded = true, alertKey = "peek:x"))
    }

    @Test fun volumeActionUsesTheIslandWhenItCan() {
        assertTrue(volumeActionOpensIslandCard(islandReady = true))
        assertFalse(volumeActionOpensIslandCard(islandReady = false)) // Android's volume panel
    }

    @Test fun ringerCycles() {
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, nextRinger(AudioManager.RINGER_MODE_NORMAL))
        assertEquals(AudioManager.RINGER_MODE_SILENT, nextRinger(AudioManager.RINGER_MODE_VIBRATE))
        assertEquals(AudioManager.RINGER_MODE_NORMAL, nextRinger(AudioManager.RINGER_MODE_SILENT))
    }

    @Test fun ringerChangeRefreshesAnOpenCardEvenWithItsAlertOff() {
        assertEquals(RingerReaction.REFRESH_CARD, ringerReaction(cardOpen = true, alertOn = true))
        assertEquals(RingerReaction.REFRESH_CARD, ringerReaction(cardOpen = true, alertOn = false))
        assertEquals(RingerReaction.ALERT, ringerReaction(cardOpen = false, alertOn = true))
        assertEquals(RingerReaction.NONE, ringerReaction(cardOpen = false, alertOn = false))
    }

    @Test fun onlyMediaVolumeChangesMoveTheMusicCard() {
        assertTrue(isMediaStream(AudioManager.STREAM_MUSIC))
        assertFalse(isMediaStream(AudioManager.STREAM_RING))
        assertFalse(isMediaStream(-1))
    }

    @Test fun everyStreamHasItsOwnName() {
        assertEquals(StreamKind.entries.size, StreamKind.entries.map(::streamLabel).toSet().size)
    }

    @Test fun volumeCardIsTallerWithItsSliders() {
        val level = LiveDetail.Volume(0.5f, {})
        val card = LiveDetail.Volume(
            0.5f, {},
            streams = listOf(StreamLevel(StreamKind.MEDIA, 0.5f) {}, StreamLevel(StreamKind.RING, 0.3f) {}, StreamLevel(StreamKind.ALARM, 0.8f) {}),
            ringer = Ringer(AudioManager.RINGER_MODE_NORMAL) {},
        )
        assertTrue(cardBodyDp(IslandContent(null, "v", live = card)) > cardBodyDp(IslandContent(null, "v", live = level)))
        assertTrue(cardBodyDp(IslandContent(null, "v", live = card)) <= MAX_CARD_BODY_DP)
    }
}
