package com.gesturemate.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.RemoteInput
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Info
import com.gesturemate.app.island.IslandActivity
import com.gesturemate.app.island.IslandAlert
import com.gesturemate.app.island.IslandContent
import com.gesturemate.app.island.IslandController
import com.gesturemate.app.island.IslandGesture
import com.gesturemate.app.island.IslandPriority
import com.gesturemate.app.island.LiveDetail
import java.time.LocalDate

/**
 * Debug builds only: lets on-device tests change settings from the PC.
 *
 *   adb shell am broadcast -n com.gesturemate.app/.DebugPrefsReceiver \
 *       --es key triple_action --es value FLASHLIGHT
 *
 * Booleans/ints: pass --ez / --ei instead of the second --es.
 * Key debug_awake_ok (--ez value true|false) grants or takes back awake mode's consent for chop and twist.
 * Key debug_awake_budget_ms (--ei value <ms>) sets how long awake mode's lock has been held today; no value forgets it.
 *
 * Island hooks (no key needed), acting on the running service's island:
 *   --es island_alert "text"            post a test alert
 *   --ez island_charging true|false     add/remove a fake charging activity at 57%
 *   --es island_gesture TAP|LONG_PRESS|SWIPE_UP|…   act as if the island was touched
 *   --ez island_timer true|false        post/remove an ongoing 5-minute count-down notification
 *   --ez island_media true|false        start/stop a fake playing media session ("Test song");
 *       add --ez island_media_remote true for one that plays remotely with its own volume (like Cast),
 *       --es island_media_title "..." / --es island_media_artist "..." to name it (default "Test song" / "GestureMate")
 *   --es island_reply_peek "text"       a notification peek with a real Reply action; what arrives is logged (length only)
 *   --es island_peek "title|text"       a notification peek built the way a posted one's is
 *   --es island_widget pkg/cls          add that widget to the island (up to 4; run `appwidget grantbind --package com.gesturemate.app` first)
 *   --es debug_shortcut "intent:#Intent;...;end" --es slot bubble_double_action   store an app shortcut for that slot
 *   --ez dnd_off true                   end Do Not Disturb, including GestureMate's own rule
 *   --es open_settings DOUBLE_TAP|…     open that gesture's page the way the panel's Edit button does
 */
class DebugPrefsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        appContext = context.applicationContext
        intent.getStringExtra("open_settings")?.let { name ->
            val f = Feature.entries.firstOrNull { it.name == name }
            val service = GestureMateService.instance
            if (f != null) service?.openSettings(f)
            Log.d("GestureMate", "debug open settings $name (service ${service != null})")
            return
        }
        if (intent.action == ACTION_BUTTON) {
            // A debug notification's button; a call's ends the call.
            val which = intent.getStringExtra("button").orEmpty()
            if (which.startsWith("call")) context.getSystemService(NotificationManager::class.java).cancel(CALL_ID)
            Log.d("GestureMate", "debug button $which")
            return
        }
        if (intent.action == ACTION_NAV_EXIT) {
            context.getSystemService(NotificationManager::class.java).cancel(NAV_ID)
            Log.d("GestureMate", "debug nav exit")
            return
        }
        if (intent.action == ACTION_OPENED) {
            Log.d("GestureMate", "debug peek opened")
            return
        }
        if (intent.action == ACTION_REPLY) {
            // What a messaging app would get from the island's reply box. Logs the length only.
            val typed = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REPLY_KEY)
            val source = RemoteInput.getResultsSource(intent)
            Log.d("GestureMate", "debug reply received: ${typed?.length ?: -1} chars, source $source")
            return
        }
        if (intent.getBooleanExtra("dnd_off", false)) {
            // GestureMate's Do Not Disturb is its own rule (Android 15+), which "cmd notification
            // set_dnd off" doesn't end and writing zen_mode only hides: end it the way GestureMate does.
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.isNotificationPolicyAccessGranted) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            Log.d("GestureMate", "debug dnd off")
            return
        }
        intent.getStringExtra("debug_shortcut")?.let { uri ->
            // Stores an app shortcut's intent for a slot, as the picker would: --es slot bubble_double_action
            val slot = intent.getStringExtra("slot") ?: return
            AppShortcuts.store(context, slot, AppShortcuts.Stored("Debug shortcut", uri, null))
            Log.d("GestureMate", "debug shortcut stored for $slot")
            return
        }
        if (island(intent)) return
        val key = intent.getStringExtra("key") ?: return
        if (key == DEBUG_AWAKE_OK) {
            // Awake mode's consent for both chop and twist, as if the user had agreed in both dialogs.
            // --ez value true grants it; false, or no value, takes it back.
            val grant = intent.getBooleanExtra("value", false)
            Prefs.setAwakeConsent(context, if (grant) setOf(Feature.CHOP.name, Feature.TWIST.name) else emptySet())
            Log.d("GestureMate", "debug pref ${Prefs.KEY_MOTION_AWAKE_OK}=$grant")
            return
        }
        if (key == DEBUG_AWAKE_BUDGET_MS) {
            // Today's awake-mode budget, as if the lock had been held that long today. Read at the next
            // screen event, or at the next count while the lock is held.
            @Suppress("DEPRECATION") // --ei or --el: untyped, as below
            val ms = (intent.extras?.get("value") as? Number)?.toLong()
            if (ms == null) {
                Prefs.device(context).edit().remove(Prefs.KEY_AWAKE_BUDGET_DAY).remove(Prefs.KEY_AWAKE_BUDGET_MS).apply()
            } else {
                Prefs.setAwakeBudget(context, AwakeBudget(dayKey(LocalDate.now()), ms))
            }
            Log.d("GestureMate", "debug pref awake budget ${ms ?: "forgotten"}")
            return
        }
        if (key == "debug_widget_remove") {
            // --es key debug_widget_remove --ei value <id>: takes that widget out of the island.
            val id = intent.getIntExtra("value", -1)
            IslandWidgetSetup.remove(context, id)
            Log.d("GestureMate", "debug island widget removed")
            return
        }
        val file = if (Prefs.isStateKey(key)) Prefs.state(context) else Prefs.forKey(context, key)
        val edit = file.edit()
        // The test sends --es / --ez / --ei, so the type isn't known up front;
        // untyped Bundle.get is the only way to read it. Debug builds only.
        @Suppress("DEPRECATION")
        val value = intent.extras?.get("value")
        when (value) {
            is String -> edit.putString(key, value)
            is Boolean -> edit.putBoolean(key, value)
            is Int -> edit.putInt(key, value)
            null -> edit.remove(key)
            else -> return
        }
        edit.commit()
        Log.d("GestureMate", "debug pref $key=$value")
    }

    private fun island(intent: Intent): Boolean {
        val c = IslandController.current
        val now = SystemClock.uptimeMillis()
        intent.getStringExtra("island_alert")?.let { text ->
            c?.post(IslandAlert("debug", IslandContent(Icons.Rounded.Info, text), 3000))
            Log.d("GestureMate", "debug island alert (controller=${c != null})")
            return true
        }
        intent.getStringExtra("island_peek")?.let { both ->
            val title = both.substringBefore('|')
            val n = Notification.Builder(context(), "debug_island")
                .setSmallIcon(android.R.drawable.sym_action_chat)
                .setContentTitle(title)
                .setContentText(both.substringAfter('|', ""))
                .build()
            c?.let { it.post(it.debugPeek(n, "debug-peek")) }
            Log.d("GestureMate", "debug island peek (controller=${c != null})")
            return true
        }
        intent.getStringExtra("island_reply_peek")?.let { text ->
            // A real reply action, as a messaging app posts it: typed text comes back to this receiver.
            val ctx = context()
            val target = Intent(ctx, DebugPrefsReceiver::class.java).setAction(ACTION_REPLY)
            val pi = PendingIntent.getBroadcast(ctx, 7, target, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val reply = Notification.Action.Builder(null, "Reply", pi)
                .addRemoteInput(RemoteInput.Builder(REPLY_KEY).setLabel("Reply").build())
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                .build()
            val n = Notification.Builder(ctx, "debug_island")
                .setSmallIcon(android.R.drawable.sym_action_chat)
                .setContentTitle(text)
                .setContentText("Can you reply?")
                .addAction(reply)
                .setContentIntent(
                    PendingIntent.getBroadcast(
                        ctx, 8, Intent(ctx, DebugPrefsReceiver::class.java).setAction(ACTION_OPENED), PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
                .build()
            c?.let { it.post(it.debugPeek(n, "debug-reply")) }
            Log.d("GestureMate", "debug island reply peek (controller=${c != null})")
            return true
        }
        if (intent.hasExtra("island_charging")) {
            if (intent.getBooleanExtra("island_charging", false)) {
                c?.upsert(
                    IslandActivity(
                        "charging", IslandPriority.CHARGING, now,
                        IslandContent(
                            Icons.Rounded.Bolt, "57%", detail = null, progress = 0.57f, accent = 0xFF7DDC8BL,
                            live = LiveDetail.Charging(57, null, null, null, null),
                        ),
                    ),
                )
            } else {
                c?.remove("charging")
            }
            Log.d("GestureMate", "debug island charging (controller=${c != null})")
            return true
        }
        if (intent.hasExtra("island_timer")) {
            timer(context(), intent.getBooleanExtra("island_timer", false))
            return true
        }
        if (intent.hasExtra("island_torch")) {
            // A fake flash with 5 steps, starting at 3: the emulator has no flashlight.
            c?.debugTorch(if (intent.getBooleanExtra("island_torch", false)) FakeTorch() else null)
            Log.d("GestureMate", "debug torch ${intent.getBooleanExtra("island_torch", false)} (controller=${c != null})")
            return true
        }
        if (intent.hasExtra("island_nav")) {
            // --es island_nav "250 m|Turn left onto Main St|Arrive 10:42 · 12 min" [--ez island_nav_custom true]; "" ends it.
            nav(context(), intent.getStringExtra("island_nav").orEmpty(), intent.getBooleanExtra("island_nav_custom", false))
            return true
        }
        if (intent.hasExtra("island_call")) {
            // --es island_call "<name>" [--ez island_call_ringing true] [--ez island_call_photo true]; "" ends it.
            call(
                context(), intent.getStringExtra("island_call").orEmpty(),
                intent.getBooleanExtra("island_call_ringing", false), intent.getBooleanExtra("island_call_photo", false),
            )
            return true
        }
        if (intent.hasExtra("island_live")) {
            // --es island_live "<title>" [--es island_live_short "5 min"]; an empty title ends it.
            live(context(), intent.getStringExtra("island_live").orEmpty(), intent.getStringExtra("island_live_short"))
            return true
        }
        if (intent.hasExtra("island_media")) {
            media(
                context(), intent.getBooleanExtra("island_media", false), remote = intent.getBooleanExtra("island_media_remote", false),
                title = intent.getStringExtra("island_media_title") ?: "Test song", artist = intent.getStringExtra("island_media_artist") ?: "GestureMate",
            )
            return true
        }
        intent.getStringExtra("island_widget")?.let { flat ->
            // e.g. com.google.android.deskclock/com.android.alarmclock.DigitalAppWidgetProvider; needs `appwidget grantbind`.
            val component = android.content.ComponentName.unflattenFromString(flat)
            val ok = component != null && IslandWidgetSetup.debugBind(context(), component)
            Log.d("GestureMate", "debug island widget bound=$ok")
            return true
        }
        intent.getStringExtra("island_gesture")?.let { name ->
            IslandGesture.entries.firstOrNull { it.name == name }?.let { c?.debugGesture(it) }
            Log.d("GestureMate", "debug island gesture $name (controller=${c != null})")
            return true
        }
        return false
    }

    private var appContext: Context? = null
    private fun context(): Context = appContext!!

    private fun timer(context: Context, on: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (!on) {
            nm.cancel(TIMER_ID)
            return
        }
        nm.createNotificationChannel(NotificationChannel("debug_island", "Island tests", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(context, "debug_island")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Tea")
            .setContentText("Timer")
            .setOngoing(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(System.currentTimeMillis() + 5 * 60_000)
            .setShowWhen(true)
            .also { b ->
                // The Clock app's buttons; each one just logs.
                listOf("Pause", "+1:00").forEachIndexed { i, label ->
                    val pi = PendingIntent.getBroadcast(
                        context, 20 + i, Intent(context, DebugPrefsReceiver::class.java).setAction(ACTION_BUTTON).putExtra("button", "timer $label"),
                        PendingIntent.FLAG_IMMUTABLE,
                    )
                    b.addAction(Notification.Action.Builder(null, label, pi).build())
                }
            }
            .build()
        nm.notify(TIMER_ID, n)
    }

    /**
     * A phone app's call notification, 1 min 5 s in (or ringing), with the hang-up (or decline and
     * answer) intents a CallStyle carries. Not a real CallStyle, which only a calling app may post.
     */
    private fun call(context: Context, name: String, ringing: Boolean, photo: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (name.isEmpty()) {
            nm.cancel(CALL_ID)
            return
        }
        fun button(which: String, code: Int) = PendingIntent.getBroadcast(
            context, code, Intent(context, DebugPrefsReceiver::class.java).setAction(ACTION_BUTTON).putExtra("button", which),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val extras = android.os.Bundle().apply {
            putInt(Notification.EXTRA_CALL_TYPE, if (ringing) 1 else 2)
            if (ringing) {
                putParcelable(Notification.EXTRA_DECLINE_INTENT, button("call decline", 11))
                putParcelable(Notification.EXTRA_ANSWER_INTENT, button("call answer", 12))
            } else {
                putParcelable(Notification.EXTRA_HANG_UP_INTENT, button("call hang up", 13))
            }
        }
        nm.createNotificationChannel(NotificationChannel("debug_island", "Island tests", NotificationManager.IMPORTANCE_LOW))
        val b = Notification.Builder(context, "debug_island")
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentTitle(name)
            .setContentText(if (ringing) "Incoming call" else "Mobile")
            .addExtras(extras)
        if (!ringing) b.setUsesChronometer(true).setWhen(System.currentTimeMillis() - 65_000).setShowWhen(true)
        if (photo) b.setLargeIcon(portrait())
        nm.notify(CALL_ID, b.build())
    }

    /** A soft two-tone stand-in for a contact photo. */
    private fun portrait(): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(192, 192, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 192f, 192f, 0xFFF6B38E.toInt(), 0xFF8E6CC9.toInt(), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 192f, 192f, p)
        p.shader = null
        p.color = 0xCCFFFFFF.toInt()
        c.drawCircle(96f, 78f, 34f, p)
        c.drawCircle(96f, 196f, 70f, p)
        return bmp
    }

    /** A flashlight that only logs what the island asks of it. */
    private class FakeTorch : com.gesturemate.app.island.TorchControl {
        private var level = 3
        override val maxLevel = 5
        override fun level() = level
        override fun setLevel(level: Int) {
            this.level = level
            Log.d("GestureMate", "debug torch level $level")
        }
        override fun off() {
            Log.d("GestureMate", "debug torch off")
        }
    }

    /**
     * A navigation app's ongoing notification: title, text and sub text from [spec] ("a|b|c"), or with
     * [custom], the same texts in a view of its own (debug_nav) and an empty title and text.
     */
    private fun nav(context: Context, spec: String, custom: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (spec.isEmpty()) {
            nm.cancel(NAV_ID)
            return
        }
        val (title, text, sub) = (spec.split("|") + listOf("", "", "")).take(3)
        nm.createNotificationChannel(NotificationChannel("debug_island", "Island tests", NotificationManager.IMPORTANCE_LOW))
        val b = Notification.Builder(context, "debug_island")
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setCategory(Notification.CATEGORY_NAVIGATION)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (custom) {
            val v = android.widget.RemoteViews(context.packageName, com.gesturemate.app.R.layout.debug_nav)
            v.setTextViewText(com.gesturemate.app.R.id.nav_title, title)
            v.setTextViewText(com.gesturemate.app.R.id.nav_description, text)
            v.setTextViewText(com.gesturemate.app.R.id.nav_time, sub)
            b.setCustomContentView(v).setStyle(Notification.DecoratedCustomViewStyle())
        } else {
            b.setContentTitle(title).setContentText(text).setSubText(sub)
                .setLargeIcon(android.graphics.drawable.Icon.createWithResource(context, android.R.drawable.ic_menu_directions))
        }
        val exit = PendingIntent.getBroadcast(
            context, 8, Intent(context, DebugPrefsReceiver::class.java).setAction(ACTION_NAV_EXIT), PendingIntent.FLAG_IMMUTABLE,
        )
        b.addAction(Notification.Action.Builder(null, "Exit navigation", exit).build())
        nm.notify(NAV_ID, b.build())
    }

    /** An ongoing notification with a progress bar, like a delivery or a download: a live activity. */
    private fun live(context: Context, title: String, short: String?) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (title.isEmpty()) {
            nm.cancel(LIVE_ID)
            return
        }
        nm.createNotificationChannel(NotificationChannel("debug_island", "Island tests", NotificationManager.IMPORTANCE_LOW))
        val b = Notification.Builder(context, "debug_island")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText("On its way")
            .setOngoing(true)
            .setProgress(100, 40, false)
        if (short != null && Build.VERSION.SDK_INT >= 36) b.setShortCriticalText(short)
        nm.notify(LIVE_ID, b.build())
    }

    /** [remote]: the session plays "on another device", with a volume of its own (0..20), like Cast. */
    private fun media(context: Context, on: Boolean, remote: Boolean = false, title: String = "Test song", artist: String = "GestureMate") {
        session?.release()
        session = null
        if (!on) return
        val s = MediaSession(context, "GestureMateIslandTest")
        fun state(playing: Boolean, position: Long) = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO,
            )
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, position, 1f, SystemClock.elapsedRealtime())
            // A music app's own buttons, as players add them (like, shuffle).
            .addCustomAction("like", "Like", android.R.drawable.star_big_off)
            .addCustomAction("shuffle", "Shuffle", android.R.drawable.ic_menu_rotate)
            .build()
        s.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 200_000)
                .build(),
        )
        s.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = s.setPlaybackState(state(true, s.controller.playbackState?.position ?: 0))
            override fun onPause() {
                val p = s.controller.playbackState
                val pos = p?.let { it.position + ((SystemClock.elapsedRealtime() - it.lastPositionUpdateTime) * it.playbackSpeed).toLong() } ?: 0
                s.setPlaybackState(state(false, pos))
                Log.d("GestureMate", "debug media paused")
            }
            override fun onSeekTo(pos: Long) {
                s.setPlaybackState(state(s.controller.playbackState?.state == PlaybackState.STATE_PLAYING, pos))
                Log.d("GestureMate", "debug media seek $pos")
            }
            override fun onSkipToNext() = Log.d("GestureMate", "debug media next").let { }
            override fun onSkipToPrevious() = Log.d("GestureMate", "debug media previous").let { }
            override fun onCustomAction(action: String, extras: android.os.Bundle?) = Log.d("GestureMate", "debug media custom $action").let { }
        })
        if (remote) {
            s.setPlaybackToRemote(object : VolumeProvider(VOLUME_CONTROL_ABSOLUTE, 20, 10) {
                override fun onSetVolumeTo(volume: Int) {
                    currentVolume = volume.coerceIn(0, 20)
                    Log.d("GestureMate", "debug remote volume $currentVolume")
                }
                override fun onAdjustVolume(direction: Int) {
                    currentVolume = (currentVolume + direction).coerceIn(0, 20)
                    Log.d("GestureMate", "debug remote volume $currentVolume")
                }
            })
        }
        s.setPlaybackState(state(true, 10_000))
        s.isActive = true
        session = s
    }

    companion object {
        private const val ACTION_REPLY = "com.gesturemate.app.DEBUG_REPLY"
        private const val ACTION_OPENED = "com.gesturemate.app.DEBUG_OPENED"
        private const val ACTION_NAV_EXIT = "com.gesturemate.app.DEBUG_NAV_EXIT"
        private const val REPLY_KEY = "reply"
        private const val TIMER_ID = 4242
        private const val LIVE_ID = 4243
        private const val NAV_ID = 4244
        private const val CALL_ID = 4245
        private const val ACTION_BUTTON = "com.gesturemate.app.DEBUG_BUTTON"
        private const val DEBUG_AWAKE_OK = "debug_awake_ok"
        private const val DEBUG_AWAKE_BUDGET_MS = "debug_awake_budget_ms"
        private var session: MediaSession? = null
    }
}
