package com.gestura.app

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

/**
 * The building blocks every settings page shares, drawn the way Android 16 Settings draws them:
 * rows in rounded segments with small gaps, the group's outer corners rounded, switches with a
 * check or cross in the thumb.
 */

/** A switch for a settings row: display only, the row owns the click. */
@Composable
fun SettingsSwitch(checked: Boolean, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = null,
        enabled = enabled,
        thumbContent = { SwitchThumbIcon(checked) },
    )
}

/** The check or cross Android 16 shows in a switch's thumb. */
@Composable
fun SwitchThumbIcon(checked: Boolean) {
    Icon(
        if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
        contentDescription = null,
        modifier = Modifier.size(SwitchDefaults.IconSize),
    )
}

/** The haptic a settings switch gives when flipped (respects the user's touch-feedback setting). */
@Composable
fun rememberToggleHaptic(): (Boolean) -> Unit {
    val haptics = LocalHapticFeedback.current
    return remember(haptics) {
        { on -> haptics.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff) }
    }
}

/**
 * Lays its children out in a column and draws a rounded segment behind each one, with the
 * Material gap between them; the group's own corners are rounded by the clip. Children with no
 * height (a row that's hidden) get no segment.
 */
@Composable
fun SegmentedColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val color = MaterialTheme.colorScheme.surfaceContainer
    var segments by remember { mutableStateOf(emptyList<Pair<Int, Int>>()) }
    Layout(
        content = content,
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .drawBehind {
                val corner = CornerRadius(4.dp.toPx())
                segments.forEach { (top, bottom) ->
                    drawRoundRect(color, Offset(0f, top.toFloat()), Size(size.width, (bottom - top).toFloat()), corner)
                }
            },
    ) { measurables, constraints ->
        val gap = ListItemDefaults.SegmentedGap.roundToPx()
        val loose = constraints.copy(minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val shown = placeables.filter { it.height > 0 }
        val height = shown.sumOf { it.height } + gap * (shown.size - 1).coerceAtLeast(0)
        layout(constraints.maxWidth, height) {
            val placed = ArrayList<Pair<Int, Int>>(shown.size)
            var y = 0
            placeables.forEach { p ->
                p.place(0, y)
                if (p.height > 0) {
                    placed += y to y + p.height
                    y += p.height + gap
                }
            }
            if (placed != segments) segments = placed
        }
    }
}
