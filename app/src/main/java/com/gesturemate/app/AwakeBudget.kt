package com.gesturemate.app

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
        /** While the lock is held, its time is counted and stored this often. */
        const val PERSIST_MS = 300_000L
    }
}

/** One count of awake mode's lock: the [budget] to store, [release] the lock now, the next count in [nextCountMs]. */
data class AwakeCount(val budget: AwakeBudget, val release: Boolean, val nextCountMs: Long)

/**
 * Adds the lock's time from [sinceMs] to [nowMs] (elapsedRealtime) to [stored], counted on local
 * day [today]. The next count comes after [AwakeBudget.PERSIST_MS], or sooner if the budget runs
 * out first, so the lock goes when it does.
 */
fun countAwake(stored: AwakeBudget, today: String, sinceMs: Long, nowMs: Long): AwakeCount {
    val b = stored.on(today).plus((nowMs - sinceMs).coerceAtLeast(0L))
    return AwakeCount(b, b.exhausted, minOf(AwakeBudget.PERSIST_MS, b.remainingMs))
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

    /** How long until [onProximity] would say true, if still covered: [coverMs] when not covered now. */
    fun dueInMs(tMs: Long): Long =
        if (coveredSince < 0) coverMs else (coverMs - (tMs - coveredSince)).coerceAtLeast(0L)

    fun reset() {
        coveredSince = -1L
    }
}

/**
 * Awake mode's pocket watch on a wake-up proximity sensor, kept pure: [MotionHub] feeds it and
 * schedules. [begin] each time the watch starts or stops; then [onReading] for each reading,
 * [onWaitOver] when no first reading came in time, and [onCheck] when a re-check at
 * [recheckInMs] runs (proximity reports only on a change). Each says whether [pocketed] changed,
 * that is, whether awake mode must decide again.
 */
class PocketWatch(coverMs: Long = 10_000L) {
    private val timer = PocketTimer(coverMs)
    private var near: Boolean? = null
    private var waitOver = false
    private var covered = false

    /** Before the first reading (and before the fallback): no lock is taken yet. */
    val waiting: Boolean get() = near == null && !waitOver

    /** Treat the phone as in a pocket: no awake lock. */
    val pocketed: Boolean get() = if (near == null) !waitOver else covered

    fun begin() {
        near = null
        waitOver = false
        covered = false
        timer.reset()
    }

    fun onReading(tMs: Long, near: Boolean): Boolean {
        val before = pocketed
        // Already covered at the first reading: in a pocket as the screen went off.
        val first = waiting
        this.near = near
        covered = timer.onProximity(tMs, near) || (near && (first || covered))
        return pocketed != before
    }

    /** No first reading came: go on as if uncovered. */
    fun onWaitOver(): Boolean {
        if (!waiting) return false
        waitOver = true
        return true
    }

    fun onCheck(tMs: Long): Boolean {
        if (near != true || covered || !timer.onProximity(tMs, true)) return false
        covered = true
        return true
    }

    /** When to call [onCheck], or null when no check is due (not covered, or pocketed already). */
    fun recheckInMs(tMs: Long): Long? = if (near == true && !covered) timer.dueInMs(tMs) else null
}
