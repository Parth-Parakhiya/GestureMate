package com.gesturemate.app

import android.provider.Settings
import android.view.HapticFeedbackConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PanelTilesTest {
    @Test fun wifiOpensWifiSettings() {
        assertEquals(Settings.ACTION_WIFI_SETTINGS, longPressSettings(TapAction.WIFI))
        assertEquals(Settings.ACTION_WIFI_SETTINGS, longPressSettings(TapAction.INTERNET))
    }

    @Test fun dndOpensZenSettings() {
        assertEquals("android.settings.ZEN_MODE_SETTINGS", longPressSettings(TapAction.DO_NOT_DISTURB))
    }

    @Test fun flashlightHasNone() {
        assertNull(longPressSettings(TapAction.FLASHLIGHT))
        assertNull(longPressSettings(TapAction.CAMERA))
    }

    @Test fun everyStatefulToggleIsMapped() {
        val none = setOf(TapAction.FLASHLIGHT, TapAction.KEEP_AWAKE, TapAction.MUTE_MEDIA)
        TapAction.entries.filter { (it.isToggle || it.opensControls) && it !in none }.forEach {
            assertNotNull("$it has no settings page", longPressSettings(it))
        }
    }

    @Test fun toggleHapticByApi() {
        assertEquals(HapticFeedbackConstants.TOGGLE_ON, toggleHaptic(on = true, sdk = 34))
        assertEquals(HapticFeedbackConstants.TOGGLE_OFF, toggleHaptic(on = false, sdk = 34))
        assertEquals(HapticFeedbackConstants.CLOCK_TICK, toggleHaptic(on = true, sdk = 33))
    }
}
