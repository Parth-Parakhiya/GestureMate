package com.gestura.app

import android.app.Activity
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/** A Settings screen to try, in order: its action, and the service it should open on (or null). */
data class SettingsTarget(val action: String, val component: String?)

/**
 * Where "turn Gestura on" goes: Gestura's own page in accessibility settings (one tap from the
 * switch), then the general list if this phone's Settings can't open that page.
 */
fun accessibilityTargets(component: String): List<SettingsTarget> = listOf(
    SettingsTarget("android.settings.ACCESSIBILITY_DETAILS_SETTINGS", component),
    SettingsTarget("android.settings.ACCESSIBILITY_SETTINGS", null),
)

private fun Context.intentsFor(): List<Intent> {
    val component = ComponentName(this, GesturaService::class.java).flattenToString()
    return accessibilityTargets(component).map { t ->
        Intent(t.action).apply {
            t.component?.let { putExtra(Intent.EXTRA_COMPONENT_NAME, it) }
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
