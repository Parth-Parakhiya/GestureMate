package com.gesturemate.app.island

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.ui.graphics.ImageBitmap
import com.gesturemate.app.BuildConfig
import com.gesturemate.app.R
import com.gesturemate.app.RemoteVolume
import com.gesturemate.app.VolumeKind
import com.gesturemate.app.volumeKind
import com.gesturemate.app.island.IslandImages.image
import kotlin.math.roundToInt

/**
 * Follows the phone's media sessions (needs notification access) and keeps one MEDIA activity
 * up to date: the session that's playing, or the last one paused until the timeout.
 * Playback position isn't polled; the card works it out from the last PlaybackState.
 */
class MediaTracker(
    private val context: Context,
    private val pausedTimeoutMs: () -> Long,
    private val sink: (IslandActivity?) -> Unit,
) {
    private class Tracked(val id: String, val controller: MediaController) {
        var playing = false
        var changedAt = 0L
        lateinit var callback: MediaController.Callback
    }

    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val tracked = LinkedHashMap<String, Tracked>()
    private var nextId = 0
    private var started = false
    private var shownId: String? = null

    // One decoded copy of the current art, so metadata updates don't re-scale it.
    private var artSource: Bitmap? = null
    private var art: Bitmap? = null
    private var artTint: Int? = null

    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { update(it) }
    private val recheck = Runnable { publish() }

    /** The phone's media volume changed (a key, a slider, another app): the music card's slider follows. */
    private val volumeChanged = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (shownId != null && isMediaStream(intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1))) publish()
        }
    }

    fun start() {
        if (started) return
        started = runCatching {
            val component = IslandListener.component(context)
            manager.addOnActiveSessionsChangedListener(sessions, component, handler)
            update(manager.getActiveSessions(component))
        }.isSuccess
        if (started) {
            val filter = IntentFilter(VOLUME_CHANGED_ACTION)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.registerReceiver(volumeChanged, filter, null, handler, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    context.registerReceiver(volumeChanged, filter, null, handler)
                }
            }
        }
    }

    fun stop() {
        if (started) {
            runCatching { manager.removeOnActiveSessionsChangedListener(sessions) }
            runCatching { context.unregisterReceiver(volumeChanged) }
        }
        started = false
        tracked.values.forEach { t -> runCatching { t.controller.unregisterCallback(t.callback) } }
        tracked.clear()
        handler.removeCallbacks(recheck)
        artSource = null
        art = null
        artTint = null
        if (shownId != null) {
            shownId = null
            sink(null)
        }
    }

    /** After the timeout setting changes. */
    fun refresh() = publish()

    /** The shown session's volume when it plays on another device (Cast) and lets us change it. */
    fun remoteVolume(): RemoteVolume? {
        val c = shownId?.let { tracked[it] }?.controller ?: return null
        val info = runCatching { c.playbackInfo }.getOrNull() ?: return null
        if (volumeKind(info.playbackType, info.volumeControl) != VolumeKind.REMOTE) return null
        return RemoteVolume(
            current = info.currentVolume,
            max = info.maxVolume,
            adjust = { direction -> runCatching { c.adjustVolume(direction, 0) } },
            set = { index -> runCatching { c.setVolumeTo(index, 0) } },
        )
    }

    private fun update(list: List<MediaController>?) {
        val now = SystemClock.elapsedRealtime()
        val live = list.orEmpty()
        val gone = tracked.values.filter { t -> live.none { it.sessionToken == t.controller.sessionToken } }
        gone.forEach { t ->
            runCatching { t.controller.unregisterCallback(t.callback) }
            tracked.remove(t.id)
        }
        for (c in live) {
            if (tracked.values.any { it.controller.sessionToken == c.sessionToken }) continue
            val t = Tracked("s${nextId++}", c)
            t.playing = isPlaying(c.playbackState)
            t.changedAt = now
            t.callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    val playing = isPlaying(state)
                    if (playing != t.playing) {
                        t.playing = playing
                        t.changedAt = SystemClock.elapsedRealtime()
                    }
                    publish()
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) = publish()

                // A Cast session's volume (or where it plays) changed.
                override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) = publish()

                override fun onSessionDestroyed() {
                    runCatching { c.unregisterCallback(this) }
                    tracked.remove(t.id)
                    publish()
                }
            }
            runCatching { c.registerCallback(t.callback, handler) }
            tracked[t.id] = t
        }
        publish()
    }

    private fun publish() {
        handler.removeCallbacks(recheck)
        val now = SystemClock.elapsedRealtime()
        val timeout = pausedTimeoutMs()
        val usable = tracked.values.filter { title(it.controller.metadata) != null }
        val id = pickMedia(usable.map { MediaCandidate(it.id, it.playing, it.changedAt) }, now, timeout)
        val t = id?.let { tracked[it] }
        if (t == null) {
            if (shownId != null) {
                shownId = null
                sink(null)
            }
            return
        }
        shownId = t.id
        if (!t.playing) handler.postAtTime(recheck, SystemClock.uptimeMillis() + (t.changedAt + timeout - now).coerceAtLeast(0))
        sink(activity(t))
    }

    private fun activity(t: Tracked): IslandActivity {
        val c = t.controller
        val meta = c.metadata
        val state = c.playbackState
        val title = title(meta).orEmpty()
        val artist = meta?.let {
            it.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: it.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: it.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        }?.takeIf { it.isNotBlank() }
        loadArt(meta)
        val picture = art?.image()
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val actions = state?.actions ?: 0L
        val controls = c.transportControls
        // The app's own buttons (like, shuffle, repeat…), up to two, either side of the transport controls.
        val custom = state?.customActions.orEmpty().mapNotNull { ca ->
            val icon = customIcon(c.packageName, ca.icon) ?: return@mapNotNull null
            IslandAction(ca.name.toString(), null, icon) { runCatching { controls.sendCustomAction(ca, ca.extras) } }
        }.take(MAX_CUSTOM_MEDIA_ACTIONS)
        val buttons = buildList {
            custom.getOrNull(0)?.let(::add)
            if (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L) {
                add(IslandAction(context.getString(R.string.island_media_previous), Icons.Rounded.SkipPrevious) { controls.skipToPrevious() })
            }
            if (t.playing) {
                add(IslandAction(context.getString(R.string.island_media_pause), Icons.Rounded.Pause) { controls.pause() })
            } else {
                add(IslandAction(context.getString(R.string.island_media_play), Icons.Rounded.PlayArrow) { controls.play() })
            }
            if (actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L) {
                add(IslandAction(context.getString(R.string.island_media_next), Icons.Rounded.SkipNext) { controls.skipToNext() })
            }
            custom.getOrNull(1)?.let(::add)
        }
        val seek: ((Long) -> Unit)? =
            if (duration > 0 && actions and PlaybackState.ACTION_SEEK_TO != 0L) { ms -> controls.seekTo(ms) } else null
        val canNext = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L
        val canPrevious = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L
        val skip: ((Boolean) -> Unit)? = if (canNext || canPrevious) {
            { next -> if (next && canNext) controls.skipToNext() else if (!next && canPrevious) controls.skipToPrevious() }
        } else {
            null
        }
        val detail = LiveDetail.Media(
            title = title,
            artist = artist,
            art = picture,
            tint = artTint,
            playing = t.playing,
            position = state?.position ?: 0L,
            speed = state?.playbackSpeed ?: 1f,
            updatedAt = state?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime(),
            duration = duration,
            seek = seek,
            skip = skip,
            volume = volumeLevel(c),
            output = outputName(c),
        )
        val content = IslandContent(
            icon = Icons.Rounded.MusicNote,
            text = title,
            detail = artist,
            accent = artTint?.toLong()?.and(0xFFFFFFFFL),
            image = picture,
            app = IslandImages.appLabel(context, c.packageName),
            live = detail,
            actions = buttons,
        )
        return IslandActivity("media", IslandPriority.MEDIA, t.changedAt, content, c.sessionActivity)
    }

    /** The session's volume: its own when it plays elsewhere and lets us set it, else the phone's media volume. */
    private fun volumeLevel(c: MediaController): VolumeLevel? {
        val info = runCatching { c.playbackInfo }.getOrNull()
        if (info != null && info.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE) {
            if (volumeKind(info.playbackType, info.volumeControl) != VolumeKind.REMOTE) return null
            val max = info.maxVolume.coerceAtLeast(1)
            return VolumeLevel(info.currentVolume.toFloat() / max, remote = true) { f ->
                runCatching { c.setVolumeTo((f * max).roundToInt(), 0) }
            }
        }
        val min = runCatching { audio.getStreamMinVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0)
        val max = runCatching { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0)
        if (max <= min) return null
        val now = runCatching { audio.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(min)
        if (BuildConfig.DEBUG) Log.d("GestureMate", "island media volume $now/$max")
        return VolumeLevel((now - min).toFloat() / (max - min), remote = false) { f ->
            runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, min + (f * (max - min)).roundToInt(), 0) }
        }
    }

    /** Where media plays, when it isn't the phone's own speaker: headphones, a car, a speaker. */
    private fun outputName(c: MediaController): String? {
        val info = runCatching { c.playbackInfo }.getOrNull()
        if (info?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE) return null
        val outputs = runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrNull().orEmpty()
        // Media goes to the most recently connected of these, as Android routes it.
        val device = outputs.lastOrNull { it.type in EXTERNAL_OUTPUTS } ?: return null
        return device.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != Build.MODEL }
    }

    private val customIcons = HashMap<Pair<String, Int>, ImageBitmap?>()

    /** A custom action's icon, from the app's own resources, once per icon. */
    private fun customIcon(pkg: String, res: Int): ImageBitmap? = customIcons.getOrPut(pkg to res) {
        runCatching {
            val d = context.packageManager.getResourcesForApplication(pkg).getDrawable(res, null)
            val size = IslandImages.px(context, 24)
            val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, size, size)
            d.draw(android.graphics.Canvas(b))
            b.image()
        }.getOrNull()
    }

    private fun loadArt(meta: MediaMetadata?) {
        val source = meta?.let {
            it.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: it.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: it.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        }
        if (source === artSource) return
        artSource = source
        art = source?.let { IslandImages.scaled(it, IslandImages.px(context, 96)) }
        artTint = art?.let { IslandImages.dominant(it) }
    }

    private fun title(meta: MediaMetadata?): String? =
        meta?.let { it.getString(MediaMetadata.METADATA_KEY_TITLE) ?: it.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) }
            ?.takeIf { it.isNotBlank() }

    private fun isPlaying(state: PlaybackState?) = isPlayingState(state?.state)
}

/** Outputs other than the phone's own speaker that media plays through when connected. */
private val EXTERNAL_OUTPUTS = setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_HEARING_AID,
)

// Android's volume-change broadcast and its stream extra (not in the public SDK, sent since Android 1).
private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"

/** Whether a session in [state] counts as playing (buffering and skipping included). */
fun isPlayingState(state: Int?): Boolean = when (state) {
    PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING,
    PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING,
    PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
    PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> true
    else -> false
}
