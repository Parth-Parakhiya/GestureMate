package com.gesturemate.app

import android.content.Context
import android.media.AudioManager
import android.media.VolumeProvider
import android.media.session.MediaController.PlaybackInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import kotlin.math.roundToInt

/** Who handles a volume key press that isn't part of a double press. */
enum class VolumeRoute {
    /** Android, untouched: calls, ringing, camera shutters, screen off. */
    PASS,
    /** Media volume changes without Android's panel; the island shows the level. */
    ISLAND,
}

fun volumeRoute(allowed: Boolean, normalMode: Boolean, island: Boolean): VolumeRoute = when {
    !allowed || !normalMode -> VolumeRoute.PASS
    island -> VolumeRoute.ISLAND
    else -> VolumeRoute.PASS
}

/** The stream index a 0..1 position on the level bar stands for. */
fun volumeIndex(fraction: Float, min: Int, max: Int): Int =
    (min + fraction.coerceIn(0f, 1f) * (max - min)).roundToInt().coerceIn(min, max)

fun volumeFraction(index: Int, min: Int, max: Int): Float =
    if (max <= min) 0f else ((index - min).toFloat() / (max - min)).coerceIn(0f, 1f)

/** Whose volume the keys move: the phone's media stream, or a Cast session's. */
enum class VolumeKind { LOCAL, REMOTE }

/** A session playing remotely (Cast) with a volume it lets us change is REMOTE; anything else is the phone's. */
fun volumeKind(playbackType: Int?, volumeControl: Int?): VolumeKind =
    if (playbackType == PlaybackInfo.PLAYBACK_TYPE_REMOTE && volumeControl != null && volumeControl != VolumeProvider.VOLUME_CONTROL_FIXED) {
        VolumeKind.REMOTE
    } else {
        VolumeKind.LOCAL
    }

/** One step up or down from [index], kept in [min]..[max]. */
fun steppedIndex(index: Int, min: Int, max: Int, up: Boolean): Int = (index + if (up) 1 else -1).coerceIn(min, max)

/** A Cast session's volume: where it is, how far it goes, and how to move it. */
class RemoteVolume(val current: Int, val max: Int, val adjust: (direction: Int) -> Unit, val set: (index: Int) -> Unit)

/**
 * Press a volume key twice for an action. The first press changes the volume as usual, and
 * holding a key is Android's fast volume, untouched. A quick second press is held back for a
 * moment: if no third press follows, the first press's step is undone and the action runs;
 * three or more quick presses are all volume (see [DoublePress]).
 *
 * Keys are left alone during calls and ringing, in camera apps (where they take photos), when no
 * action is set for that key, and on the lock screen if the user turned that off.
 *
 * With "Volume in the island", presses change media volume without Android's panel and the
 * island shows the level instead ([islandReady] says whether the island can show it right now).
 */
class VolumeKeys(
    private val context: Context,
    private val shouldHandle: () -> Boolean,
    private val onDouble: (Slot) -> Unit,
    private val islandReady: () -> Boolean,
    private val stepInIsland: (up: Boolean) -> Unit,
    /** Shows the island's level again after a double press put the volume back. */
    private val refreshLevel: () -> Unit,
    /** The Volume page's Try it card is open: report double presses to it instead of running them. */
    private val testing: () -> Boolean = { false },
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val press = DoublePress(WINDOW_MS)
    /** Keys whose DOWN was consumed: their UP is consumed too, and only theirs. */
    private val consumed = mutableSetOf<Int>()
    /** Keys down right now. */
    private val down = mutableSetOf<Int>()
    /** The key stepping the volume here (consumed keys get no repeats from Android). */
    private var stepping: Int? = null
    /** The levels before a run's first press, to put back if the run is a double press. */
    private var before: Map<Int, Int> = emptyMap()
    private var firstInIsland = false
    private var pending: Int? = null

    // Holding a consumed key ramps the volume from here.
    private val ramp = object : Runnable {
        override fun run() {
            val key = stepping ?: return
            step(key)
            handler.postDelayed(this, RAMP_EVERY_MS)
        }
    }

    private val settle = Runnable {
        val key = pending ?: return@Runnable
        pending = null
        val stillDown = key in down
        val fire = press.settle(SystemClock.uptimeMillis(), stillDown)
        Log.d("GestureMate", "volume settle $key fire $fire stillDown $stillDown at ${SystemClock.uptimeMillis()}")
        if (fire) {
            // Exactly two presses: undo the first one's step, then the action.
            streamsToRestore(before, levels()).forEach { (stream, level) ->
                runCatching { audio.setStreamVolume(stream, level, 0) }
            }
            if (firstInIsland) refreshLevel()
            if (testing()) {
                GestureLab.report(Feature.VOLUME, hit = true, strength = 1f, up = key == KeyEvent.KEYCODE_VOLUME_UP)
            } else {
                onDouble(slotFor(key))
            }
        } else if (stillDown) {
            // The second press is being held: it's volume after all, ramping like a held key.
            startStepping(key, RAMP_EVERY_MS)
        }
    }

    /** Should key events be filtered at all? (Asked when settings change.) */
    fun wanted(): Boolean = testing() || !Prefs.paused(context) && (
        doubleSet(KeyEvent.KEYCODE_VOLUME_UP) || doubleSet(KeyEvent.KEYCODE_VOLUME_DOWN) ||
            (GesturePrefs.on(context, GesturePrefs.ISLAND_ON) && GesturePrefs.on(context, GesturePrefs.ISLAND_VOLUME))
        ) // paused: the volume keys are Android's again (but Try it still works, like the motion gestures)

    private fun doubleSet(key: Int) = testing() ||
        GesturePrefs.on(context, GesturePrefs.VOLUME_ON) && !GesturePrefs.action(context, slotFor(key)).isNone

    private fun levels(): Map<Int, Int> = STREAMS.mapNotNull { s -> runCatching { s to audio.getStreamVolume(s) }.getOrNull() }.toMap()

    /**
     * One volume step for [key]: in the island while it can show the level, else (a card opened
     * mid-hold) the way Android does it, panel and all.
     */
    private fun step(key: Int) {
        val up = key == KeyEvent.KEYCODE_VOLUME_UP
        if (islandReady()) {
            stepInIsland(up)
        } else {
            runCatching {
                audio.adjustSuggestedStreamVolume(
                    if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                    AudioManager.USE_DEFAULT_STREAM_TYPE,
                    AudioManager.FLAG_SHOW_UI,
                )
            }
        }
    }

    /** One step now, then more every [RAMP_EVERY_MS] while [key] stays down, after [after] ms. */
    private fun startStepping(key: Int, after: Long) {
        handler.removeCallbacks(ramp)
        stepping = key
        step(key)
        handler.postDelayed(ramp, after)
    }

    private fun slotFor(key: Int) =
        if (key == KeyEvent.KEYCODE_VOLUME_UP) GesturePrefs.VOLUME_UP_DOUBLE else GesturePrefs.VOLUME_DOWN_DOUBLE

    /** Returns true if the event was consumed. */
    fun onKeyEvent(event: KeyEvent): Boolean {
        val key = event.keyCode
        if (key != KeyEvent.KEYCODE_VOLUME_UP && key != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount > 0) return key in consumed
                down += key
                val allowed = shouldHandle()
                val normal = audio.mode == AudioManager.MODE_NORMAL
                val route = volumeRoute(allowed, normal, islandReady())
                if (!allowed || !normal || !doubleSet(key)) {
                    Log.d("GestureMate", "volume press $key plain route $route allowed $allowed normal $normal")
                    cancelRun()
                    if (route == VolumeRoute.PASS) return false
                    consumed += key
                    startStepping(key, RAMP_AFTER_MS)
                    return true
                }
                // When the key went down, not when it's handled: drawing the island's level can keep
                // the main thread busy while the next presses wait in line.
                val meaning = press.down(key, event.eventTime)
                Log.d("GestureMate", "volume press $key $meaning route $route at ${event.eventTime}")
                when (meaning) {
                    PressMeaning.FIRST -> {
                        handler.removeCallbacks(settle)
                        pending = null
                        before = levels()
                        firstInIsland = route == VolumeRoute.ISLAND
                        // Without the island, Android steps (and ramps a held key) natively.
                        if (!firstInIsland) return false
                        consumed += key
                        startStepping(key, RAMP_AFTER_MS)
                    }
                    PressMeaning.HOLD_BACK -> {
                        consumed += key
                        pending = key
                        handler.postDelayed(settle, WINDOW_MS)
                    }
                    PressMeaning.CATCH_UP -> {
                        handler.removeCallbacks(settle)
                        pending = null
                        consumed += key
                        step(key) // the press held back
                        startStepping(key, RAMP_AFTER_MS)
                    }
                    PressMeaning.VOLUME -> {
                        if (route == VolumeRoute.PASS) return false
                        consumed += key
                        startStepping(key, RAMP_AFTER_MS)
                    }
                }
                return true
            }
            KeyEvent.ACTION_UP -> {
                down -= key
                if (stepping == key) {
                    stepping = null
                    handler.removeCallbacks(ramp)
                }
                return consumed.remove(key)
            }
        }
        return false
    }

    /** Forget any run in progress: the next press starts afresh. */
    private fun cancelRun() {
        handler.removeCallbacks(settle)
        pending = null
        press.reset()
    }

    fun cancel() {
        cancelRun()
        stepping = null
        handler.removeCallbacks(ramp)
        down.clear()
    }
}

/** How long after a second press a third may come and make the run volume. */
private const val WINDOW_MS = 300L
private const val RAMP_AFTER_MS = 400L
private const val RAMP_EVERY_MS = 80L
/** The streams a volume key can move outside calls. */
private val STREAMS = listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION)
