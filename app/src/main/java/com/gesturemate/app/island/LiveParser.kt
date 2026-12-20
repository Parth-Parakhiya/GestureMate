package com.gesturemate.app.island

/**
 * The parts of a posted notification the island reads, copied out of the
 * StatusBarNotification so the rules below stay pure and testable. Text lives only in memory
 * while the island shows it and is never logged.
 */
data class NotifSnapshot(
    val key: String,
    val pkg: String,
    val postedAt: Long,
    val whenMs: Long,
    val category: String?,
    val ongoing: Boolean,
    val groupSummary: Boolean,
    /** Channel importance (NotificationManager.IMPORTANCE_*). */
    val importance: Int,
    /** Notification.VISIBILITY_* (-1 secret, 0 private, 1 public). */
    val visibility: Int,
    val title: String?,
    val text: String?,
    val subText: String?,
    val usesChronometer: Boolean,
    val countDown: Boolean,
    val progress: Int,
    val progressMax: Int,
    val indeterminate: Boolean,
    /** Notification.CallStyle call type (0 = not a CallStyle). */
    val callType: Int,
    /** EXTRA_TEMPLATE, e.g. "android.app.Notification\$MediaStyle". */
    val template: String?,
    /** Android 16 Live Update (FLAG_PROMOTED_ONGOING). */
    val promoted: Boolean,
    val color: Int,
    /** Android 16+ getShortCriticalText(): the few words an app writes for status chips ("5 min"). */
    val shortText: String? = null,
    /** The channel's lock-screen visibility, which the user can set; [NO_OVERRIDE] when it has none. */
    val channelVisibility: Int = NO_OVERRIDE,
)

/** Notification.VISIBILITY_NO_OVERRIDE: the channel leaves lock-screen visibility to the notification. */
const val NO_OVERRIDE = -1000

/**
 * The lock-screen notification settings as (show notifications, show private content), from the
 * raw Settings.Secure values (null when missing or unreadable). Showing defaults on, as Android
 * does; private content defaults hidden, so an unknown setting never reveals a message.
 */
fun lockScreenPrivacy(showRaw: Int?, privateRaw: Int?): Pair<Boolean, Boolean> =
    (showRaw?.let { it != 0 } ?: true) to (privateRaw?.let { it != 0 } ?: false)

enum class LiveKind { CALL_INCOMING, CALL, TIMER, STOPWATCH, RECORDER, NAVIGATION, LIVE }

data class LiveItem(
    val kind: LiveKind,
    val key: String,
    val pkg: String,
    val title: String?,
    val text: String?,
    /** Wall-clock base for a ticking clock (count-up from it, or down to it), null if it doesn't tick. */
    val chronoBase: Long?,
    val countDown: Boolean,
    val progress: Float?,
    /** The app's own short form for chips, when it wrote one. */
    val short: String? = null,
)

private val RECORDERS = setOf(
    "com.google.android.apps.recorder",
    "com.google.android.soundrecorder",
    "com.samsung.android.soundrecorder",
    "com.sec.android.app.voicenote",
)
private val CLOCKS = setOf(
    "com.google.android.deskclock",
    "com.android.deskclock",
    "com.sec.android.app.clockpackage",
)
private val NAVIGATORS = setOf("com.google.android.apps.maps", "com.waze")

private const val CALL_TYPE_INCOMING = 1
private const val CALL_TYPE_SCREENING = 3

internal fun isMediaTemplate(template: String?) = template?.endsWith("MediaStyle") == true

/** What kind of live activity [n] is, or null when it isn't one. Media is left to media sessions. */
fun parseLive(n: NotifSnapshot): LiveItem? {
    if (isMediaTemplate(n.template)) return null
    val base = if (n.usesChronometer) n.whenMs else null
    fun item(kind: LiveKind, progress: Float? = null) =
        LiveItem(kind, n.key, n.pkg, n.title, n.text, base, n.usesChronometer && n.countDown, progress, n.shortText?.takeIf { it.isNotBlank() })

    if (n.callType != 0) {
        val ringing = n.callType == CALL_TYPE_INCOMING || n.callType == CALL_TYPE_SCREENING
        return item(if (ringing) LiveKind.CALL_INCOMING else LiveKind.CALL)
    }
    if (!n.ongoing) return null
    if (n.category == "call") return item(LiveKind.CALL)
    if (n.pkg in RECORDERS) return item(LiveKind.RECORDER)
    if (n.pkg in CLOCKS) {
        return item(if (n.usesChronometer && !n.countDown) LiveKind.STOPWATCH else LiveKind.TIMER)
    }
    if (n.usesChronometer && n.countDown) return item(LiveKind.TIMER)
    if (n.category == "navigation" || n.pkg in NAVIGATORS) return item(LiveKind.NAVIGATION)

    val determinate = n.progressMax > 0 && !n.indeterminate
    val fraction = if (determinate) (n.progress.toFloat() / n.progressMax).coerceIn(0f, 1f) else null
    val progressStyle = n.template?.endsWith("ProgressStyle") == true
    if (n.promoted || progressStyle || determinate) return item(LiveKind.LIVE, fraction)
    return null
}

enum class Peek { NONE, FULL, APP_ONLY }

enum class PeekMode { QUIET_ONLY, ALL }

private const val IMPORTANCE_DEFAULT = 3
private const val IMPORTANCE_HIGH = 4
private const val VISIBILITY_SECRET = -1
private const val VISIBILITY_PRIVATE = 0

/**
 * Whether a newly posted notification peeks out of the island. QUIET_ONLY skips
 * high-importance ones because the system already pops those up as heads-up.
 */
fun peekDecision(
    n: NotifSnapshot,
    mode: PeekMode,
    excluded: Set<String>,
    frontPkg: String?,
    locked: Boolean,
    ownPkg: String,
    /** The user's "notifications on the lock screen" setting. */
    showOnLock: Boolean = true,
    /** The user's "sensitive content" setting: private notifications show in full on the lock screen. */
    privateOnLock: Boolean = false,
): Peek {
    if (n.ongoing || n.groupSummary || n.pkg == ownPkg || n.pkg in excluded) return Peek.NONE
    if (isMediaTemplate(n.template) || n.category == "call" || n.callType != 0) return Peek.NONE
    if (n.title.isNullOrBlank() && n.text.isNullOrBlank()) return Peek.NONE
    if (n.importance < IMPORTANCE_DEFAULT) return Peek.NONE
    if (mode == PeekMode.QUIET_ONLY && n.importance >= IMPORTANCE_HIGH) return Peek.NONE
    if (!locked) return if (n.pkg == frontPkg) Peek.NONE else Peek.FULL
    // On the lock screen the island shows no more than the lock screen itself would.
    if (!showOnLock) return Peek.NONE
    return when (if (n.channelVisibility != NO_OVERRIDE) n.channelVisibility else n.visibility) {
        VISIBILITY_SECRET -> Peek.NONE
        VISIBILITY_PRIVATE -> if (privateOnLock) Peek.FULL else Peek.APP_ONLY
        else -> Peek.FULL
    }
}

/** The widget card is offered only with a widget bound, and never on the lock screen (it opens apps). */
fun widgetOffered(bound: Boolean, locked: Boolean): Boolean = bound && !locked

/**
 * Whether an updated notification peeks again: a new one always does; an update only when its
 * text changed and the app didn't ask to alert once (progress updates, edits).
 */
fun peekAgain(previous: String?, current: String, onlyAlertOnce: Boolean): Boolean = when {
    previous == null -> true
    previous == current -> false
    else -> !onlyAlertOnce
}
