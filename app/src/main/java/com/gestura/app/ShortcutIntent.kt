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

object ShortcutIntent {
    /**
     * The stored [uri] as an intent that is safe to start, or null to refuse it. Never logs the intent:
     * it may hold a phone number or an address.
     */
    fun sanitize(context: Context, uri: String): Intent? {
        val intent = runCatching { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return null
        // An explicit target needs no lookup (other apps are mostly hidden from us); otherwise ask Android.
        val target = intent.component?.packageName
            ?: intent.resolveActivity(context.packageManager)?.packageName
        val facts = ShortcutFacts(intent.action, target, intent.selector != null, intent.flags)
        val verdict = shortcutVerdict(facts, context.packageName) as? ShortcutVerdict.Launch ?: return null
        intent.action = verdict.action
        intent.flags = intent.flags and verdict.clearFlags.inv()
        if (verdict.clearSelector) intent.selector = null
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
