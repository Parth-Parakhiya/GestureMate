package com.gestura.app

import java.time.LocalDate

/** The local calendar day as `yyyy-MM-dd`. Compared as text, so a new local date is a new day. */
fun dayKey(date: LocalDate): String = date.toString()

/**
 * How long awake mode has held the screen-off wake lock on local day [day]. Play penalises apps
 * that hold wake locks for long, so the lock is capped at [LIMIT_MS] a day.
 */
data class AwakeBudget(val day: String, val usedMs: Long) {
    /** This budget for [today]: a fresh one if the local date changed. */
    fun on(today: String): AwakeBudget = if (day == today) this else AwakeBudget(today, 0L)

    fun plus(ms: Long): AwakeBudget = copy(usedMs = usedMs + ms)

    val exhausted: Boolean get() = usedMs >= LIMIT_MS

    val remainingMs: Long get() = (LIMIT_MS - usedMs).coerceAtLeast(0L)

    companion object {
        const val LIMIT_MS = 5_400_000L
    }
}

/** Says when the phone has been covered (proximity near) for [coverMs] without a break. */
class PocketTimer(val coverMs: Long = 10_000L) {
    private var coveredSince = -1L

    /** True once covered continuously for [coverMs]; a far reading says false and restarts. */
    fun onProximity(tMs: Long, near: Boolean): Boolean {
        if (!near) {
            coveredSince = -1L
            return false
        }
        if (coveredSince < 0) coveredSince = tMs
        return tMs - coveredSince >= coverMs
    }

    fun reset() {
        coveredSince = -1L
    }
}
