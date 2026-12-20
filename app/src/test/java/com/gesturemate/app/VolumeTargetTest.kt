package com.gesturemate.app

import android.media.session.MediaController.PlaybackInfo
import android.media.VolumeProvider
import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeTargetTest {

    @Test
    fun castWithAdjustableVolumeIsRemote() {
        assertEquals(VolumeKind.REMOTE, volumeKind(PlaybackInfo.PLAYBACK_TYPE_REMOTE, VolumeProvider.VOLUME_CONTROL_ABSOLUTE))
        assertEquals(VolumeKind.REMOTE, volumeKind(PlaybackInfo.PLAYBACK_TYPE_REMOTE, VolumeProvider.VOLUME_CONTROL_RELATIVE))
    }

    @Test
    fun castWithFixedVolumeStaysLocal() {
        assertEquals(VolumeKind.LOCAL, volumeKind(PlaybackInfo.PLAYBACK_TYPE_REMOTE, VolumeProvider.VOLUME_CONTROL_FIXED))
    }

    @Test
    fun localOrUnknownIsLocal() {
        assertEquals(VolumeKind.LOCAL, volumeKind(PlaybackInfo.PLAYBACK_TYPE_LOCAL, VolumeProvider.VOLUME_CONTROL_ABSOLUTE))
        assertEquals(VolumeKind.LOCAL, volumeKind(null, null))
    }

    @Test
    fun aStepStaysInRange() {
        assertEquals(6, steppedIndex(5, 0, 25, up = true))
        assertEquals(25, steppedIndex(25, 0, 25, up = true))
        assertEquals(0, steppedIndex(0, 0, 25, up = false))
    }
}
