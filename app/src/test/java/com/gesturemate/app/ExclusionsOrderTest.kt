package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ExclusionsOrderTest {
    private fun app(label: String) = InstalledApps.App("p.$label", label, isGame = false)
    private val apps = listOf(app("Bravo"), app("alpha"), app("Charlie"))
    private val excluded = setOf("p.Charlie")

    private fun labels(query: String) = excludedFirst(apps, excluded, query).map { it.label }

    @Test fun excludedAppsArePinnedToTheTop() {
        assertEquals(listOf("Charlie", "alpha", "Bravo"), labels(""))
    }

    @Test fun queryFiltersBothParts() {
        assertEquals(listOf("Charlie", "alpha"), labels("ha"))
    }

    @Test fun noMatchIsEmpty() {
        assertEquals(emptyList<String>(), labels("zzz"))
    }

    @Test fun accentsAndFullWidthLettersMatchLikeSearch() {
        assertEquals(listOf("Charlie"), labels("ＣＨＡＲ"))
        assertEquals(listOf("Café"), excludedFirst(listOf(app("Café")), emptySet(), "cafe").map { it.label })
    }
}
