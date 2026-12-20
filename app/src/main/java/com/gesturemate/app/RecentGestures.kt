package com.gesturemate.app

import android.content.Context
import java.time.Instant
import java.time.ZoneId

/**
 * Why a detected gesture didn't run its action. [UNAVAILABLE]: the action itself couldn't run
 * (no previous app, an app shortcut that can't start).
 */
enum class Block { POCKET, TOO_SOON, CALL, LOCK_SCREEN, NEEDS_ACCESS, UNAVAILABLE }

/** What Recent gestures shows as having stopped a gesture whose action ended with [outcome]; null: it ran. */
fun recentBlock(outcome: Outcome): Block? = when (outcome) {
    Outcome.NEEDS_ACCESS -> Block.NEEDS_ACCESS
    Outcome.BLOCKED -> Block.UNAVAILABLE
    else -> null
}

/** Whether a gesture's run goes in Recent gestures: not when nothing happened, nor the button's menu opening. */
fun recordsRecent(action: TapAction, outcome: Outcome): Boolean =
    outcome != Outcome.NOTHING && action != TapAction.BUTTON_MENU

/**
 * Whether a gesture's run counts toward the rating prompt now. An app shortcut is only handed to
 * [LaunchActivity] here; it counts once it has really opened there.
 */
fun countsAsSuccess(action: TapAction, outcome: Outcome): Boolean = outcome.ok && action != TapAction.APP_SHORTCUT

/** Which calendar day a gesture was on, compared with now. */
enum class DayLabel { TODAY, YESTERDAY, OLDER }

fun dayLabel(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): DayLabel {
    val days = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay() -
        Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
    return when {
        days <= 0 -> DayLabel.TODAY
        days == 1L -> DayLabel.YESTERDAY
        else -> DayLabel.OLDER
    }
}

/**
 * One detected gesture: when, which, what it was set to run, and what stopped it (null: it ran).
 * Nothing else: no notification text, screen content or typing. [at] is wall-clock time.
 */
data class RecentEvent(val at: Long, val feature: Feature, val choice: ActionChoice, val block: Block?)

/**
 * The last gestures, for spotting accidental triggers on the Status page. Kept only on this phone
 * (the "gesturemate_recent" file isn't in data_extraction_rules.xml), for 24 hours, at most [MAX].
 */
object RecentGestures {
    const val FILE = "gesturemate_recent"
    private const val KEY = "events"
    const val MAX = 30
    const val KEEP_MS = 24 * 3_600_000L

    fun fresh(list: List<RecentEvent>, now: Long): List<RecentEvent> = list.filter { now - it.at <= KEEP_MS }

    fun added(list: List<RecentEvent>, e: RecentEvent, now: Long): List<RecentEvent> = fresh(list + e, now).takeLast(MAX)

    fun encode(list: List<RecentEvent>): String =
        list.joinToString("\n") { "${it.at}|${it.feature.name}|${it.choice.encode()}|${it.block?.name.orEmpty()}" }

    /** Lines from another build or a torn write are skipped, never a crash. */
    fun decode(s: String?): List<RecentEvent> = s.orEmpty().lines().mapNotNull { line ->
        val f = line.split('|')
        if (f.size != 4) return@mapNotNull null
        val at = f[0].toLongOrNull() ?: return@mapNotNull null
        val feature = Feature.entries.firstOrNull { it.name == f[1] } ?: return@mapNotNull null
        val choice = ActionChoice.decode(f[2], ActionChoice.NONE).takeUnless { it.isNone } ?: return@mapNotNull null
        val block = if (f[3].isEmpty()) null else Block.entries.firstOrNull { it.name == f[3] } ?: return@mapNotNull null
        RecentEvent(at, feature, choice, block)
    }

    private fun file(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun read(context: Context): List<RecentEvent> = fresh(decode(file(context).getString(KEY, null)), System.currentTimeMillis())

    fun record(context: Context, e: RecentEvent) {
        val list = added(decode(file(context).getString(KEY, null)), e, System.currentTimeMillis())
        file(context).edit().putString(KEY, encode(list)).apply()
    }

    fun clear(context: Context) {
        file(context).edit().remove(KEY).apply()
    }
}
