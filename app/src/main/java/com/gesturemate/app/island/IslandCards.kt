package com.gesturemate.app.island

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** How much the closed pill squeezes while a finger rests on it. */
private const val PRESS_SCALE = 0.96f

/** The pill's size under a finger: squeezed while [held], and only when closed ([compact]). */
fun pressScale(held: Boolean, compact: Boolean): Float = if (held && compact) PRESS_SCALE else 1f

/** The letter shown for a caller without a photo, or null when the name has none (a number). */
fun monogram(name: String?): String? {
    val first = name?.trim()?.firstOrNull() ?: return null
    return if (first.isLetter()) first.uppercase() else null
}

private val CALL_GREEN = Color(0xFF6DD58C)
private val RECORDING_RED = Color(0xFFFF8A80)

/**
 * A timer, stopwatch or recorder, laid out like the Clock app's own live update: its icon and
 * name, the time in big digits, and the notification's buttons.
 */
@Composable
internal fun ColumnScope.ClockCard(c: IslandContent, l: LiveDetail.Clock, key: String, input: IslandInput) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val base = l.base ?: return
    val recording = l.kind == LiveKind.RECORDER
    val digits = if (recording) RECORDING_RED else c.readableAccent(scheme.primary)
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconWithRing(c, 24.dp, 18.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                c.text, style = type.titleSmall, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            c.detail?.takeIf { it != c.text }?.let {
                Text(
                    "  ·  $it", style = type.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            if (recording) {
                Spacer(Modifier.width(10.dp))
                RecordingDot()
            }
        }
        TickingText(
            base, l.countDown,
            type.displayMedium.copy(fontWeight = FontWeight.Normal),
            digits,
            Modifier.padding(top = 2.dp),
        )
    }
    if (c.actions.isNotEmpty()) {
        Spacer(Modifier.weight(1f))
        ActionRow(c, l, key, input)
        Spacer(Modifier.height(14.dp))
    }
}

/** A red dot that fades with each second while recording. */
@Composable
private fun RecordingDot() {
    val now = rememberWallClock()
    val alpha by animateFloatAsState(if ((now / 1000) % 2 == 0L) 1f else 0.35f, tween(450), label = "rec")
    Box(Modifier.size(10.dp).graphicsLayer { this.alpha = alpha }.clip(CircleShape).background(RECORDING_RED))
}

/**
 * A call: the caller's photo (or their initial) larger, their name, and the call's time as a
 * headline. While it rings, a soft ring pulses out from the photo.
 */
@Composable
internal fun ColumnScope.CallCard(c: IslandContent, l: LiveDetail.Call, key: String, input: IslandInput) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CallerPhoto(c, ringing = l.incoming)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(c.text, style = type.titleLarge, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val base = l.base
            if (base != null) {
                TickingText(base, false, type.headlineMedium, CALL_GREEN)
            } else {
                (c.detail?.takeIf { it != c.text } ?: c.app)?.let {
                    Text(it, style = type.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    if (c.actions.isNotEmpty()) {
        Spacer(Modifier.weight(1f))
        ActionRow(c, l, key, input)
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun CallerPhoto(c: IslandContent, ringing: Boolean) {
    val size = 64.dp
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (ringing) {
            val pulse = rememberInfiniteTransition(label = "ringing")
            val t by pulse.animateFloat(
                0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "pulse",
            )
            val grow by pulse.animateFloat(
                1f, 1.18f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "grow",
            )
            Box(
                Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = grow
                        scaleY = grow
                        alpha = 1f - t
                    }
                    .border(2.dp, CALL_GREEN, CircleShape),
            )
        }
        val image = c.image
        if (image != null) {
            Picture(image, Modifier.size(size), CircleShape)
        } else {
            Box(
                Modifier.size(size).clip(CircleShape).background(Color(0xFF1F3A29)),
                contentAlignment = Alignment.Center,
            ) {
                // Only a real name gets a letter, not "Incoming call" or the phone app's name.
                val letter = monogram(c.text.takeIf { it != c.detail && it != c.app })
                if (letter != null) {
                    Text(letter, style = MaterialTheme.typography.headlineMedium, color = CALL_GREEN)
                } else {
                    Icon(Icons.Rounded.Person, contentDescription = null, tint = CALL_GREEN, modifier = Modifier.size(32.dp))
                }
            }
        }
    }
}
