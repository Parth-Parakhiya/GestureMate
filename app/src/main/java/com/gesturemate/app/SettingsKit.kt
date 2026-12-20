package com.gesturemate.app

import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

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

/**
 * One pick from search: the title of the row to show. Each pick is a new one, so picking the same
 * row again shows it again; once shown, the row coming back (scrolled away, or hidden and shown
 * by another setting) doesn't flash again.
 */
class Highlight(private val title: String) {
    private var shown = false

    fun wants(row: String) = !shown && row == title

    fun done() {
        shown = true
    }
}

/** The row search opened this page for, if any. Given by MainActivity to the page shown. */
val LocalHighlight = compositionLocalOf<Highlight?> { null }

/**
 * For a row titled [title]: when search opened the page for it, scrolls the row into view once and
 * flashes its background for a moment, the way Android's Settings shows a search result.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun searchHighlight(title: String): Modifier {
    val highlight = LocalHighlight.current
    if (highlight == null || !highlight.wants(title)) return Modifier
    val requester = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val room = with(LocalDensity.current) { 160.dp.toPx() }
    val flash = MaterialTheme.colorScheme.surfaceContainerHighest
    val color = remember { Animatable(flash.copy(alpha = 0f)) }
    LaunchedEffect(highlight) {
        delay(300) // the page slides in first
        // With room around it: well clear of the screen's edge and the navigation bar.
        requester.bringIntoView(Rect(0f, -room, size.width.toFloat(), size.height + room))
        color.animateTo(flash, tween(400))
        delay(700)
        color.animateTo(flash.copy(alpha = 0f), tween(400))
        highlight.done()
    }
    return Modifier
        .onSizeChanged { size = it }
        .bringIntoViewRequester(requester)
        .background(color.value, RoundedCornerShape(12.dp))
}
