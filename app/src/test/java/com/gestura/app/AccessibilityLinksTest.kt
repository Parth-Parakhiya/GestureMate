package com.gestura.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AccessibilityLinksTest {
    // Gestura's own details page needs a system-only permission (OPEN_ACCESSIBILITY_DETAILS_SETTINGS),
    // so: the accessibility list with Gestura's row highlighted, then Settings itself.
    @Test fun listWithGesturaHighlightedThenSettings() {
        val component = "com.gestura.app/com.gestura.app.GesturaService"
        assertEquals(
            listOf(
                SettingsTarget("android.settings.ACCESSIBILITY_SETTINGS", component),
                SettingsTarget("android.settings.SETTINGS", null),
            ),
            accessibilityTargets(component),
        )
    }
}
