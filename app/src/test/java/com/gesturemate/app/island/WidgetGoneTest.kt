package com.gesturemate.app.island

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetGoneTest {

    @Test
    fun goneOnlyWhenItsAppIsUninstalled() {
        assertTrue(widgetGone(infoMissing = true, providerInstalled = false))
    }

    @Test
    fun keptWhileItsAppIsStillInstalled() {
        // An app update briefly takes the widget's info away; the choice must survive it.
        assertFalse(widgetGone(infoMissing = true, providerInstalled = true))
    }

    @Test
    fun keptWhenTheAppIsUnknown() {
        // Widgets chosen before the app was recorded.
        assertFalse(widgetGone(infoMissing = true, providerInstalled = null))
    }

    @Test
    fun keptWhileItLoads() {
        assertFalse(widgetGone(infoMissing = false, providerInstalled = false))
    }
}
