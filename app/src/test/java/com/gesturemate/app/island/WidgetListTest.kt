package com.gesturemate.app.island

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetListTest {
    private val a = WidgetRef(12, "com.a"); private val b = WidgetRef(15, "com.b")
    @Test fun roundTrip() = assertEquals(listOf(a, b), WidgetList.parse(WidgetList.encode(listOf(a, b))))
    @Test fun parseSkipsMalformed() = assertEquals(listOf(a), WidgetList.parse("12:com.a,x:y,,7"))
    @Test fun addIgnoredAtMax() {
        val four = (1..4).map { WidgetRef(it, "p$it") }
        assertEquals(four, WidgetList.add(four, WidgetRef(9, "p9")))
    }
    @Test fun addIgnoresDuplicateId() = assertEquals(listOf(a), WidgetList.add(listOf(a), a))
    @Test fun removeDropsId() = assertEquals(listOf(b), WidgetList.remove(listOf(a, b), 12))
    @Test fun moveClamps() {
        assertEquals(listOf(b, a), WidgetList.move(listOf(a, b), 15, -1))
        assertEquals(listOf(a, b), WidgetList.move(listOf(a, b), 12, -1))
    }
    @Test fun migrateOldSingleWidget() {
        assertEquals(listOf(a), WidgetList.migrate(null, 12, "com.a"))
        assertEquals(listOf(b), WidgetList.migrate("15:com.b", 12, "com.a"))  // list wins
        assertEquals(emptyList<WidgetRef>(), WidgetList.migrate(null, 0, null))
        assertEquals(emptyList<WidgetRef>(), WidgetList.migrate(null, -1, null))
    }
}
