package com.gestura.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AccessibilityLinksTest {
    @Test fun ownPageFirstThenTheList() {
        val component = "com.gestura.app/com.gestura.app.GesturaService"
        assertEquals(
            listOf(
                SettingsTarget("android.settings.ACCESSIBILITY_DETAILS_SETTINGS", component),
                SettingsTarget("android.settings.ACCESSIBILITY_SETTINGS", null),
            ),
            accessibilityTargets(component),
        )
    }
}
