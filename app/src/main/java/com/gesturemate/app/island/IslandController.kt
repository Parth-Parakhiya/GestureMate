package com.gesturemate.app.island

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Cast
import com.gesturemate.app.BuildConfig
import com.gesturemate.app.GestureMateService
import com.gesturemate.app.GesturePrefs
import com.gesturemate.app.R
import com.gesturemate.app.RemoteVolume
import com.gesturemate.app.UnlockGate
import com.gesturemate.app.steppedIndex
import com.gesturemate.app.volumeFraction
import com.gesturemate.app.volumeIndex
import kotlin.math.max
import kotlin.math.roundToInt

/** Offers a HUD message to the island; true means the island took it and the HUD stays quiet. */
fun routeHud(sink: ((IslandAlert) -> Boolean)?, alert: IslandAlert): Boolean = sink?.invoke(alert) ?: false

/**
 * Where the island may show. Like the status bar it belongs to: not in fullscreen apps, not
 * with the shade or GestureMate's panel in front, on the lock screen only if the user allows it,
 * never in excluded apps (except the home screen).
 */
fun islandAllowed(
    on: Boolean,
    geoVisible: Boolean,
    locked: Boolean,
    lockPref: Boolean,
    pkg: String?,
    isHome: Boolean,
    statusBarHeight: Int,
    excluded: Boolean,
): Boolean = when {
    !on || !geoVisible -> false
    locked -> lockPref
    pkg == null -> false
    isHome -> true
    statusBarHeight == 0 -> false
    else -> !excluded
}

/**
 * Owns the island: the state, the overlay and the one timer. Everything runs on the main
 * thread. Nothing ticks unless an alert or an expanded card is waiting to time out.
 */
class IslandController(
    private val service: GestureMateService,
    /** An island window was added: GestureMate's open panel goes back on top of it. */
    onWindowAdded: () -> Unit = {},
) {

    private val handler = Handler(Looper.getMainLooper())
    private val state = IslandState(collapseMs())
    private val overlay = IslandOverlay(service, ::gesture, ::outside, ::openCard, ::closeStack, ::stackTouched, onWindowAdded)
    private val tick = Runnable {
        closeReason = "idle"
        state.tick(SystemClock.uptimeMillis())
        changed()
    }
    /** Whether the stack was open at the last render, and why it closes next (for the debug log). */
    private var stackWasOpen = false
    private var closeReason = "other"

    private var allowed = false
    private var screenOn = service.getSystemService(PowerManager::class.java).isInteractive
    private var geo = geometry()
    private val events = IslandEvents(service, this)
    private val sources = IslandSources(service, this)
    private val reply = ReplyWindow(service) { replyClosed() }
    private val widget = IslandWidget(service)
    /** The open card the reply box belongs to. */
    private var replyKey: String? = null

    /**
     * Folding, unfolding or a resolution change can move the camera without a configuration
     * change reaching the service. Pixels also report every refresh-rate switch here, so only a
     * real change in where the island sits re-renders.
     */
    /** An app was updated, changed or removed: its cached icon and name may be stale, and it may be the widget's. */
    private val packages = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val pkg = intent.data?.schemeSpecificPart ?: return
            sources.packageChanged(pkg)
            syncWidget()
            render()
        }
    }
    private var packagesOn = false

    private val displays = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY) return
            val next = runCatching { geometry() }.getOrNull() ?: return
            if (next == geo) return
            geo = next
            render()
        }
    }

    /** The app in front and whether the phone is locked, for peek rules. */
    var frontPkg: String? = null
        private set
    var locked = false
        private set
    /** A widget is loaded (whether it's offered also depends on the lock screen). */
    private var widgetBound = false

    init {
        current = this
        state.keepCharging = GesturePrefs.on(service, GesturePrefs.ISLAND_KEEP_CHARGING)
        syncEvents()
        sources.sync(on())
        syncWidget()
        syncPackages()
        runCatching { service.getSystemService(DisplayManager::class.java).registerDisplayListener(displays, handler) }
    }

    fun setFront(pkg: String?, locked: Boolean) {
        frontPkg = pkg
        if (this.locked == locked) return
        this.locked = locked
        // The widget card opens apps, so the lock screen doesn't offer it, nor the stack its widgets.
        state.widget = widgetOffered(widgetBound, locked)
        state.lockScreen = locked
        changed()
    }

    /** Notification access was granted, revoked or reconnected. */
    fun listenerChanged() = sources.sync(on())

    fun notificationPosted(n: IslandNotification, initial: Boolean) = sources.posted(n, initial)

    fun notificationRemoved(key: String) = sources.removed(key)

    /** False in landscape, so the service can leave the island out entirely. */
    val geoVisible: Boolean get() = geo.visible

    fun setVisibleContext(show: Boolean) {
        if (allowed == show) return
        allowed = show
        render()
    }

    fun screenOn() {
        screenOn = true
        widget.listen(true)
        syncEvents()
        render()
    }

    /** Forwarded from the service's ACTION_USER_PRESENT. */
    fun unlocked() = events.unlocked()

    fun screenOff() {
        screenOn = false
        state.screenOff()
        handler.removeCallbacks(tick)
        widget.listen(false)
        syncEvents()
        overlay.hide()
    }

    /** Debug builds: a peek built from [n] the way a posted notification's is (see IslandSources.debugPeek). */
    fun debugPeek(n: android.app.Notification, key: String): IslandAlert = sources.debugPeek(n, key)

    fun post(alert: IslandAlert) {
        // Alerts belong to the moment: nothing queues up while the screen is off.
        if (!on() || !screenOn) return
        state.post(alert, SystemClock.uptimeMillis())
        changed()
    }

    /** Posts only if nothing with the same key is showing or waiting (keeps GestureMate's own, richer message). */
    fun postUnlessShowing(alert: IslandAlert) {
        if (!state.has(alert.key)) post(alert)
    }

    /** Updates an alert in place, only while it is still showing or waiting. */
    fun replaceIfShowing(alert: IslandAlert) {
        if (state.has(alert.key)) post(alert)
    }

    fun upsert(a: IslandActivity) {
        state.upsert(a)
        changed()
    }

    fun remove(key: String) {
        state.remove(key)
        changed()
    }

    /** An alert whose source went away (its notification was removed). */
    fun removeAlert(key: String) {
        state.removeAlert(key, SystemClock.uptimeMillis())
        changed()
    }

    /** A peek's button ran: the peek is done. */
    fun finishAlert(key: String) = removeAlert(key)

    fun acceptsHud(): Boolean = on() && GesturePrefs.on(service, GesturePrefs.ISLAND_ACTIONS) && overlay.isShown

    /** The HUD's routing hook: a sink while the island takes GestureMate's own messages. */
    fun hudSink(): ((IslandAlert) -> Boolean)? = if (acceptsHud()) { a -> post(a); true } else null

    /** True while the reply box is open (it holds focus, so the service looks past it). */
    val replyOpen: Boolean get() = reply.isShown

    /** True while the stack is open: it holds focus for Back, so the service looks past it too. */
    val stackOpen: Boolean get() = state.view.stackOpen

    /**
     * Opens a text box under the open notification card [alertKey]. False when that card is no
     * longer open (the unlock in between can close it), so the caller can open the app instead.
     */
    fun openReply(alertKey: String, hint: String, send: (String) -> Boolean): Boolean {
        val v = state.view
        if (BuildConfig.DEBUG) Log.d("GestureMate", "island reply for $alertKey (showing ${v.alert?.key}, expanded ${v.expanded})")
        val alert = v.alert?.takeIf { it.key == alertKey && v.expanded } ?: return false
        val d = service.resources.displayMetrics.density
        val top = geo.centerY + geo.compactHeight / 2 + (cardBodyDp(alert.content) * d).roundToInt() + (8 * d).roundToInt()
        replyKey = alertKey
        state.holdOpen = true
        changed()
        reply.show(top, hint) { text ->
            val sent = send(text)
            if (sent) {
                replyKey = null
                finishAlert(alertKey)
            }
            sent
        }
        return true
    }

    private fun replyClosed() {
        replyKey = null
        state.holdOpen = false
        state.touch(SystemClock.uptimeMillis())
        changed()
    }

    /** Can the island show the volume level right now (instead of Android's panel)? */
    fun volumeReady(): Boolean =
        GesturePrefs.on(service, GesturePrefs.ISLAND_VOLUME) && on() && screenOn && allowed && geo.visible && overlay.isShown &&
            // Another open card would hold the level back until it closes: Android's panel shows it then.
            // On the volume card itself, keys step its media slider.
            volumeLevelShowable(state.view.expanded, state.view.alert?.key)

    /**
     * Opens the volume card (the Volume action), when the island can show it now. Returns whether
     * it did; if not, the caller opens Android's volume panel.
     */
    fun openVolumeCard(): Boolean {
        if (!volumeActionOpensIslandCard(volumeReady())) return false
        showVolume()
        // Something more urgent can be showing, with the level waiting behind it: Android's panel
        // shows the volume instead, and the waiting level goes, so it doesn't turn up later too.
        if (state.view.alert?.key != VOLUME_KEY) {
            removeAlert(VOLUME_KEY)
            return false
        }
        state.expand(SystemClock.uptimeMillis())
        changed()
        return volumeCardOpen()
    }

    /** Is the volume card open? */
    fun volumeCardOpen(): Boolean = state.view.expanded && state.view.alert?.key == VOLUME_KEY

    /** A volume key step in the island: the Cast session's volume while one plays, else media volume. */
    fun volumeStep(up: Boolean) {
        val remote = sources.remoteVolume()
        if (remote != null) {
            runCatching { remote.adjust(if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER) }
            // The session reports its new volume a moment later; show where this step lands now.
            showVolume(remote, steppedIndex(remote.current, 0, remote.max, up))
            return
        }
        val audio = service.getSystemService(AudioManager::class.java)
        runCatching {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
        }
        showVolume(null)
    }

    /**
     * Shows a volume as a level the user can drag: [remote]'s (a Cast session) at [remoteIndex],
     * or the phone's media volume.
     */
    fun showVolume(remote: RemoteVolume? = sources.remoteVolume(), remoteIndex: Int? = null) {
        if (remote != null) {
            val index = (remoteIndex ?: remote.current).coerceIn(0, max(0, remote.max))
            val fraction = volumeFraction(index, 0, remote.max)
            val set: (Float) -> Unit = { f ->
                val next = volumeIndex(f, 0, remote.max)
                runCatching { remote.set(next) }
                showVolume(remote, next)
            }
            postVolume(
                fraction, service.getString(R.string.island_volume_cast, (fraction * 100).roundToInt()), set, Icons.Rounded.Cast,
                StreamLevel(StreamKind.CAST, fraction, set),
            )
            return
        }
        val audio = service.getSystemService(AudioManager::class.java)
        val stream = AudioManager.STREAM_MUSIC
        val min = runCatching { audio.getStreamMinVolume(stream) }.getOrDefault(0)
        val max = runCatching { audio.getStreamMaxVolume(stream) }.getOrDefault(15)
        val index = runCatching { audio.getStreamVolume(stream) }.getOrDefault(min)
        val fraction = volumeFraction(index, min, max)
        val icon = when {
            index <= min -> Icons.AutoMirrored.Rounded.VolumeOff
            fraction < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
            else -> Icons.AutoMirrored.Rounded.VolumeUp
        }
        val set: (Float) -> Unit = { f ->
            val next = volumeIndex(f, min, max)
            if (next != runCatching { audio.getStreamVolume(stream) }.getOrNull()) {
                runCatching { audio.setStreamVolume(stream, next, 0) }
            }
            showVolume(null)
        }
        postVolume(fraction, service.getString(R.string.island_volume_level, (fraction * 100).roundToInt()), set, icon, StreamLevel(StreamKind.MEDIA, fraction, set))
    }

    /** The level pill; a tap opens the volume card, with ring and alarm sliders and the ringer chip too. */
    private fun postVolume(
        fraction: Float,
        label: String,
        set: (Float) -> Unit,
        icon: androidx.compose.ui.graphics.vector.ImageVector,
        media: StreamLevel,
    ) {
        val audio = service.getSystemService(AudioManager::class.java)
        val streams = listOf(media, streamLevel(audio, AudioManager.STREAM_RING, StreamKind.RING), streamLevel(audio, AudioManager.STREAM_ALARM, StreamKind.ALARM))
        val ringer = runCatching { audio.ringerMode }.getOrNull()?.let { mode ->
            // A change that needs Do Not Disturb access quietly does nothing, as Android allows.
            Ringer(mode) {
                // From the mode now, not when the card was drawn: a Ring drag changes it a moment later.
                runCatching { audio.ringerMode = nextRinger(audio.ringerMode) }
                showVolume()
            }
        }
        if (BuildConfig.DEBUG) Log.d("GestureMate", "island volume ringer ${ringer?.mode}")
        if (state.view.expanded) state.touch(SystemClock.uptimeMillis()) // keys and sliders keep the card open
        post(
            IslandAlert(
                VOLUME_KEY,
                IslandContent(icon, label, live = LiveDetail.Volume(fraction, set, streams, ringer)),
                VOLUME_MS,
                expandable = true,
            ),
        )
    }

    private fun streamLevel(audio: AudioManager, stream: Int, kind: StreamKind): StreamLevel {
        val min = runCatching { audio.getStreamMinVolume(stream) }.getOrDefault(0)
        val max = runCatching { audio.getStreamMaxVolume(stream) }.getOrDefault(7)
        val index = runCatching { audio.getStreamVolume(stream) }.getOrDefault(min)
        return StreamLevel(kind, volumeFraction(index, min, max)) { f ->
            val next = volumeIndex(f, min, max)
            if (next != runCatching { audio.getStreamVolume(stream) }.getOrNull()) {
                // Ring volume can be locked by Do Not Disturb: then nothing changes.
                runCatching { audio.setStreamVolume(stream, next, 0) }
            }
            showVolume()
        }
    }

    /** After a settings change ([key]) or a configuration change (null): size, fit, timeout, rotation. */
    fun refreshSettings(key: String? = null) {
        state.expandTimeoutMs = collapseMs()
        state.keepCharging = GesturePrefs.on(service, GesturePrefs.ISLAND_KEEP_CHARGING)
        geo = geometry()
        if (!on()) {
            // Turning the island off forgets everything, so it starts clean next time.
            state.screenOff()
            handler.removeCallbacks(tick)
        }
        // Restart so a changed event switch takes effect (the sticky battery reading re-syncs charging).
        if (restartsEvents(key)) {
            events.stop()
            syncEvents()
        }
        sources.sync(on())
        syncWidget()
        syncPackages()
        render()
    }

    /** Loads (or drops) the widget the user put in the island. */
    private fun syncWidget() {
        widgetBound = widget.sync(on())
        state.widget = widgetOffered(widgetBound, locked)
        overlay.setWidgets(widget.widgets(), widget::open, widget::close)
        state.widgets = widget.widgets().map { it.first.id }
    }

    /** Listens for app updates while the island is on (screen on or off: they are rare). */
    private fun syncPackages() {
        val want = on()
        if (want == packagesOn) return
        if (want) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
            // Package broadcasts come from the system, so the receiver needn't be exported.
            packagesOn = runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    service.registerReceiver(packages, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    service.registerReceiver(packages, filter)
                }
            }.isSuccess
        } else {
            runCatching { service.unregisterReceiver(packages) }
            packagesOn = false
        }
    }

    private fun syncEvents() {
        if (screenOn && on()) events.start() else events.stop()
    }

    /** Puts the island's touch area back above the status bar strip. */
    fun raise() = overlay.raise()

    fun destroy() {
        handler.removeCallbacksAndMessages(null)
        reply.hide()
        widget.stop()
        if (packagesOn) runCatching { service.unregisterReceiver(packages) }
        packagesOn = false
        runCatching { service.getSystemService(DisplayManager::class.java).unregisterDisplayListener(displays) }
        events.stop()
        sources.stop()
        overlay.hide()
        if (current === this) current = null
    }

    /** Debug builds: a fake flashlight for the torch activity (the emulator has none); null for the real one. */
    fun debugTorch(control: TorchControl?) = events.debugTorch(control)

    /** Debug builds: lets on-device tests act as if the island was touched. */
    fun debugGesture(g: IslandGesture) = gesture(g)

    private fun on() = GesturePrefs.on(service, GesturePrefs.ISLAND_ON)

    private fun collapseMs() = GesturePrefs.int(service, GesturePrefs.ISLAND_COLLAPSE_S).coerceIn(2, 60) * 1000L

    private fun changed() {
        reschedule()
        render()
    }

    private fun reschedule() {
        handler.removeCallbacks(tick)
        state.nextDeadline()?.let { handler.postAtTime(tick, it) }
    }

    private fun render() {
        val open = state.view.stackOpen
        if (open != stackWasOpen) {
            stackWasOpen = open
            if (BuildConfig.DEBUG) {
                Log.d("GestureMate", if (open) "stack open n=${state.view.stack.size}" else "stack close $closeReason")
                // Kinds only, top to bottom (keys can carry an app's own tags).
                if (open) Log.d("GestureMate", "stack order " + state.view.stack.joinToString(",") { if (it is StackCard.Live) it.activity.priority.name else "WIDGET" })
            }
        }
        closeReason = "other"
        // The box goes with its card: closed, replaced or hidden.
        val key = replyKey
        if (key != null && (state.view.alert?.key != key || !state.view.expanded || !screenOn || !allowed)) reply.hide()
        if (allowed && screenOn && geo.visible) {
            overlay.show(state.view, geo, GesturePrefs.on(service, GesturePrefs.ISLAND_HAPTICS))
        } else {
            overlay.hide()
        }
    }

    private fun gesture(g: IslandGesture) {
        val now = SystemClock.uptimeMillis()
        val v = state.view
        if (v.expanded) state.touch(now)
        val move = islandMove(g, v)
        if (BuildConfig.DEBUG) Log.d("GestureMate", "island $g -> $move")
        closeReason = "band"
        when (move) {
            // The user's own expand: the stack opens when there is more than one card.
            IslandMove.EXPAND -> state.expand(now, stack = true)
            IslandMove.COLLAPSE -> state.collapse(now)
            IslandMove.OPEN_MAIN -> {
                v.main?.let { a -> gated { open(a) } }
                state.collapse(now)
            }
            IslandMove.OPEN_ALERT -> {
                v.alert?.open?.let { pi -> gated { pi.sendFromIsland(service) } }
                state.dismissAlert(now)
            }
            IslandMove.DISMISS -> state.dismissAlert(now)
            IslandMove.CLEAR -> {
                // Swiping a peek away clears the notification too, like swiping it in the shade.
                v.alert?.dismiss?.invoke()
                state.dismissAlert(now)
            }
            IslandMove.NEXT, IslandMove.PREVIOUS -> {
                val step = if (move == IslandMove.NEXT) 1 else -1
                overlay.switched(step)
                state.cycle(step)
            }
            IslandMove.SKIP_NEXT, IslandMove.SKIP_PREVIOUS ->
                (v.main?.content?.live as? LiveDetail.Media)?.skip?.invoke(move == IslandMove.SKIP_NEXT)
            IslandMove.NONE -> Unit
        }
        if (BuildConfig.DEBUG && state.view.main?.key != v.main?.key) Log.d("GestureMate", "island main ${state.view.main?.key}")
        changed()
    }

    private fun outside() {
        // Touches in the reply box land outside the card; the box closes itself on real outside taps.
        if (!state.view.expanded || reply.isShown) return
        closeReason = "outside"
        state.collapse(SystemClock.uptimeMillis())
        changed()
    }

    /** A tap on one of the open stack's live cards: its app opens, and the stack closes. */
    private fun openCard(key: String) {
        val a = state.view.stack.firstNotNullOfOrNull { (it as? StackCard.Live)?.activity?.takeIf { a -> a.key == key } } ?: return
        gated { open(a) }
        closeReason = "open"
        state.collapse(SystemClock.uptimeMillis())
        changed()
    }

    /** The open stack closes: dragged up, Back, TalkBack's Close, or a touch beyond it ([reason]). */
    private fun closeStack(reason: String) {
        if (!state.view.stackOpen) return
        closeReason = reason
        state.collapse(SystemClock.uptimeMillis())
        changed()
    }

    /** Any touch or scroll in the open stack restarts its timer. */
    private fun stackTouched() {
        if (!state.view.stackOpen) return
        state.touch(SystemClock.uptimeMillis())
        reschedule()
    }

    /** [action] now, or once the user unlocks if the lock screen is showing. */
    private fun gated(action: () -> Unit) {
        UnlockGate.shared?.run(action) ?: action()
    }

    private fun open(a: IslandActivity) {
        val intent = a.open
        if (intent != null) {
            intent.sendFromIsland(service)
            return
        }
        if (a.priority == IslandPriority.CHARGING) {
            runCatching {
                service.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun geometry(): IslandGeometry {
        val metrics = service.getSystemService(WindowManager::class.java).currentWindowMetrics
        val insets = metrics.windowInsets
        val bounds = metrics.bounds
        val cutout = insets.displayCutout
        val top = cutout?.boundingRectTop?.takeUnless { it.isEmpty }?.let { rect ->
            // The bounding rect can be much larger than the hole (a whole corner on some phones);
            // the cutout's path is the hole itself.
            val path = cutout.cutoutPath?.let { p -> RectF().also { p.computeBounds(it, true) } }
            if (path != null && !path.isEmpty && rect.contains(path.toPixels())) path.toPixels() else rect
        }
        return islandGeometry(
            cutoutTop = top?.let { Box(it.left, it.top, it.right, it.bottom) },
            rotationIsPortrait = bounds.height() >= bounds.width(),
            screenWidth = bounds.width(),
            statusBarHeight = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top,
            density = service.resources.displayMetrics.density,
            size = GesturePrefs.islandSize(service),
            fit = GesturePrefs.islandFit(service),
        ).also {
            if (BuildConfig.DEBUG) {
                Log.d("GestureMate", "island geometry idle ${it.idleWidth}x${it.idleHeight} centre ${it.centerX},${it.centerY} cutout ${it.hasCutout}")
            }
        }
    }

    companion object {
        private const val VOLUME_MS = 1800L

        /** The live controller, for debug hooks; null while the service isn't running. */
        @Volatile
        var current: IslandController? = null
    }
}

/**
 * Does this change need the system event listeners restarted? Event switches and the island
 * itself do, and so does a configuration change (null: the dark theme is read on start); the
 * look-and-feel settings (fit, size, volume, widget…) don't.
 */
fun restartsEvents(key: String?): Boolean =
    key == null || key == GesturePrefs.ISLAND_ON || key.startsWith("island_ev_") || key == GesturePrefs.ISLAND_LIVE_TORCH

private fun RectF.toPixels(): Rect = Rect().also { round(it) }
