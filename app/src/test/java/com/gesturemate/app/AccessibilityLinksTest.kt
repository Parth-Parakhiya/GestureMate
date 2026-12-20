package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AccessibilityLinksTest {
    // GestureMate's own details page needs a system-only permission (OPEN_ACCESSIBILITY_DETAILS_SETTINGS),
    // so: the accessibility list with GestureMate's row highlighted, then Settings itself.
    @Test fun listWithGestureMateHighlightedThenSettings() {
        val component = "com.gesturemate.app/com.gesturemate.app.GestureMateService"
        assertEquals(
            listOf(
                SettingsTarget("android.settings.ACCESSIBILITY_SETTINGS", component),
                SettingsTarget("android.settings.SETTINGS", null),
            ),
            accessibilityTargets(component),
        )
    }
}
