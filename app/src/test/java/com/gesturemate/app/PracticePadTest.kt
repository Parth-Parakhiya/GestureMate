package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PracticePadTest {
    @Test fun judgeGapUsesOneAndAHalfTimesTheLimit() {
        assertEquals(PadVerdict.HIT, judgeGap(350, 350))
        assertEquals(PadVerdict.TOO_SLOW, judgeGap(351, 350))
        assertEquals(PadVerdict.TOO_SLOW, judgeGap(525, 350))
        assertEquals(PadVerdict.FIRST, judgeGap(526, 350))
        assertEquals(PadVerdict.FIRST, judgeGap(null, 350))
    }
}
