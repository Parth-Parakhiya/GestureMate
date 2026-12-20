package com.gesturemate.app

import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/** How often the panel re-reads its toggles' states, which can change from elsewhere. */
internal const val PANEL_STATE_POLL_MS = 400L

/**
 * Whether a drag of the strip toward its edge, released [offsetPx] in with [velocity] (px/s,
 * positive toward the edge), closes it: past 30 % of its [widthPx], or flung toward the edge.
 */
fun stripDismiss(offsetPx: Float, widthPx: Float, velocity: Float): Boolean =
    offsetPx >= 0.3f * widthPx || velocity >= 1000f

/** The live on/off state of each toggle, kept up to date while the panel is open. */
@Composable
internal fun rememberToggleStates(
    toggles: List<TapAction>,
    stateOf: (TapAction) -> Boolean?,
): SnapshotStateMap<TapAction, Boolean?> {
    val states = remember(toggles) {
        mutableStateMapOf<TapAction, Boolean?>().apply { toggles.forEach { put(it, stateOf(it)) } }
    }
    // Some switch a moment later (the torch), or from elsewhere (Quick Settings): keep up.
    LaunchedEffect(toggles) {
        while (true) {
            toggles.forEach { states[it] = stateOf(it) }
            delay(PANEL_STATE_POLL_MS)
        }
    }
    return states
}

/** What the strip shows, already trimmed to fit it. */
internal class StripContent(
    val toggles: List<TapAction>,
    val recents: List<PanelItem.App>,
    val shortcuts: List<PanelItem>,
    val columns: Int,
    val labels: Boolean,
) {
    val isEmpty get() = toggles.isEmpty() && recents.isEmpty() && shortcuts.isEmpty()
}

/**
 * The shortcuts panel as a narrow column against the edge it was opened from, level with the
 * thumb. It slides in, and closes on a tap outside, on Back, on a shortcut, or when dragged back
 * toward its edge.
 */
@Composable
internal fun PanelStrip(
    content: StripContent,
    side: Side,
    thumbY: Float?,
    visible: MutableTransitionState<Boolean>,
    stateOf: (TapAction) -> Boolean?,
    onToggle: (TapAction) -> Unit,
    onPick: (PanelItem) -> Unit,
    onEdit: () -> Unit,
    onSettings: (String) -> Unit,
    onClose: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val width = stripWidthDp(content.columns).dp
    val gap = STRIP_EDGE_GAP_DP.dp
    val insets = WindowInsets.safeDrawing
    val scope = rememberCoroutineScope()
    val noRipple = remember { MutableInteractionSource() }
    val closeLabel = stringResource(R.string.panel_close)
    // How far the strip is pushed toward its edge, in px; its full width plus the gap is hidden.
    val shift = remember { Animatable(Float.NaN) }
    val alpha = remember { Animatable(0f) }
    val widthPx = with(LocalDensity.current) { width.toPx() }

    Layout(
        content = {
            // Everything outside the strip: a tap here closes it and goes no further.
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = noRipple, indication = null) { onClose() }
                    .semantics {
                        contentDescription = closeLabel
                        role = Role.Button
                    },
            )
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = scheme.surfaceContainer,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .width(width)
                    .graphicsLayer {
                        val s = if (shift.value.isNaN()) size.width + gap.toPx() else shift.value
                        translationX = if (side == Side.RIGHT) s else -s
                        this.alpha = alpha.value
                    }
                    .draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { delta ->
                            val toward = if (side == Side.RIGHT) delta else -delta
                            if (!shift.value.isNaN()) {
                                scope.launch { shift.snapTo(max(0f, shift.value + toward)) }
                            }
                        },
                        onDragStopped = { velocity ->
                            val toward = if (side == Side.RIGHT) velocity else -velocity
                            if (stripDismiss(shift.value, widthPx, toward)) {
                                onClose()
                            } else {
                                shift.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 380f))
                            }
                        },
                    )
                    .testTag("panel_strip"),
            ) {
                StripColumn(content, stateOf, onToggle, onPick, onEdit, onSettings)
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true },
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val edge = gap.roundToPx()
        val top = (max(insets.getTop(this), 28.dp.roundToPx()) + edge).toFloat()
        val bottom = (max(insets.getBottom(this), 28.dp.roundToPx()) + edge).toFloat()
        val maxH = stripMaxHeight(h.toFloat(), top, bottom).roundToInt().coerceAtLeast(0)
        val minH = STRIP_MIN_HEIGHT_DP.dp.roundToPx().coerceAtMost(maxH)
        val outside = measurables[0].measure(Constraints.fixed(w, h))
        val strip = measurables[1].measure(Constraints(minHeight = minH, maxHeight = maxH))
        layout(w, h) {
            outside.place(0, 0)
            val x = if (side == Side.RIGHT) w - strip.width - edge else edge
            val y = stripTop(thumbY, strip.height.toFloat(), h.toFloat(), top, bottom)
            strip.place(x, y.roundToInt())
            // uiautomator can't see accessibility overlays, so the on-device checks read this.
            if (BuildConfig.DEBUG) {
                Log.d("GestureMate", "panel strip $x ${y.roundToInt()} ${x + strip.width} ${y.roundToInt() + strip.height}")
            }
        }
    }

    // Slides in from its edge; on close, slides back out (the window goes 220 ms later).
    val shown = visible.targetState
    val hiddenShift = with(LocalDensity.current) { (width + gap).toPx() }
    // Fading has its own effect: a drag that cuts the slide short must not stop the fade with it.
    LaunchedEffect(shown) {
        alpha.animateTo(if (shown) 1f else 0f, spring(dampingRatio = 1f, stiffness = 1600f))
    }
    LaunchedEffect(shown) {
        if (shift.value.isNaN()) shift.snapTo(hiddenShift)
        if (shown) {
            shift.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 380f))
        } else {
            shift.animateTo(hiddenShift, spring(dampingRatio = 0.6f, stiffness = 800f))
        }
    }
}

@Composable
private fun StripColumn(
    content: StripContent,
    stateOf: (TapAction) -> Boolean?,
    onToggle: (TapAction) -> Unit,
    onPick: (PanelItem) -> Unit,
    onEdit: () -> Unit,
    onSettings: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val cell = STRIP_COLUMN_DP.dp
    val count = content.toggles.size + content.recents.size + content.shortcuts.size
    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = (STRIP_PAD_DP / 2).dp)
                .semantics { collectionInfo = CollectionInfo(rowCount = count, columnCount = 1) },
        ) {
            if (content.isEmpty) {
                Text(
                    stringResource(R.string.panel_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(8.dp),
                )
            }
            var sections = 0
            if (content.toggles.isNotEmpty()) {
                sections++
                val states = rememberToggleStates(content.toggles, stateOf)
                Cells(content.toggles, content.columns) { action ->
                    val flip = {
                        if (action.isToggle) {
                            val was = states[action] == true
                            onToggle(action)
                            states[action] = stateOf(action)
                            toggled(view, !was)
                        } else {
                            onPick(PanelItem.Action(action))
                        }
                    }
                    StripToggle(action, states[action], content.labels, cell, flip) {
                        val page = longPressSettings(action)
                        if (page != null) {
                            panelHaptic(view, HapticFeedbackConstants.LONG_PRESS)
                            onSettings(page)
                        } else {
                            flip()
                        }
                    }
                }
            }
            if (content.recents.isNotEmpty()) {
                if (sections++ > 0) StripDivider()
                Cells(content.recents, content.columns) { ShortcutTile(it, content.labels, cell) { onPick(it) } }
            }
            if (content.shortcuts.isNotEmpty()) {
                if (sections > 0) StripDivider()
                Cells(content.shortcuts, content.columns) { ShortcutTile(it, content.labels, cell) { onPick(it) } }
            }
        }
        IconButton(onClick = onEdit) {
            Icon(
                Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.panel_edit),
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun <T> Cells(items: List<T>, columns: Int, cell: @Composable (T) -> Unit) {
    items.chunked(columns).forEach { row ->
        // A short last row starts at the left, as in a grid.
        Row(Modifier.fillMaxWidth()) { row.forEach { cell(it) } }
    }
}

@Composable
private fun StripDivider() {
    HorizontalDivider(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/** A toggle as a round button: filled when on. Wi-Fi and the like open Android's controls. */
@Composable
private fun StripToggle(
    action: TapAction,
    state: Boolean?,
    labels: Boolean,
    width: Dp,
    flip: () -> Unit,
    longPress: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val on = state == true
    val spec = spring<Color>(dampingRatio = 1f, stiffness = 1600f)
    val background by animateColorAsState(if (on) scheme.primary else scheme.surfaceContainerHighest, spec, label = "stripToggle")
    val foreground by animateColorAsState(if (on) scheme.onPrimary else scheme.onSurfaceVariant, spec, label = "stripToggleIcon")
    val label = stringResource(action.tileLabel)
    val stateText = stringResource(if (on) R.string.g_on else R.string.g_off)
    val press = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(width)
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                interactionSource = press,
                indication = null,
                role = if (action.isToggle) Role.Switch else Role.Button,
                hapticFeedbackEnabled = false,
                onLongClick = longPress,
                onClick = flip,
            )
            .padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                if (action.isToggle) {
                    toggleableState = ToggleableState(on)
                } else if (state != null) {
                    stateDescription = stateText
                }
            },
    ) {
        Box(
            Modifier
                .pressSqueeze(press)
                .size(52.dp)
                .clip(CircleShape)
                .background(background)
                .indication(press, ripple()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(action.icon, contentDescription = null, tint = foreground, modifier = Modifier.size(24.dp))
        }
        if (labels) {
            Spacer(Modifier.height(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}
