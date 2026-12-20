package com.gesturemate.app

import android.app.Activity
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** A Settings screen to try, in order: its action, and the row to highlight there (or null). */
data class SettingsTarget(val action: String, val component: String?)

/**
 * Where "turn GestureMate on" goes: the accessibility list with GestureMate's row highlighted (one tap from
 * its switch), then Settings itself. GestureMate's own page (ACCESSIBILITY_DETAILS_SETTINGS) needs
 * OPEN_ACCESSIBILITY_DETAILS_SETTINGS, which only system apps hold.
 */
fun accessibilityTargets(component: String): List<SettingsTarget> = listOf(
    SettingsTarget("android.settings.ACCESSIBILITY_SETTINGS", component),
    SettingsTarget("android.settings.SETTINGS", null),
)

/** Settings' own extras for "scroll to this row and highlight it", as its search results use. */
private const val EXTRA_HIGHLIGHT = ":settings:fragment_args_key"
private const val EXTRA_HIGHLIGHT_ARGS = ":settings:show_fragment_args"

private fun Context.intentsFor(): List<Intent> {
    val component = ComponentName(this, GestureMateService::class.java).flattenToString()
    return accessibilityTargets(component).map { t ->
        Intent(t.action).apply {
            t.component?.let {
                putExtra(EXTRA_HIGHLIGHT, it)
                putExtra(EXTRA_HIGHLIGHT_ARGS, Bundle().apply { putString(EXTRA_HIGHLIGHT, it) })
            }
            if (this@intentsFor !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }.filter { it.resolveActivity(packageManager) != null }
}

/** Opens the first accessibility screen that this phone has and that starts. False if none did. */
fun openAccessibility(context: Context): Boolean =
    context.intentsFor().any { runCatching { context.startActivity(it) }.isSuccess }

/** For notifications: the first accessibility screen this phone has (the list if none resolves). */
fun accessibilityPendingIntent(context: Context): PendingIntent {
    val intent = context.intentsFor().firstOrNull()
        ?: Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}
