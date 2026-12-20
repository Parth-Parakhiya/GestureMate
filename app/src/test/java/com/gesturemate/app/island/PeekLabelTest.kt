package com.gesturemate.app.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeekLabelTest {

    private fun label(
        pkg: String = "com.chat",
        app: String = "Chat",
        title: String? = "Long title here",
        short: String? = null,
        messaging: Boolean = false,
        private: Boolean = false,
        locked: Boolean = false,
    ) = peekLabel(pkg, app, title, short, messaging, private, locked)

    @Test
    fun shortTextWins() {
        assertEquals("5 min", label(short = "5 min", messaging = true, title = "Sam"))
    }

    @Test
    fun messagingShowsTheSender() {
        assertEquals("Sam", label(app = "Messages", title = "Sam", messaging = true))
    }

    @Test
    fun privateOrLockedMessagingShowsTheApp() {
        assertEquals("Messages", label(app = "Messages", title = "Sam", messaging = true, private = true))
        assertEquals("Messages", label(app = "Messages", title = "Sam", messaging = true, locked = true))
    }

    @Test
    fun otherAppsShowTheirName() {
        assertEquals("Chat", label())
    }

    @Test
    fun systemCarrierUsesTheTitlesFirstWords() {
        assertEquals(
            "soundcore Liberty 5",
            label(pkg = "com.google.android.gms", app = "Google Play services", title = "Parth's soundcore Liberty 5 • Low battery"),
        )
    }

    @Test
    fun carrierWithoutTitleFallsBackToTheAppName() {
        assertEquals("Google Play services", label(pkg = "com.google.android.gms", app = "Google Play services", title = null))
        assertEquals("Google Play services", label(pkg = "com.google.android.gms", app = "Google Play services", title = "  "))
    }

    @Test
    fun shortTitleCutsAtSeparatorsAndDropsPossessives() {
        assertEquals("Pixel Buds", shortTitle("Sam’s Pixel Buds - Connected"))
        assertEquals("Download", shortTitle("Download: report.pdf"))
        assertNull(shortTitle("Alex's"))
        assertEquals("One Two Three", shortTitle("One Two Three Four"))
    }
}
