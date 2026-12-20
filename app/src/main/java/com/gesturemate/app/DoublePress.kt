package com.gesturemate.app

/** What a volume key press means within a run of quick presses of the same key. */
enum class PressMeaning {
    /** The first press: a normal volume step (and maybe the start of a double press). */
    FIRST,
    /** A quick second press: held back until the window shows whether a third follows. */
    HOLD_BACK,
    /** A quick third press: the run is volume after all; the held-back press steps too. */
    CATCH_UP,
    /** Any later quick press of a run that is volume: one step. */
    VOLUME,
}

/**
 * Tells a double press of a volume key from plain volume presses. Exactly two quick presses of
 * the same key run the action, once [windowMs] passes with no third; three or more quick presses
 * are all volume, as is a second press still held when the window ends. A run ends once a key
 * rests for [windowMs], or the other key is pressed.
 */
class DoublePress(private val windowMs: Long = 300) {
    private var key: Int? = null
    private var last = 0L
    private var count = 0
    private var volume = false

    fun down(key: Int, now: Long): PressMeaning {
        if (key != this.key || now - last > windowMs) {
            this.key = key
            last = now
            count = 1
            volume = false
            return PressMeaning.FIRST
        }
        last = now
        count++
        return when {
            volume -> PressMeaning.VOLUME
            count == 2 -> PressMeaning.HOLD_BACK
            else -> {
                volume = true
                PressMeaning.CATCH_UP
            }
        }
    }

    /**
     * Called once the window after a held-back press has passed. Returns true when the action
     * should run now (the run then ends); a second press still held turns the run into volume.
     */
    fun settle(now: Long, keyStillDown: Boolean): Boolean {
        if (count != 2 || volume || now - last < windowMs) return false
        if (keyStillDown) {
            volume = true
            return false
        }
        reset()
        return true
    }

    fun reset() {
        key = null
        count = 0
        volume = false
    }
}

/**
 * The streams the first press of a double press moved, with the levels to put them back to:
 * [before] and [after] map stream to level.
 */
fun streamsToRestore(before: Map<Int, Int>, after: Map<Int, Int>): Map<Int, Int> =
    before.filter { (stream, level) -> after[stream] != null && after[stream] != level }
