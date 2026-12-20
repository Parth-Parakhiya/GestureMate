package com.gesturemate.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.gesturemate.app.island.IslandListener

/** One thing GestureMate depends on, as a row of the Status page. */
enum class Check { ACCESSIBILITY, NOTIFICATIONS, NOTIFICATION_ACCESS, DND_ACCESS, WRITE_SETTINGS, BATTERY }

/** What the user's settings use: the actions they chose, and the features with needs of their own. */
data class Uses(
    val actions: Set<TapAction>,
    /** The island's live activities, peeks or reply, which read notifications. */
    val listenerFeature: Boolean,
    /** Flip to silence with a Do Not Disturb mode. */
    val flip: Boolean,
    val brightnessSlide: Boolean,
    /** "Tell me if GestureMate stops": the only thing the notification permission is for. */
    val reminder: Boolean = true,
)

data class Granted(
    val accessibility: Boolean,
    val notifications: Boolean,
    val listener: Boolean,
    val dnd: Boolean,
    val write: Boolean,
    val notRestricted: Boolean,
)

/**
 * The actions of these slots, plus the shortcuts panel's when a slot opens it: a "Needs access"
 * from any path then always has its row.
 */
fun chosenActions(slotChoices: List<ActionChoice>, panelItems: List<PanelItem>): Set<TapAction> {
    val actions = slotChoices.map { it.action }.filter { it != TapAction.NONE }.toSet()
    if (TapAction.SHORTCUTS_PANEL !in actions) return actions
    return actions + panelItems.filterIsInstance<PanelItem.Action>().map { it.action }
}

/**
 * The rows to show: the ones everything needs, and the others only when a feature in use needs
 * them, so nothing nags about unused features. Always in [Check] order.
 */
fun checksShown(uses: Uses): List<Check> = Check.entries.filter { check ->
    when (check) {
        Check.ACCESSIBILITY, Check.BATTERY -> true
        Check.NOTIFICATIONS -> uses.reminder
        Check.NOTIFICATION_ACCESS -> uses.listenerFeature
        // Leaving Silent for Ring needs Do Not Disturb access too.
        Check.DND_ACCESS -> uses.flip || TapAction.RING_VIBRATE in uses.actions ||
            uses.actions.any { it.needs == TapAction.Needs.DND_ACCESS }
        // Keep screen on is a window flag, not a system setting: it needs nothing.
        Check.WRITE_SETTINGS -> uses.brightnessSlide || uses.actions.any { it.needs == TapAction.Needs.WRITE_SETTINGS }
    }
}

fun problems(shown: List<Check>, granted: Granted): List<Check> = shown.filter { check ->
    !when (check) {
        Check.ACCESSIBILITY -> granted.accessibility
        Check.NOTIFICATIONS -> granted.notifications
        Check.NOTIFICATION_ACCESS -> granted.listener
        Check.DND_ACCESS -> granted.dnd
        Check.WRITE_SETTINGS -> granted.write
        Check.BATTERY -> granted.notRestricted
    }
}

/** "N things need attention" on Home. GestureMate being off has its own card, so it isn't counted. */
fun attentionCount(problems: List<Check>): Int = problems.count { it != Check.ACCESSIBILITY }

object StatusChecks {

    private fun on(context: Context, feature: Feature): Boolean = when {
        feature == Feature.DOUBLE_TAP -> Prefs.doubleTapOn(context)
        feature.hasSwitch -> GesturePrefs.on(context, feature.onKey)
        else -> false
    }

    private val LISTENER_KEYS = listOf(
        GesturePrefs.ISLAND_LIVE_MEDIA, GesturePrefs.ISLAND_LIVE_CALLS, GesturePrefs.ISLAND_LIVE_TIMERS,
        GesturePrefs.ISLAND_LIVE_NAV, GesturePrefs.ISLAND_LIVE_UPDATES, GesturePrefs.ISLAND_LIVE_TORCH,
        GesturePrefs.ISLAND_PEEKS, GesturePrefs.ISLAND_REPLY,
    )

    /** The slots of the features that are on, with their chosen actions. */
    fun slotChoices(context: Context): List<ActionChoice> = Feature.entries
        .filter { on(context, it) }
        .flatMap { GesturePrefs.slotsOf(it) }
        .map { GesturePrefs.action(context, it) }

    fun uses(context: Context): Uses = Uses(
        actions = chosenActions(slotChoices(context), GesturePrefs.panelItems(context)),
        listenerFeature = GesturePrefs.on(context, GesturePrefs.ISLAND_ON) && LISTENER_KEYS.any { GesturePrefs.on(context, it) },
        flip = on(context, Feature.FLIP) && GesturePrefs.flipMode(context) != FlipMode.VIBRATE,
        brightnessSlide = on(context, Feature.BRIGHTNESS),
        reminder = Prefs.remind(context),
    )

    fun granted(context: Context, status: AppStatus): Granted = Granted(
        accessibility = status.serviceOn && !status.serviceStopped,
        notifications = status.notifications,
        listener = status.islandListener,
        dnd = status.dndAccess,
        write = status.writeSettings,
        notRestricted = !status.backgroundRestricted,
    )

    /** The rows needing attention right now. */
    fun problems(context: Context, status: AppStatus): List<Check> = problems(checksShown(uses(context)), granted(context, status))

    fun backgroundRestricted(context: Context): Boolean =
        context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true

    /** The Settings screen that fixes [check]; null for the accessibility service (Home's own buttons). */
    fun fixIntent(context: Context, check: Check): Intent? = when (check) {
        Check.ACCESSIBILITY -> null
        Check.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        Check.NOTIFICATION_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, IslandListener.component(context).flattenToString())
        Check.DND_ACCESS -> ActionRunner.accessSettings(context, TapAction.Needs.DND_ACCESS)
        Check.WRITE_SETTINGS -> ActionRunner.accessSettings(context, TapAction.Needs.WRITE_SETTINGS)
        // The app's own page, where Battery is one tap away. Not "ignore battery optimizations":
        // an accessibility service doesn't need it, and Play restricts asking for it.
        Check.BATTERY -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    }

    /** Opens the fix for [check]; the notification access list if its detail page is missing. */
    fun openFix(context: Context, check: Check) {
        val intent = fixIntent(context, check) ?: return
        runCatching { context.startActivity(intent) }.onFailure {
            if (check == Check.NOTIFICATION_ACCESS) {
                runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            }
        }
    }
}
