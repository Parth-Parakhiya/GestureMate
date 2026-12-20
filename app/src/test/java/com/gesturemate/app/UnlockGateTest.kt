package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Test

class UnlockGateTest {

    private var locked = false
    private var asked = 0
    private val ran = mutableListOf<String>()
    private val gate = UnlockGate({ locked }) { asked++ }

    @Test
    fun unlockedRunsAtOnce() {
        gate.run { ran += "a" }
        assertEquals(listOf("a"), ran)
        assertEquals(0, asked)
    }

    @Test
    fun lockedAsksAndRunsAfterUnlock() {
        locked = true
        gate.run { ran += "a" }
        assertEquals(1, asked)
        assertEquals(emptyList<String>(), ran)
        gate.unlocked()
        assertEquals(listOf("a"), ran)
        gate.unlocked()
        assertEquals(listOf("a"), ran)
    }

    @Test
    fun aCancelledUnlockNeverRunsTheActionLater() {
        locked = true
        gate.run { ran += "a" }
        gate.cancelled()
        gate.unlocked()
        assertEquals(emptyList<String>(), ran)
    }

    @Test
    fun aNewActionReplacesAWaitingOne() {
        locked = true
        gate.run { ran += "a" }
        gate.run { ran += "b" }
        gate.unlocked()
        assertEquals(listOf("b"), ran)
    }
}
