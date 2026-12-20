package com.gesturemate.app

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A motion gesture already on its way (the pocket check answers later) must not act once a recording runs. */
class RecordingGuardTest {
    @After fun stop() = GestureLab.stopRecording()

    @Test fun notRecordingLetsTheActionRun() {
        GestureLab.stopRecording()
        assertFalse(GestureLab.holdBackWhileRecording(Feature.CHOP))
    }

    @Test fun recordingHoldsItBackInAStepAndInThePause() {
        GestureLab.startRecording(Segment.CHOP)
        assertTrue(GestureLab.holdBackWhileRecording(Feature.CHOP))
        GestureLab.startRecording(Segment.PAUSE)
        assertTrue(GestureLab.holdBackWhileRecording(Feature.TWIST))
    }
}
