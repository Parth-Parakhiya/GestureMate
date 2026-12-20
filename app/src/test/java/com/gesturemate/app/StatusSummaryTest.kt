package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Test

class StatusSummaryTest {

    @Test
    fun upToThreeNamesShowWhole() =
        assertEquals(Summary(listOf("Double tap", "Edges"), 0), statusSummary(listOf("Double tap", "Edges")))

    @Test
    fun moreThanThreeCountsTheRest() =
        assertEquals(Summary(listOf("A", "B", "C"), 2), statusSummary(listOf("A", "B", "C", "D", "E")))

    @Test
    fun noneIsEmpty() = assertEquals(Summary(emptyList(), 0), statusSummary(emptyList()))
}
