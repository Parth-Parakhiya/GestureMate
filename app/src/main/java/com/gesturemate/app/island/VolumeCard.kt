package com.gesturemate.app.island

import android.media.AudioManager
import com.gesturemate.app.R

/** The volume level's alert key; while its card is open, volume keys step the card. */
const val VOLUME_KEY = "volume"

/**
 * Can the island show the volume level now (rather than Android's panel)? Closed, yes; with a card
 * open, only when it's the volume card itself.
 */
fun volumeLevelShowable(expanded: Boolean, alertKey: String?): Boolean = !expanded || alertKey == VOLUME_KEY

/**
 * Whether the Volume action (from the panel or any gesture) opens the island's volume card: when
 * the island can show it. Otherwise Android's volume panel opens, as before.
 */
fun volumeActionOpensIslandCard(islandReady: Boolean): Boolean = islandReady

/** The ringer chip's next mode: Ring, then Vibrate, then Silent, then Ring again. */
fun nextRinger(mode: Int): Int = when (mode) {
    AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
    AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
    else -> AudioManager.RINGER_MODE_NORMAL
}

/** What a ringer-mode change does in the island. */
enum class RingerReaction { REFRESH_CARD, ALERT, NONE }

/**
 * An open volume card redraws its chip (the change often comes from its own Ring slider, a moment
 * after the drag); otherwise the ringer alert shows when that event is on.
 */
fun ringerReaction(cardOpen: Boolean, alertOn: Boolean): RingerReaction = when {
    cardOpen -> RingerReaction.REFRESH_CARD
    alertOn -> RingerReaction.ALERT
    else -> RingerReaction.NONE
}

/** Is a volume change for [streamType] the one the music card's slider shows? */
fun isMediaStream(streamType: Int): Boolean = streamType == AudioManager.STREAM_MUSIC

/** A volume card row's name. */
fun streamLabel(kind: StreamKind): Int = when (kind) {
    StreamKind.MEDIA -> R.string.island_stream_media
    StreamKind.CAST -> R.string.island_stream_cast
    StreamKind.RING -> R.string.island_stream_ring
    StreamKind.ALARM -> R.string.island_stream_alarm
}
