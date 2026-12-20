package com.gesturemate.app

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.location.LocationManager
import android.media.session.MediaSessionManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.graphics.vector.ImageVector
import com.gesturemate.app.island.IslandController
import com.gesturemate.app.island.IslandListener
import com.gesturemate.app.island.isPlayingState

/** A message for the pill (or the island): what an action did. */
data class HudMessage(val icon: ImageVector, val text: String, val key: String = "hud")

/** How an action went, and what it would say about it. */
data class Ran(val outcome: Outcome, val message: HudMessage? = null)

/**
 * Runs a gesture's action. Shared by every gesture so they all behave the
 * same: every action ends in one [Outcome], and [feedback] turns it into the
 * vibration and message ([respond]), with the same rules for what may run
 * with the screen off.
 */
class ActionRunner(
    private val service: GestureMateService,
    private val torch: () -> Torch?,
    private val hud: () -> Hud?,
    private val keepAwake: () -> KeepAwake?,
    private val island: () -> IslandController?,
) {
    private val audio = service.getSystemService(AudioManager::class.java)
    private val notifications = service.getSystemService(NotificationManager::class.java)
    private val power = service.getSystemService(PowerManager::class.java)

    /** True while running a panel toggle, which plays its own toggle haptic instead. */
    private var quiet = false

    /**
     * Runs a toggle from the shortcuts panel: the panel plays Android's toggle haptic itself, so
     * the action doesn't vibrate too.
     */
    fun runQuietly(choice: ActionChoice) {
        quiet = true
        try {
            run(choice)
        } finally {
            quiet = false
        }
    }

    /**
     * @param anchor where on screen the gesture came from (opens the panel there)
     * @param onResult how it went; for a faded lock it arrives after the fade
     */
    fun run(choice: ActionChoice, anchor: PanelAnchor? = null, onResult: (Outcome) -> Unit = {}) {
        val action = choice.action
        if (choice.isNone) return onResult(Outcome.NOTHING)
        val done: (Ran) -> Unit = { ran ->
            if (BuildConfig.DEBUG) Log.d("GestureMate", "action ${choice.encode()} -> ${ran.outcome.ok} ${ran.outcome}")
            feedback(ran.outcome, ran.message, silentDone = silentDone(action))
            onResult(ran.outcome)
        }
        if (!power.isInteractive && !action.worksScreenOff) return done(Ran(Outcome.NOTHING))
        if (action == TapAction.LOCK) {
            service.lock { ok -> done(Ran(if (ok) Outcome.DONE else Outcome.NOTHING)) }
            return
        }
        if (action == TapAction.PREVIOUS_APP) {
            switchToPrevious(done)
            return
        }
        done(perform(choice, anchor))
    }

    /** The vibration and message for [outcome], by the user's Feedback choice ([respond]). */
    fun feedback(outcome: Outcome, message: HudMessage?, silentDone: Boolean = false) {
        val r = respond(outcome, Prefs.feedback(service), service.displayOn(), panelToggle = quiet, silentDone = silentDone)
        service.haptic(r.haptic)
        if (r.showMessage && message != null) {
            // "Needs access" offers the fix: tapping the pill opens the Status page.
            val onTap = if (outcome == Outcome.NEEDS_ACCESS) service::openStatus else null
            hud()?.show(message.icon, message.text, key = message.key, onTap = onTap)
        }
    }

    private fun msg(action: TapAction, text: Int, key: String = "hud", vararg args: Any) =
        HudMessage(action.icon, service.getString(text, *args), key)

    private fun done(ok: Boolean) = Ran(if (ok) Outcome.DONE else Outcome.NOTHING)

    private fun toggled(on: Boolean, message: HudMessage?) = Ran(if (on) Outcome.TURNED_ON else Outcome.TURNED_OFF, message)

    private fun perform(choice: ActionChoice, anchor: PanelAnchor?): Ran = when (choice.action) {
        TapAction.NONE, TapAction.LOCK -> Ran(Outcome.NOTHING)
        TapAction.SCREENSHOT -> global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
        TapAction.NOTIFICATIONS -> global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
        TapAction.QUICK_SETTINGS -> global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
        TapAction.RECENTS -> global(AccessibilityService.GLOBAL_ACTION_RECENTS)
        TapAction.HOME -> global(AccessibilityService.GLOBAL_ACTION_HOME)
        TapAction.BACK -> global(AccessibilityService.GLOBAL_ACTION_BACK)
        TapAction.SPLIT_SCREEN -> global(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
        TapAction.POWER_MENU -> global(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
        TapAction.SHORTCUTS_PANEL -> done(service.openPanel(anchor?.side, anchor?.y))
        TapAction.FLASHLIGHT -> flashlight()
        TapAction.CAMERA -> launch(LaunchActivity.WHAT_CAMERA)
        TapAction.ASSISTANT -> launch(LaunchActivity.WHAT_ASSISTANT)
        TapAction.OPEN_APP -> launch(LaunchActivity.WHAT_APP, choice.app)
        TapAction.APP_SHORTCUT -> appShortcut(choice.app)
        TapAction.PLAY_PAUSE -> {
            val before = playingBefore()
            mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            Ran(Outcome.DONE_HIDDEN, playPauseMessage(before)?.let { msg(TapAction.PLAY_PAUSE, it, "playback") })
        }
        TapAction.NEXT_TRACK -> {
            mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            Ran(Outcome.DONE_HIDDEN, msg(TapAction.NEXT_TRACK, R.string.hud_next_track, "track_next"))
        }
        TapAction.PREVIOUS_TRACK -> {
            mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            Ran(Outcome.DONE_HIDDEN, msg(TapAction.PREVIOUS_TRACK, R.string.hud_previous_track, "track_previous"))
        }
        TapAction.VOLUME_PANEL -> {
            // The island's volume card when it can show it; Android's volume panel otherwise.
            if (island()?.openVolumeCard() != true) {
                audio.adjustSuggestedStreamVolume(
                    AudioManager.ADJUST_SAME, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI,
                )
            }
            Ran(Outcome.DONE)
        }
        TapAction.DO_NOT_DISTURB -> toggleDnd()
        TapAction.RING_VIBRATE -> toggleRingVibrate()
        TapAction.AUTO_ROTATE -> toggleRotation()
        TapAction.MUTE_MEDIA -> toggleMuteMedia()
        TapAction.SILENT -> toggleSilent()
        TapAction.KEEP_AWAKE -> toggleKeepAwake()
        TapAction.AUTO_BRIGHTNESS -> toggleAutoBrightness()
        TapAction.BATTERY_SAVER -> openControls(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        TapAction.WIFI -> openControls(Intent(Settings.Panel.ACTION_WIFI))
        TapAction.BLUETOOTH -> openControls(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        TapAction.INTERNET -> openControls(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
        TapAction.LOCATION -> openControls(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        TapAction.BUTTON_MENU -> done(service.openBubbleMenu())
        TapAction.PREVIOUS_APP -> Ran(Outcome.NOTHING) // async: handled in run()
    }

    /**
     * Back to the app used before this one. On a verified Launcher3, Recents twice (the launcher
     * opens the previous task); otherwise, or if the launcher never answers, launch the remembered app.
     */
    private fun switchToPrevious(done: (Ran) -> Unit) {
        val previous = RecentApps.previousApp.previous
            ?.takeIf { service.packageManager.getLaunchIntentForPackage(it) != null } // still installed
        // BLOCKED is the outcome that buzzes the reject haptic and says the message (NOTHING is silent).
        val none = { Ran(Outcome.BLOCKED, msg(TapAction.PREVIOUS_APP, R.string.hud_no_previous_app)) }
        val viaLaunch = {
            if (previous == null) none() else launch(LaunchActivity.WHAT_APP, previous)
        }
        when (prevAppPlan(service.launcherVerified(), previous)) {
            PrevPlan.NOTHING -> done(none())
            PrevPlan.LAUNCH -> done(viaLaunch())
            PrevPlan.DOUBLE_RECENTS -> {
                if (!service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)) return done(viaLaunch())
                service.awaitLauncherWindow(LAUNCHER_WAIT_MS) { arrived ->
                    if (arrived) {
                        done(global(AccessibilityService.GLOBAL_ACTION_RECENTS))
                    } else {
                        service.performGlobalAction(overviewExit(hasPrevious = previous != null))
                        done(viaLaunch())
                    }
                }
            }
        }
    }

    /** On or off, for the shortcuts panel's pills; null when it has no state to show. */
    fun state(action: TapAction): Boolean? = when (action) {
        TapAction.WIFI -> runCatching { service.getSystemService(WifiManager::class.java).isWifiEnabled }.getOrNull()
        TapAction.BLUETOOTH -> runCatching {
            service.getSystemService(BluetoothManager::class.java).adapter?.isEnabled
        }.getOrNull()
        TapAction.LOCATION -> service.getSystemService(LocationManager::class.java).isLocationEnabled
        TapAction.BATTERY_SAVER -> power.isPowerSaveMode
        TapAction.INTERNET -> null
        else -> if (action.isToggle) isActive(action) else null
    }

    /** Current state of a toggle action. */
    fun isActive(action: TapAction): Boolean = when (action) {
        TapAction.FLASHLIGHT -> torch()?.isOn == true
        TapAction.DO_NOT_DISTURB -> notifications.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
        TapAction.RING_VIBRATE -> audio.ringerMode == AudioManager.RINGER_MODE_VIBRATE
        TapAction.SILENT -> audio.ringerMode == AudioManager.RINGER_MODE_SILENT
        TapAction.MUTE_MEDIA -> audio.isStreamMute(AudioManager.STREAM_MUSIC)
        TapAction.KEEP_AWAKE -> keepAwake()?.isOn == true
        TapAction.AUTO_BRIGHTNESS -> Settings.System.getInt(
            service.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0,
        ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        TapAction.AUTO_ROTATE -> Settings.System.getInt(
            service.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0,
        ) == 1
        else -> false
    }

    private fun global(action: Int): Ran = done(service.performGlobalAction(action))

    private fun flashlight(): Ran {
        val t = torch() ?: return Ran(Outcome.NOTHING)
        val autoOff = GesturePrefs.int(service, GesturePrefs.TORCH_AUTO_OFF_MIN)
        val turningOn = !t.isOn
        if (!t.toggle(GesturePrefs.int(service, GesturePrefs.TORCH_LEVEL), autoOff)) return Ran(Outcome.NOTHING)
        val note = if (turningOn && autoOff > 0) msg(TapAction.FLASHLIGHT, R.string.hud_flashlight_off_soon, "torch", autoOff) else null
        return toggled(turningOn, note)
    }

    private fun launch(what: String, packageName: String? = null): Ran {
        if (what == LaunchActivity.WHAT_APP && packageName == null) return Ran(Outcome.NOTHING)
        return done(runCatching { service.startActivity(LaunchActivity.intent(service, what, packageName)) }.isSuccess)
    }

    /** Runs the shortcut stored for [slotKey], cleaned up first; not set up on this phone says so. */
    private fun appShortcut(slotKey: String?): Ran {
        // BLOCKED buzzes the failure haptic and shows the message (NOTHING is silent).
        val missing = Ran(Outcome.BLOCKED, msg(TapAction.APP_SHORTCUT, R.string.hud_shortcut_missing))
        val stored = slotKey?.let { AppShortcuts.load(service, it) } ?: return missing
        val safe = ShortcutIntent.sanitize(service, stored.uri) ?: return missing
        val started = runCatching {
            service.startActivity(LaunchActivity.intent(service, LaunchActivity.WHAT_INTENT, uri = safe.toUri(Intent.URI_INTENT_SCHEME)))
        }.isSuccess
        // Checked before it starts, so this clicks like Open app. If it then fails to start,
        // [shortcutFailed] says so; it counts as a success only once it has opened ([shortcutOpened]).
        return if (started) Ran(Outcome.DONE) else missing
    }

    /** The launch trampoline couldn't start the shortcut: the failure haptic and message. */
    fun shortcutFailed() = feedback(Outcome.BLOCKED, msg(TapAction.APP_SHORTCUT, R.string.hud_shortcut_missing))

    /** The launch trampoline started the shortcut: now it counts as a success (see [countsAsSuccess]). */
    fun shortcutOpened() = Prefs.recordSuccess(service)

    private fun mediaKey(code: Int) {
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
    }

    /**
     * Whether the top media session plays right now, read with the island's notification access;
     * null without it (or with no session), so play/pause then says nothing.
     */
    private fun playingBefore(): Boolean? {
        if (!IslandListener.granted(service)) return null
        return runCatching {
            service.getSystemService(MediaSessionManager::class.java)
                .getActiveSessions(IslandListener.component(service))
                .firstOrNull()
                ?.let { isPlayingState(it.playbackState?.state) }
        }.getOrNull()
    }

    /** The action needs access the user hasn't granted yet: say so instead of failing silently. */
    private fun needsAccess(action: TapAction) = Ran(Outcome.NEEDS_ACCESS, msg(action, R.string.hud_needs_access))

    private fun toggleDnd(): Ran {
        if (!notifications.isNotificationPolicyAccessGranted) return needsAccess(TapAction.DO_NOT_DISTURB)
        val on = notifications.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
        notifications.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY,
        )
        return toggled(!on, msg(TapAction.DO_NOT_DISTURB, if (on) R.string.hud_dnd_off else R.string.hud_dnd_on, "dnd"))
    }

    private fun toggleRingVibrate(): Ran {
        val toVibrate = audio.ringerMode != AudioManager.RINGER_MODE_VIBRATE
        val ok = runCatching {
            audio.ringerMode = if (toVibrate) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
        }.isSuccess
        if (!ok) return needsAccess(TapAction.RING_VIBRATE) // leaving Silent needs Do Not Disturb access
        return toggled(toVibrate, msg(TapAction.RING_VIBRATE, if (toVibrate) R.string.hud_vibrate else R.string.hud_ring, "ringer"))
    }

    private fun toggleRotation(): Ran {
        if (!Settings.System.canWrite(service)) return needsAccess(TapAction.AUTO_ROTATE)
        val on = isActive(TapAction.AUTO_ROTATE)
        val ok = runCatching {
            Settings.System.putInt(service.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 0 else 1)
        }.getOrDefault(false)
        if (!ok) return Ran(Outcome.NOTHING)
        return toggled(!on, msg(TapAction.AUTO_ROTATE, if (on) R.string.hud_rotate_off else R.string.hud_rotate_on, "rotate"))
    }

    private fun toggleMuteMedia(): Ran {
        val muted = audio.isStreamMute(AudioManager.STREAM_MUSIC)
        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC, if (muted) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE, 0,
        )
        // Muting is what this toggle turns on.
        return toggled(!muted, msg(TapAction.MUTE_MEDIA, if (muted) R.string.hud_media_unmuted else R.string.hud_media_muted))
    }

    private fun toggleSilent(): Ran {
        // Android only lets apps with Do Not Disturb access switch Silent on or off.
        if (!notifications.isNotificationPolicyAccessGranted) return needsAccess(TapAction.SILENT)
        val toSilent = audio.ringerMode != AudioManager.RINGER_MODE_SILENT
        val ok = runCatching {
            audio.ringerMode = if (toSilent) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
        }.isSuccess
        if (!ok) return needsAccess(TapAction.SILENT)
        return toggled(toSilent, msg(TapAction.SILENT, if (toSilent) R.string.hud_silent else R.string.hud_ring, "ringer"))
    }

    private fun toggleKeepAwake(): Ran {
        val k = keepAwake() ?: return Ran(Outcome.NOTHING)
        val on = if (k.isOn) {
            k.turnOff()
            false
        } else {
            if (!k.turnOn()) return Ran(Outcome.NOTHING)
            true
        }
        return toggled(on, msg(TapAction.KEEP_AWAKE, if (on) R.string.hud_keep_awake_on else R.string.hud_keep_awake_off))
    }

    private fun toggleAutoBrightness(): Ran {
        if (!Settings.System.canWrite(service)) return needsAccess(TapAction.AUTO_BRIGHTNESS)
        val on = isActive(TapAction.AUTO_BRIGHTNESS)
        val ok = runCatching {
            Settings.System.putInt(
                service.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL else Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
            )
        }.getOrDefault(false)
        if (!ok) return Ran(Outcome.NOTHING)
        return toggled(
            !on,
            msg(TapAction.AUTO_BRIGHTNESS, if (on) R.string.hud_auto_brightness_off else R.string.hud_auto_brightness_on),
        )
    }

    /** Apps may not switch Wi-Fi, Bluetooth and the like: open Android's own controls instead. */
    private fun openControls(intent: Intent): Ran =
        done(runCatching { service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess)

    companion object {
        /** How long to wait for the launcher's Overview before falling back to a plain launch. */
        private const val LAUNCHER_WAIT_MS = 600L

        /** Intent for the screen where the user grants an action's special access. */
        fun accessSettings(service: android.content.Context, needs: TapAction.Needs): Intent? = when (needs) {
            TapAction.Needs.NOTHING -> null
            TapAction.Needs.DND_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            TapAction.Needs.WRITE_SETTINGS -> Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                android.net.Uri.parse("package:${service.packageName}"),
            )
        }

        fun hasAccess(context: android.content.Context, needs: TapAction.Needs): Boolean = when (needs) {
            TapAction.Needs.NOTHING -> true
            TapAction.Needs.DND_ACCESS ->
                context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
            TapAction.Needs.WRITE_SETTINGS -> Settings.System.canWrite(context)
        }
    }
}
