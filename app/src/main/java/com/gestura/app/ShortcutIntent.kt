package com.gestura.app

import android.content.Context
import android.content.Intent

/** What the sanitiser needs to know about an app shortcut's intent. */
data class ShortcutFacts(val action: String?, val targetPkg: String?, val hasSelector: Boolean, val flags: Int)

sealed interface ShortcutVerdict {
    /** Never launched. */
    data object Reject : ShortcutVerdict

    /** Launched with [action], after clearing the [clearFlags] bits (and the selector when [clearSelector]). */
    data class Launch(val action: String?, val clearFlags: Int, val clearSelector: Boolean) : ShortcutVerdict
}

private const val ACTION_CALL = "android.intent.action.CALL"
private const val ACTION_DIAL = "android.intent.action.DIAL"

/** Uri permission grants: an app's shortcut must not hand out access to its data. */
private const val GRANT_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

/**
 * Whether a stored shortcut intent may run, and what to strip first. Rejects one that points at Gestura
 * itself or at nothing; turns a direct call into the dialer (the user presses the call button); clears
 * the flags that grant access to data, and any selector.
 */
fun shortcutVerdict(f: ShortcutFacts, ownPackage: String): ShortcutVerdict {
    if (f.targetPkg == null || f.targetPkg == ownPackage) return ShortcutVerdict.Reject
    return ShortcutVerdict.Launch(
        action = if (f.action == ACTION_CALL) ACTION_DIAL else f.action,
        clearFlags = f.flags and GRANT_FLAGS,
        clearSelector = f.hasSelector,
    )
}

/** The only launch flags a shortcut keeps: a normal launch, nothing that grants access or changes tasks oddly. */
private const val KEPT_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP

fun allowedLaunchFlags(flags: Int): Int = flags and KEPT_FLAGS

/**
 * Whether a target activity may be started on the shortcut's say-so. One that isn't exported, or that
 * demands a permission, would run under Gestura's identity and access instead of the creating app's.
 */
fun targetAllowed(exported: Boolean, permission: String?): Boolean = exported && permission == null

object ShortcutIntent {
    /**
     * The stored [uri] as an intent that is safe to start, or null to refuse it. Never logs the intent:
     * it may hold a phone number or an address.
     */
    fun sanitize(context: Context, uri: String): Intent? {
        val intent = runCatching { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return null
        // Clean first, then judge the intent that will really run (a selector or a call must not hide anything).
        val before = ShortcutFacts(intent.action, null, intent.selector != null, intent.flags)
        val clean = shortcutVerdict(before.copy(targetPkg = "-"), context.packageName) as ShortcutVerdict.Launch
        if (clean.clearSelector) intent.selector = null
        if (clean.action != intent.action) {
            intent.action = clean.action
            intent.component = null // the dialer, not whatever the call was aimed at
        }
        intent.flags = allowedLaunchFlags(intent.flags and clean.clearFlags.inv()) or Intent.FLAG_ACTIVITY_NEW_TASK
        val pm = context.packageManager
        val info = runCatching {
            intent.component?.let { pm.getActivityInfo(it, 0) } ?: pm.resolveActivity(intent, 0)?.activityInfo
        }.getOrNull() ?: return null // gone, disabled or never there
        if (!targetAllowed(info.exported, info.permission)) return null
        val facts = ShortcutFacts(intent.action, info.packageName, intent.selector != null, intent.flags)
        return if (shortcutVerdict(facts, context.packageName) is ShortcutVerdict.Launch) intent else null
    }
}
