package com.gesturemate.app.island

import android.app.PendingIntent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector

/** Live activities, most important first: the first one present takes the island. */
enum class IslandPriority { CALL_INCOMING, CALL, TIMER, NAVIGATION, TORCH, LIVE, MEDIA, CHARGING }

/** A button on an expanded card; [image] is an app's own icon for it (a music app's like or shuffle). */
class IslandAction(val label: String, val icon: ImageVector?, val image: ImageBitmap? = null, val run: () -> Unit)

enum class StreamKind { MEDIA, CAST, RING, ALARM }

/** One of the volume card's sliders. */
class StreamLevel(val kind: StreamKind, val fraction: Float, val set: (Float) -> Unit)

/** The ringer's mode (AudioManager.RINGER_MODE_*), and moving it on to the next. */
class Ringer(val mode: Int, val next: () -> Unit)

/** A volume the card can set: media on this phone, or a session's own on another device ([remote], Cast). */
class VolumeLevel(val fraction: Float, val remote: Boolean, val set: (Float) -> Unit)

/** The richer card an activity or peek draws when it knows what it is. */
sealed interface LiveDetail {
    /** [updatedAt] is SystemClock.elapsedRealtime() of [position], as PlaybackState reports it. */
    data class Media(
        val title: String,
        val artist: String?,
        val art: ImageBitmap?,
        val tint: Int?,
        val playing: Boolean,
        val position: Long,
        val speed: Float,
        val updatedAt: Long,
        val duration: Long,
        val seek: ((Long) -> Unit)?,
        /** Skips to the next (true) or previous (false) track; null when the player can't. */
        val skip: ((Boolean) -> Unit)? = null,
        /** Its volume, for the card's slider; null when it can't be set. */
        val volume: VolumeLevel? = null,
        /** Where it plays when that isn't the phone's speaker ("Pixel Buds"). */
        val output: String? = null,
    ) : LiveDetail

    /** Timer, stopwatch or recorder. [base] is wall-clock time (counts up from it, or down to it). */
    data class Clock(val kind: LiveKind, val base: Long?, val countDown: Boolean) : LiveDetail

    data class Call(val incoming: Boolean, val base: Long?) : LiveDetail

    /** The next turn: its arrow, how far it is, what to do, when you arrive and how long is left. */
    data class Navigation(
        val image: ImageBitmap?,
        val distance: String? = null,
        val instruction: String? = null,
        val arrive: String? = null,
        val left: String? = null,
    ) : LiveDetail

    data class Progress(val fraction: Float?) : LiveDetail

    data class Charging(val level: Int, val watts: Double?, val volts: Double?, val celsius: Double?, val fullIn: String?) :
        LiveDetail

    /**
     * The flashlight is on. [level] is the slider's place (0..1) among [max] brightness steps, null
     * when the flash only turns on and off; [set] moves it while the slider is dragged.
     */
    data class Torch(val level: Float?, val max: Int, val set: ((Float) -> Unit)?, val off: () -> Unit) : LiveDetail

    /**
     * Media volume, 0..1; [set] moves it while the level bar is dragged. Its card has a slider per
     * [streams] (media or Cast, ring, alarm) and the [ringer] chip.
     */
    data class Volume(
        val fraction: Float,
        val set: (Float) -> Unit,
        val streams: List<StreamLevel> = emptyList(),
        val ringer: Ringer? = null,
    ) : LiveDetail
}

/**
 * What the island shows for an activity or alert. [accent] is an ARGB colour; null uses the theme.
 * [image] is a picture that stands for the item (album art, a caller's photo, an app icon).
 */
/** The most buttons a card shows: the music card's previous, play and next, and two of the app's own. */
const val MAX_CARD_ACTIONS = 5

/** How many of a music app's own buttons (like, shuffle) its card shows. */
const val MAX_CUSTOM_MEDIA_ACTIONS = 2

data class IslandContent(
    val icon: ImageVector?,
    val text: String,
    val detail: String? = null,
    val progress: Float? = null,
    val accent: Long? = null,
    val image: ImageBitmap? = null,
    val app: String? = null,
    val live: LiveDetail? = null,
    val actions: List<IslandAction> = emptyList(),
    /** A live activity's short form for the compact pill ("5 min", "250 m"), when its app wrote one. */
    val short: String? = null,
    /** A notification peek's one short label for the compact pill (app, sender or what it's about). */
    val label: String? = null,
)

/** Something that lasts (music, a call, charging) until its source removes it. */
data class IslandActivity(
    val key: String,
    val priority: IslandPriority,
    val startedAt: Long,
    val content: IslandContent,
    val open: PendingIntent? = null,
)

/**
 * Something that passes: shown for [durationMs], then the island goes back to its activity.
 * An [expandable] alert (a notification peek) opens into a card on tap and stays while open;
 * [dismiss] removes its source (the notification) when it's swiped away.
 */
data class IslandAlert(
    val key: String,
    val content: IslandContent,
    val durationMs: Long,
    val expandable: Boolean = false,
    val open: PendingIntent? = null,
    val dismiss: (() -> Unit)? = null,
)
