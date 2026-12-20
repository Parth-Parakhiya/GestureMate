package com.gesturemate.app

/** The quiet mode a face-down flip turned on, saved so face up can undo it even after a restart. */
enum class FlipQuiet { PRIORITY, ALARMS, VIBRATE }

/** What turning the phone face up should do. */
enum class Undo { FILTER_ALL, RINGER_NORMAL, NOTHING }

private const val FILTER_PRIORITY = 2 // NotificationManager.INTERRUPTION_FILTER_PRIORITY
private const val FILTER_ALARMS = 4 // INTERRUPTION_FILTER_ALARMS
private const val RINGER_VIBRATE = 1 // AudioManager.RINGER_MODE_VIBRATE

/**
 * Undo only what the flip [saved] set, and only while it is still set: if the user changed the
 * mode since (the interruption [filter] or [ringer] mode differs), theirs stands.
 */
fun flipUndo(saved: FlipQuiet?, filter: Int, ringer: Int): Undo = when (saved) {
    FlipQuiet.PRIORITY -> if (filter == FILTER_PRIORITY) Undo.FILTER_ALL else Undo.NOTHING
    FlipQuiet.ALARMS -> if (filter == FILTER_ALARMS) Undo.FILTER_ALL else Undo.NOTHING
    FlipQuiet.VIBRATE -> if (ringer == RINGER_VIBRATE) Undo.RINGER_NORMAL else Undo.NOTHING
    null -> Undo.NOTHING
}

/**
 * Adaptive brightness comes back once the screen turns off if the brightness slide turned it off
 * ([weTurnedItOff]) and it is still manual ([modeNow] 0); a user who switched it back meanwhile keeps theirs.
 */
fun restoreAdaptive(weTurnedItOff: Boolean, modeNow: Int): Boolean = weTurnedItOff && modeNow == 0
