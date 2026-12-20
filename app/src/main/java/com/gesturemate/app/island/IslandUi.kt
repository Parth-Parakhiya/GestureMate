package com.gesturemate.app.island

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.runtime.CompositionLocalProvider
import com.gesturemate.app.ISLAND_PILL_FONT_CAP
import com.gesturemate.app.cappedDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.gesturemate.app.R
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop

/** True while the "Fit to camera" sheet is open: the island outlines where it thinks the camera is. */
object IslandFitPreview {
    val active = mutableStateOf(false)
}

/** The tallest expanded card body below the compact pill's band; the window is sized for it. */
internal val EXPANDED_BODY = MAX_CARD_BODY_DP.dp

/** The widget card's body: as tall as any card gets. */
private val WIDGET_BODY = EXPANDED_BODY

private val ICON_BOX = 24.dp
private val INNER_GAP = 8.dp
private val BARS_WIDTH = 22.dp
private val LEVEL_WIDTH = 104.dp

/** The compact pill keeps this far from the screen's sides. */
private val PILL_EDGE = 12.dp

/** A live activity's compact pill is at most this share of the screen's width. */
private const val ACTIVITY_WIDTH_PERCENT = 56
/** A notification peek's pill reaches at most this far either side of the camera. */
private val PEEK_SIDE_MAX = 96.dp

/** Material 3 Expressive-like spatial spring for size, position and corners. */
private val spatial = spring<Int>(dampingRatio = 0.8f, stiffness = 380f)

/** Fast effects spring for content fades. */
private fun <T> effects() = spring<T>(stiffness = 1500f)

private const val GREEN = 0xFF6DD58C.toInt()

private sealed interface Mode {
    data object Idle : Mode
    /** [activity]: a live activity shows its short form only; the rest is for the expanded card. */
    data class Compact(val content: IslandContent, val key: String, val activity: Boolean) : Mode
    data class Expanded(val content: IslandContent, val key: String) : Mode
    data object Widget : Mode
    /** Every activity and widget, one card each, top to bottom. */
    data class Stack(val cards: List<StackCard>) : Mode
}

private fun modeOf(view: IslandState.View): Mode = when {
    view.expanded && view.stackOpen -> Mode.Stack(view.stack)
    view.expanded && view.widgetOpen -> Mode.Widget
    view.expanded && view.alert?.expandable == true -> Mode.Expanded(view.alert.content, "peek:" + view.alert.key)
    view.expanded && view.main != null -> Mode.Expanded(view.main.content, "activity:" + view.main.key)
    view.alert != null -> Mode.Compact(view.alert.content, "alert:" + view.alert.key, activity = false)
    view.main != null -> Mode.Compact(view.main.content, "activity:" + view.main.key, activity = true)
    else -> Mode.Idle
}

/** What the compact pill shows on the far side of the camera. */
internal sealed interface Trailing {
    data class Words(val text: String, val accent: Boolean) : Trailing
    data class Ticking(val base: Long, val countDown: Boolean) : Trailing
    data class Bars(val playing: Boolean) : Trailing
    /** A level bar the finger can drag (volume). */
    data class Level(val fraction: Float, val set: (Float) -> Unit) : Trailing
    /** Nothing beyond the camera: the leading side says it all. */
    data object Empty : Trailing
}

/** Leading side: the picture or icon, plus a title for plain alerts with a detail. */
internal class Compact(val title: String?, val trailing: Trailing)

internal fun compactOf(c: IslandContent, activity: Boolean): Compact {
    // The app's own short form ("5 min", "250 m") reads best in a chip; the card has the rest.
    val short = c.short?.oneLine()
    val text = c.text.oneLine()
    return when (val l = c.live) {
        is LiveDetail.Media -> Compact(null, Trailing.Bars(l.playing))
        is LiveDetail.Clock -> Compact(null, l.base?.let { Trailing.Ticking(it, l.countDown) } ?: Trailing.Words(short ?: text, false))
        is LiveDetail.Call ->
            if (!l.incoming && l.base != null) Compact(null, Trailing.Ticking(l.base, false)) else Compact(null, Trailing.Words(text, false))
        is LiveDetail.Navigation -> Compact(null, Trailing.Words(short ?: text, true))
        is LiveDetail.Progress ->
            Compact(null, Trailing.Words(short ?: l.fraction?.let { "${(it * 100).roundToInt()}%" } ?: text, true))
        // The ring shows the level; the status bar already shows the number.
        is LiveDetail.Charging -> Compact(null, Trailing.Empty)
        is LiveDetail.Volume -> Compact(null, Trailing.Level(l.fraction, l.set))
        is LiveDetail.Torch -> Compact(null, Trailing.Words(short ?: text, true))
        null -> when {
            // A notification peek: its icon, and one short label; the card has the message.
            c.label != null -> Compact(null, Trailing.Words(c.label.oneLine(), false))
            activity -> Compact(null, Trailing.Words(short ?: text, false))
            c.detail != null -> Compact(text, Trailing.Words(c.detail.oneLine(), c.image == null))
            else -> Compact(null, Trailing.Words(text, false))
        }
    }
}

/** A message's lines run together for a one-line pill. */
private fun String.oneLine(): String = replace(Regex("\\s*\\n\\s*"), " ").trim()

/** A clock's text at a given moment; count-downs round up so "0:01" shows until the very end. */
private fun clockText(base: Long, countDown: Boolean, now: Long): String {
    val ms = clockMs(base, countDown, now)
    return formatClock(if (countDown && ms > 0) ms + 999 else ms)
}

internal val Tabular = TextStyle(fontFeatureSettings = "tnum")

/**
 * The island, drawn in a full-width window whose top-left is the screen's top-left. The pill's
 * on-screen bounds go to [onPillBounds] so the touch window can follow it (null when idle).
 * Buttons and seek bars register themselves in [input] so the touch window can find them.
 */
@Composable
internal fun IslandUi(view: IslandState.View, geo: IslandGeometry, input: IslandInput, onPillBounds: (Box?) -> Unit) {
    val density = LocalDensity.current
    fun Dp.px() = with(density) { roundToPx() }
    val mode = modeOf(view)
    val style = MaterialTheme.typography.labelLarge
    // The pill's text keeps its size at any font scale (it fits a fixed height around the camera),
    // so it's measured and drawn with the font scale capped.
    val pillDensity = cappedDensity(density, ISLAND_PILL_FONT_CAP)
    val fonts = LocalFontFamilyResolver.current
    val direction = LocalLayoutDirection.current
    val measurer = remember(pillDensity, fonts, direction) { TextMeasurer(fonts, pillDensity, direction) }
    fun textWidth(s: String, st: TextStyle = style) = measurer.measure(s, st, maxLines = 1).size.width

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = constraints.maxWidth
        val h = geo.compactHeight
        val gap = if (geo.hasCutout) geo.idleWidth else INNER_GAP.px()
        val pad = max(INNER_GAP.px(), (h - ICON_BOX.px()) / 2)

        // Targets for this state, in px; the spring animates toward them.
        var left: Int
        var top: Int
        var width: Int
        var height: Int
        var radius: Int
        var leadW = 0
        var titleMax = 0
        var card = Color.Black
        // A peek's label shows only if at least half of it fits; otherwise the icon stands alone.
        fun peekCapOf() = peekCap(gap, PEEK_SIDE_MAX.px(), screenW, geo.maxWidth)
        fun specOf(m: Mode.Compact, reserve: Int): Compact {
            val s = compactOf(m.content, m.activity)
            val words = s.trailing as? Trailing.Words
            if (m.activity || m.content.label == null || words == null) return s
            val budget = pillSides(0, Int.MAX_VALUE / 4, gap, geo.slot, geo.centerX, screenW - reserve, peekCapOf(), PILL_EDGE.px()).side
            val room = budget - INNER_GAP.px() - pad
            return if (labelFits(textWidth(words.text), room)) s else Compact(s.title, Trailing.Empty)
        }
        // The second activity sits in a circle to the right of the pill; keep room for it.
        val second = view.second?.takeIf { mode is Mode.Compact && view.alert == null }
        when (mode) {
            Mode.Idle -> {
                width = geo.idleWidth
                height = if (geo.hasCutout) geo.idleHeight else 0
                left = geo.centerX - width / 2
                top = geo.centerY - height / 2
                radius = height / 2
            }
            is Mode.Compact -> {
                val reserve = if (second != null) geo.slot / 2 + h else 0
                val spec = specOf(mode, reserve)
                val leadWant = pad + ICON_BOX.px() + (spec.title?.let { INNER_GAP.px() + textWidth(it) } ?: 0) + INNER_GAP.px()
                val trailContent = when (val t = spec.trailing) {
                    // Digits are tabular, so a zeroed copy measures every value a number will take:
                    // the pill keeps its width as a distance, a percentage or a clock changes.
                    is Trailing.Words -> textWidth(zeroDigits(t.text), style.merge(Tabular))
                    is Trailing.Ticking -> textWidth(
                        zeroDigits(clockText(t.base, t.countDown, System.currentTimeMillis())),
                        style.merge(Tabular),
                    ) + 2.dp.px()
                    is Trailing.Bars -> BARS_WIDTH.px()
                    is Trailing.Level -> LEVEL_WIDTH.px()
                    Trailing.Empty -> 0
                }
                val trailWant = if (spec.trailing == Trailing.Empty) 0 else INNER_GAP.px() + trailContent + pad
                // Balanced around the camera and never past the screen's edges: long words truncate.
                // An activity stays up, so it leaves the status bar's clock and battery in view; a
                // notification peek is one short label, so it stays near the camera too.
                val cap = when {
                    mode.activity -> minOf(geo.maxWidth, screenW * ACTIVITY_WIDTH_PERCENT / 100)
                    mode.content.label != null -> peekCapOf()
                    else -> geo.maxWidth
                }
                val sides = pillSides(leadWant, trailWant, gap, geo.slot, geo.centerX, screenW - reserve, cap, PILL_EDGE.px())
                leadW = sides.side
                titleMax = sides.side - pad - ICON_BOX.px() - 2 * INNER_GAP.px()
                width = sides.width
                height = h
                left = sides.left
                top = geo.centerY - h / 2
                radius = h / 2
            }
            Mode.Widget -> {
                width = geo.maxWidth
                height = h + WIDGET_BODY.px()
                val edge = 16.dp.px()
                left = (geo.centerX - width / 2).coerceIn(edge, max(edge, screenW - width - edge))
                top = geo.centerY - h / 2
                radius = 32.dp.px()
                card = MaterialTheme.colorScheme.surfaceContainer
            }
            is Mode.Stack -> {
                width = geo.maxWidth
                height = max(h, input.stackShown)
                val edge = 16.dp.px()
                left = (geo.centerX - width / 2).coerceIn(edge, max(edge, screenW - width - edge))
                top = geo.centerY - h / 2
                radius = 32.dp.px()
                // Each card has its own colour; the gaps between them show what is underneath.
                card = Color.Transparent
            }
            is Mode.Expanded -> {
                width = geo.maxWidth
                height = h + cardBodyDp(mode.content).dp.px()
                val edge = 16.dp.px()
                left = (geo.centerX - width / 2).coerceIn(edge, max(edge, screenW - width - edge))
                top = geo.centerY - h / 2
                radius = 32.dp.px()
                card = cardColor(mode.content, MaterialTheme.colorScheme.surfaceContainer)
            }
        }
        val aLeft by animateIntAsState(left, spatial, label = "left")
        val aTop by animateIntAsState(top, spatial, label = "top")
        val aWidth by animateIntAsState(width, spatial, label = "width")
        val aHeight by animateIntAsState(height, spatial, label = "height")
        val aRadius by animateIntAsState(radius, spatial, label = "radius")
        val aCard by animateColorAsState(card, spring(stiffness = 380f), label = "card")

        // Idle, the island takes touches only when a widget is set (a tap opens it), over the
        // camera's shape or, with no cutout to wrap, a small area around where the pill grows.
        val idleTouch = if (view.widget) {
            val w = max(geo.idleWidth, 72.dp.px())
            val ih = max(geo.idleHeight, h)
            Box(geo.centerX - w / 2, max(0, geo.centerY - ih / 2), geo.centerX + w / 2, max(0, geo.centerY - ih / 2) + ih)
        } else {
            null
        }
        LaunchedEffect(mode is Mode.Idle, idleTouch) { if (mode is Mode.Idle) onPillBounds(idleTouch) }

        // The touch window covers the pill, and the circle beside it when there is one (a tap on the
        // circle brings that activity to the pill). The draw window's top-left is the screen's.
        val circleLeft = aLeft + aWidth + geo.slot / 2
        // The open stack takes its own touches in the draw window; the touch window keeps the band.
        if (mode !is Mode.Idle) {
            SideEffect {
                val right = if (second != null) circleLeft + h else aLeft + aWidth
                val stack = mode is Mode.Stack
                input.stackBox = if (stack) Box(aLeft, aTop, aLeft + aWidth, aTop + aHeight) else null
                onPillBounds(Box(aLeft, aTop, right, aTop + if (stack) h else aHeight))
            }
        } else {
            SideEffect { input.stackBox = null }
        }
        DisposableEffect(second != null, circleLeft, aTop) {
            if (second != null) {
                input.targets.set(HitTargets.Button(SECOND_ID, Box(circleLeft, aTop, circleLeft + h, aTop + h)) { input.cycle(1) })
            } else {
                input.targets.remove(SECOND_ID)
            }
            onDispose { input.targets.remove(SECOND_ID) }
        }

        // A sideways drag pulls the content after the finger, with growing resistance; let go and it springs back.
        val dragging = input.dragX != 0f
        val follow by animateFloatAsState(
            rubberBand(input.dragX, DRAG_LIMIT.px().toFloat()),
            if (dragging) snap() else spring(dampingRatio = 0.75f, stiffness = 700f),
            label = "follow",
        )

        // A finger on the closed pill squeezes it a little; it springs back on release.
        val held = pressScale(input.held, mode is Mode.Compact)
        val squeeze by animateFloatAsState(
            held,
            if (held < 1f) spring(stiffness = 1400f) else spring(dampingRatio = 0.45f, stiffness = 600f),
            label = "squeeze",
        )

        val scheme = MaterialTheme.colorScheme
        Box(
            Modifier
                .offset { IntOffset(aLeft, aTop) }
                .size(with(density) { aWidth.toDp() }, with(density) { aHeight.toDp() })
                .graphicsLayer {
                    scaleX = squeeze
                    scaleY = squeeze
                }
                .clip(RoundedCornerShape(with(density) { aRadius.toDp() }))
                .background(aCard),
        ) {
            AnimatedContent(
                targetState = mode,
                contentKey = {
                    when (it) {
                        Mode.Idle -> "idle"
                        Mode.Widget -> "widget"
                        is Mode.Stack -> "stack"
                        is Mode.Compact -> it.key
                        is Mode.Expanded -> "expanded:" + it.key
                    }
                },
                transitionSpec = {
                    // Between activities, the old one slides out the way the finger went and the new one follows it in.
                    val dir = input.switchDir
                    if (dir != 0 && initialState.isActivity() && targetState.isActivity()) {
                        val slide = spring(dampingRatio = 0.85f, stiffness = 500f, visibilityThreshold = IntOffset(1, 1))
                        (slideInHorizontally(slide) { it * dir / 3 } + fadeIn(effects())) togetherWith
                            (slideOutHorizontally(slide) { -it * dir / 3 } + fadeOut(effects()))
                    } else {
                        fadeIn(effects()) togetherWith fadeOut(effects())
                    }
                },
                label = "island-content",
                modifier = Modifier.graphicsLayer { translationX = follow },
            ) { m ->
                // Content blurs in and out while the shape morphs, like Pixel's own surfaces.
                val blur by transition.animateDp(label = "blur") { if (it == EnterExitState.Visible) 0.dp else 12.dp }
                Box(Modifier.fillMaxSize().blur(blur)) {
                    when (m) {
                        Mode.Idle -> Unit
                        // Its own target id: a stack card for the same widget can be fading out meanwhile.
                        Mode.Widget -> input.widgets.firstOrNull()?.let { (ref, _) ->
                            WidgetCard(ref.id, "widget", with(density) { h.toDp() }, input)
                        }
                        is Mode.Stack -> StackContent(m.cards, h, input)
                        is Mode.Compact -> CompositionLocalProvider(LocalDensity provides pillDensity) {
                            CompactContent(
                                m.content, specOf(m, if (second != null) geo.slot / 2 + h else 0),
                                with(density) { pad.toDp() }, with(density) { (leadW + gap).toDp() },
                                with(density) { titleMax.coerceAtLeast(0).toDp() }, m.key, input,
                            )
                        }
                        is Mode.Expanded -> ExpandedContent(m.content, m.key, with(density) { h.toDp() }, input)
                    }
                }
            }
        }

        if (IslandFitPreview.active.value && geo.hasCutout) {
            Box(
                Modifier
                    .offset { IntOffset(geo.centerX - geo.idleWidth / 2, geo.centerY - geo.idleHeight / 2) }
                    .size(with(density) { geo.idleWidth.toDp() }, with(density) { geo.idleHeight.toDp() })
                    .border(2.dp, scheme.primary, RoundedCornerShape(50)),
            )
        }

        // The activity a left swipe would bring, as a detached circle beside the pill.
        AnimatedVisibility(
            visible = second != null,
            enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium)) + fadeIn(effects()),
            exit = scaleOut(effects()) + fadeOut(effects()),
            modifier = Modifier.offset { IntOffset(circleLeft, aTop) },
        ) {
            val c = (second ?: view.second)?.content
            val pressed by animateFloatAsState(if (input.pressed == SECOND_ID) 0.9f else 1f, spring(stiffness = 1500f), label = "second-press")
            Box(
                Modifier
                    .size(with(density) { h.toDp() })
                    .graphicsLayer { scaleX = pressed; scaleY = pressed }
                    .clip(CircleShape)
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                val image = c?.image
                if (image != null) {
                    Picture(image, Modifier.size(with(density) { (h * 0.7f).toDp() }), CircleShape)
                } else {
                    c?.icon?.let { Icon(it, null, tint = c.readableAccent(scheme.primary), modifier = Modifier.size(18.dp)) }
                }
            }
        }

        // Page dots under the island while dragging between activities and for a moment after a switch.
        var dotsRecent by remember { mutableStateOf(false) }
        LaunchedEffect(input.switchedAt) {
            if (input.switchedAt == 0L) return@LaunchedEffect
            dotsRecent = true
            delay(DOTS_MS)
            dotsRecent = false
        }
        val dots = view.count.coerceAtMost(MAX_DOTS)
        val showDots = view.count >= 2 && view.alert == null && !view.widgetOpen && mode !is Mode.Idle && (dragging || dotsRecent)
        val dotsWidth = (DOTS_PAD * 2 + DOT * dots + DOT_GAP * (dots - 1)).px()
        AnimatedVisibility(
            visible = showDots,
            enter = fadeIn(effects()),
            exit = fadeOut(tween(300)),
            modifier = Modifier.offset { IntOffset(geo.centerX - dotsWidth / 2, aTop + aHeight + 6.dp.roundToPx()) },
        ) {
            PageDots(dots, view.index.coerceAtMost(dots - 1))
        }
    }
}

private const val SECOND_ID = "island:second"
private val DRAG_LIMIT = 28.dp
private const val DOTS_MS = 1500L
private const val MAX_DOTS = 6
private val DOT = 6.dp
private val DOT_GAP = 5.dp
private val DOTS_PAD = 7.dp

private fun Mode.isActivity(): Boolean =
    (this is Mode.Compact && activity) || (this is Mode.Expanded && key.startsWith("activity:"))

/** Where the island is among its activities: the current dot is bright, the rest dim. */
@Composable
private fun PageDots(count: Int, index: Int) {
    Row(
        Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.85f)).padding(horizontal = DOTS_PAD, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(DOT_GAP),
    ) {
        repeat(count) { i ->
            val color by animateColorAsState(if (i == index) Color.White else Color.White.copy(alpha = 0.35f), effects(), label = "dot")
            Box(Modifier.size(DOT).clip(CircleShape).background(color))
        }
    }
}

private fun IslandContent.accentColor(fallback: Color): Color = accent?.let { Color(it) } ?: fallback

/** The accent, unless it is too dark to read on black (album art can be). */
internal fun IslandContent.readableAccent(fallback: Color): Color =
    accent?.let { Color(it) }?.takeIf { it.luminance() > 0.12f } ?: fallback

/** The expanded card's colour: from the album art, green for charging, the app's colour, else the theme. */
private fun cardColor(c: IslandContent, fallback: Color): Color = when (val l = c.live) {
    is LiveDetail.Media -> l.tint?.let { Color(cardTint(it)) } ?: fallback
    is LiveDetail.Charging -> Color(cardTint(GREEN))
    else -> c.accent?.let { Color(cardTint(it.toInt())) } ?: fallback
}

internal fun IslandContent.pictureShape(): Shape = if (live is LiveDetail.Media) RoundedCornerShape(25) else CircleShape

@Composable
internal fun Picture(image: ImageBitmap, modifier: Modifier, shape: Shape) {
    Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.clip(shape))
}

@Composable
internal fun IconWithRing(c: IslandContent, box: Dp, icon: Dp) {
    val tint = when {
        c.live is LiveDetail.Clock && c.live.kind == LiveKind.RECORDER -> Color(0xFFFF8A80)
        c.live is LiveDetail.Call -> Color(GREEN)
        else -> c.readableAccent(MaterialTheme.colorScheme.primary)
    }
    Box(Modifier.size(box), contentAlignment = Alignment.Center) {
        c.progress?.let { p ->
            CircularProgressIndicator(
                progress = { p.coerceIn(0f, 1f) },
                modifier = Modifier.size(box),
                color = tint,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeWidth = box / 10,
                gapSize = 0.dp,
            )
        }
        c.icon?.let { Icon(it, contentDescription = null, tint = tint, modifier = Modifier.size(icon)) }
    }
}

@Composable
private fun Leading(c: IslandContent, size: Dp) {
    val image = c.image
    if (image != null && c.progress == null) {
        Picture(image, Modifier.size(size), c.pictureShape())
    } else {
        IconWithRing(c, size, if (c.progress != null) size * 0.58f else size * 0.75f)
    }
}

/** Seconds that tick only while this is on screen. */
@Composable
internal fun rememberWallClock(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000 - value % 1000)
        }
    }
    return now
}

@Composable
internal fun TickingText(base: Long, countDown: Boolean, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val now = rememberWallClock()
    Text(clockText(base, countDown, now), style = style.merge(Tabular), color = color, maxLines = 1, modifier = modifier)
}

/**
 * Little level bars that dance while music plays and rest when it pauses. Paused, nothing
 * animates at all, so a paused song costs no frames.
 */
@Composable
private fun Bars(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    if (playing) DancingBars(color, modifier) else DrawBars(List(4) { 0.2f }, color, modifier)
}

/** Steps about 12 times a second rather than every frame: it reads the same, for far fewer frames. */
@Composable
private fun DancingBars(color: Color, modifier: Modifier) {
    val levels by produceState(barLevels(0)) {
        val start = SystemClock.uptimeMillis()
        while (true) {
            value = barLevels(SystemClock.uptimeMillis() - start)
            delay(BAR_STEP_MS)
        }
    }
    DrawBars(levels, color, modifier)
}

private const val BAR_STEP_MS = 83L

@Composable
private fun DrawBars(levels: List<Float>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val n = levels.size
        val w = size.width / (n * 2 - 1)
        levels.forEachIndexed { i, level ->
            val bh = size.height * level
            drawRoundRect(
                color,
                topLeft = androidx.compose.ui.geometry.Offset(i * 2 * w, (size.height - bh) / 2),
                size = androidx.compose.ui.geometry.Size(w, bh),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2),
            )
        }
    }
}

@Composable
private fun CompactContent(c: IslandContent, spec: Compact, pad: Dp, trailingStart: Dp, titleMax: Dp, key: String, input: IslandInput) {
    val style = MaterialTheme.typography.labelLarge
    val scheme = MaterialTheme.colorScheme
    val accent = c.readableAccent(scheme.primary)
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.align(Alignment.CenterStart).padding(start = pad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Leading(c, ICON_BOX)
            spec.title?.let {
                Spacer(Modifier.width(INNER_GAP))
                Text(
                    it, style = style, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = titleMax),
                )
            }
        }
        // Hugs the right edge, like the icon hugs the left.
        val end = Modifier.align(Alignment.CenterEnd).padding(start = trailingStart + INNER_GAP, end = pad)
        when (val t = spec.trailing) {
            is Trailing.Words -> Text(
                t.text,
                style = style.merge(Tabular),
                color = if (t.accent) accent else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = end,
            )
            is Trailing.Ticking -> TickingText(t.base, t.countDown, style, accent, end)
            is Trailing.Bars -> Bars(t.playing, accent, end.size(BARS_WIDTH, 14.dp))
            is Trailing.Level -> LevelBar(t, "$key:level", accent, input, end.size(LEVEL_WIDTH, 24.dp))
            Trailing.Empty -> Unit
        }
    }
}

/** A thick rounded level, filled from the left; dragging it moves the level as the finger goes. */
@Composable
private fun LevelBar(t: Trailing.Level, id: String, color: Color, input: IslandInput, modifier: Modifier) {
    val set by rememberUpdatedState(t.set)
    DisposableEffect(id) { onDispose { input.targets.remove(id) } }
    val dragging = input.seeking?.takeIf { it.first == id }?.second
    val shown by animateFloatAsState(dragging ?: t.fraction, spring(stiffness = 1500f), label = "level")
    val track = Color.White.copy(alpha = 0.22f)
    Canvas(
        modifier.onGloballyPositioned { coords ->
            input.targets.set(HitTargets.Seek(id, coords.box(), live = true) { f -> set(f) })
        },
    ) {
        val bh = 8.dp.toPx()
        val top = (size.height - bh) / 2
        val r = androidx.compose.ui.geometry.CornerRadius(bh / 2)
        drawRoundRect(track, topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(size.width, bh), cornerRadius = r)
        val w = (size.width * shown).coerceAtLeast(if (shown > 0f) bh else 0f)
        if (w > 0f) drawRoundRect(color, topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(w, bh), cornerRadius = r)
    }
}

@Composable
private fun ExpandedContent(c: IslandContent, key: String, band: Dp, input: IslandInput) {
    Column(Modifier.fillMaxSize().padding(top = band)) {
        when (val l = c.live) {
            is LiveDetail.Media -> MediaCard(c, l, key, input)
            is LiveDetail.Charging -> ChargingCard(l)
            is LiveDetail.Torch -> TorchCard(c, l, key, input)
            is LiveDetail.Navigation -> NavCard(c, l, key, input)
            is LiveDetail.Volume -> VolumeCard(l, key, input)
            is LiveDetail.Clock -> if (l.base != null) ClockCard(c, l, key, input) else GeneralCard(c, l, key, input)
            is LiveDetail.Call -> CallCard(c, l, key, input)
            else -> GeneralCard(c, l, key, input)
        }
    }
}

// ---- the stack ------------------------------------------------------------------------

/** Space between the stack's cards. */
private val STACK_GAP = STACK_GAP_DP.dp
/** An upward drag the list can't scroll closes the stack past this. */
private val STACK_CLOSE_DRAG = 48.dp
/** Below a widget, inside its card. */
private val WIDGET_BOTTOM = WIDGET_BOTTOM_DP.dp

/**
 * The open stack: one full-width card per activity and widget, the first joined to the camera
 * band ([band] px). It scrolls when it is taller than its window; an upward drag it can't scroll
 * closes it. Any touch or scroll keeps it open a while longer.
 */
@Composable
private fun StackContent(cards: List<StackCard>, band: Int, input: IslandInput) {
    val density = LocalDensity.current
    val list = rememberLazyListState()
    val threshold = with(density) { STACK_CLOSE_DRAG.toPx() }
    val closer = remember(input, threshold) { StackCloser(threshold) { input.closeStack("drag") } }
    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.drop(1).collect { input.poke() }
    }
    val close = stringResource(R.string.s8_stack_close)
    LazyColumn(
        state = list,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(closer) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    closer.reset()
                }
            }
            .nestedScroll(closer)
            .semantics {
                customActions = listOf(CustomAccessibilityAction(close) { input.closeStack("talkback"); true })
            },
        verticalArrangement = Arrangement.spacedBy(STACK_GAP),
    ) {
        itemsIndexed(cards, key = { _, c -> if (c is StackCard.Live) "live:" + c.key else "widget:" + (c as StackCard.Widget).id }) { i, c ->
            val px = stackCardPx(c, i == 0, band, density.density, input.widgets) ?: return@itemsIndexed
            val height = with(density) { px.toDp() }
            val top = with(density) { (if (i == 0) band else STACK_CARD_TOP_DP.dp.roundToPx()).toDp() }
            when (c) {
                is StackCard.Live -> StackLiveCard(c.activity, height, top, i + 1, cards.size, input)
                is StackCard.Widget -> StackWidgetCard(c.id, height, top, i + 1, cards.size, input)
            }
        }
    }
}

/** A live activity's card in the stack, as it looks alone; a tap opens its app. */
@Composable
private fun StackLiveCard(a: IslandActivity, height: Dp, top: Dp, place: Int, count: Int, input: IslandInput) {
    val c = a.content
    val label = stringResource(R.string.s8_card_of, c.text, place, count)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(32.dp))
            .background(cardColor(c, MaterialTheme.colorScheme.surfaceContainer))
            .clickable(remember { MutableInteractionSource() }, indication = null) { input.openCard(a.key) }
            .semantics { contentDescription = label }
            .logStackCard(a.priority.name),
    ) {
        // "stack:", not "activity:": the same activity's lone card can be fading in meanwhile.
        ExpandedContent(c, "stack:" + a.key, top, input)
    }
}

/** A widget's card in the stack; its touches go to the widget. */
@Composable
private fun StackWidgetCard(id: Int, height: Dp, top: Dp, place: Int, count: Int, input: IslandInput) {
    val info = input.widgets.firstOrNull { it.first.id == id }?.second ?: return
    val context = LocalContext.current
    val name = remember(info) { runCatching { info.loadLabel(context.packageManager) }.getOrNull().orEmpty() }
    val label = stringResource(R.string.s8_card_of, stringResource(R.string.s8_card_widget, name), place, count)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(32.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .semantics { contentDescription = label }
            .logStackCard("WIDGET"),
    ) {
        WidgetCard(id, "widget:$id", top, input)
    }
}

/**
 * Debug builds: logs where a stack card's top is on screen (its kind only, no text) whenever it
 * moves, so the on-device check can test the stack's layout (uiautomator can't see overlays).
 */
@Composable
private fun Modifier.logStackCard(kind: String): Modifier {
    if (!com.gesturemate.app.BuildConfig.DEBUG) return this
    val last = remember { IntArray(1) { Int.MIN_VALUE } }
    return onGloballyPositioned {
        val y = it.boundsInWindow().top.roundToInt()
        if (y != last[0]) {
            last[0] = y
            android.util.Log.d("GestureMate", "stack card $kind top=$y")
        }
    }
}

/**
 * Closes the stack on an upward drag the list can't scroll (see [stackClosesOnDrag]); [reset] at
 * the start of each touch.
 */
private class StackCloser(private val threshold: Float, private val close: () -> Unit) : NestedScrollConnection {
    private var consumedUp = 0f
    private var overscrollUp = 0f
    private var closed = false

    fun reset() {
        consumedUp = 0f
        overscrollUp = 0f
        closed = false
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || closed) return Offset.Zero
        // A finger moving up scrolls toward the end: negative y.
        if (consumed.y < 0f) consumedUp -= consumed.y
        if (available.y < 0f) overscrollUp -= available.y
        if (stackClosesOnDrag(consumedUp, overscrollUp, threshold)) {
            closed = true
            close()
        }
        return Offset.Zero
    }
}

/** How tall a widget's card body is in the stack, in dp, from its provider's info. */
internal fun widgetDpOf(info: AppWidgetProviderInfo, density: Float): Int = widgetCardDp(info.minHeight / density, info.targetCellHeight)

/**
 * One stack card's height in px: the camera [band] (px) above the [first] card or a small top
 * margin above the others, then its body. Null for a widget that isn't loaded (it isn't shown).
 */
internal fun stackCardPx(c: StackCard, first: Boolean, band: Int, density: Float, widgets: List<Pair<WidgetRef, AppWidgetProviderInfo>>): Int? {
    fun px(dp: Int) = (dp * density).roundToInt()
    val top = if (first) band else px(STACK_CARD_TOP_DP)
    val body = when (c) {
        is StackCard.Live -> px(cardBodyDp(c.activity.content))
        is StackCard.Widget -> {
            val info = widgets.firstOrNull { it.first.id == c.id }?.second ?: return null
            px(widgetDpOf(info, density)) + px(WIDGET_BOTTOM_DP)
        }
    }
    return top + body
}

/** The whole stack's height in px: every shown card and the gaps between them. */
internal fun stackContentPx(cards: List<StackCard>, band: Int, density: Float, widgets: List<Pair<WidgetRef, AppWidgetProviderInfo>>): Int {
    val heights = cards.mapIndexedNotNull { i, c -> stackCardPx(c, i == 0, band, density, widgets) }
    return heights.sum() + (STACK_GAP_DP * density).roundToInt() * max(0, heights.size - 1)
}

// ---- cards ----------------------------------------------------------------------------

/**
 * App widget [widgetId] under [band]; touches on it are passed to its view, as target [id] (in the
 * stack "widget:<id>"). Its view is made when the card comes on screen and let go when it leaves.
 */
@Composable
private fun WidgetCard(widgetId: Int, id: String, band: Dp, input: IslandInput) {
    DisposableEffect(id) { onDispose { input.targets.remove(id) } }
    val v = remember(widgetId) { input.openWidget(widgetId) } ?: return
    DisposableEffect(v) { onDispose { input.closeWidget(v) } }
    val density = LocalDensity.current
    // The widget is told its size only when it changes, not on every scroll step of the stack.
    var told by remember(v) { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .padding(top = band, start = 12.dp, end = 12.dp, bottom = WIDGET_BOTTOM)
            .clip(RoundedCornerShape(20.dp))
            .onGloballyPositioned { coords ->
                input.targets.set(HitTargets.Forward(id, coords.box()) { e -> forwardTouch(v, e) })
                if (coords.size != told) {
                    told = coords.size
                    val wDp = with(density) { coords.size.width.toDp().value }
                    val hDp = with(density) { coords.size.height.toDp().value }
                    runCatching { v.updateAppWidgetSize(Bundle(), listOf(SizeF(wDp, hDp))) }
                }
            },
    ) {
        AndroidView(
            factory = { (v.parent as? ViewGroup)?.removeView(v); v },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Replays a touch (or a hovering pointer) from the island's touch window on [v], in its own coordinates. */
private fun forwardTouch(v: View, event: MotionEvent) {
    val at = IntArray(2)
    v.getLocationOnScreen(at)
    val local = MotionEvent.obtain(event)
    local.setLocation(event.rawX - at[0], event.rawY - at[1])
    when (event.actionMasked) {
        MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_HOVER_EXIT -> v.dispatchGenericMotionEvent(local)
        else -> v.dispatchTouchEvent(local)
    }
    local.recycle()
}

@Composable
private fun ColumnScope.GeneralCard(c: IslandContent, l: LiveDetail?, key: String, input: IslandInput) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val image = (l as? LiveDetail.Navigation)?.image ?: c.image
        if (image != null) Picture(image, Modifier.size(48.dp), c.pictureShape()) else IconWithRing(c, 48.dp, 26.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            c.app?.let { Text(it, style = type.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1) }
            Text(c.text, style = type.titleMedium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            c.detail?.let {
                Text(it, style = type.bodyMedium, color = scheme.onSurfaceVariant, maxLines = if (l == null) 3 else 2, overflow = TextOverflow.Ellipsis)
            }
        }
        val base = when (l) {
            is LiveDetail.Clock -> l.base?.let { it to l.countDown }
            is LiveDetail.Call -> l.base?.let { it to false }
            else -> null
        }
        if (base != null) {
            Spacer(Modifier.width(12.dp))
            TickingText(base.first, base.second, type.headlineSmall, c.readableAccent(scheme.primary))
        }
    }
    if (l is LiveDetail.Progress && l.fraction != null) {
        Spacer(Modifier.height(10.dp))
        LinearWavyProgressIndicator(
            progress = { l.fraction },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            color = c.readableAccent(scheme.primary),
            trackColor = scheme.surfaceContainerHighest,
        )
    }
    if (c.actions.isNotEmpty()) {
        Spacer(Modifier.weight(1f))
        ActionRow(c, l, key, input)
        Spacer(Modifier.height(14.dp))
    }
}

/** Media (or Cast), ring and alarm volumes, each on its own slider, and the ringer's mode as a chip. */
@Composable
private fun VolumeCard(v: LiveDetail.Volume, key: String, input: IslandInput) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    // One label column, as wide as this card's widest label in this language, so the sliders line up.
    val labels = v.streams.map { stringResource(streamLabel(it.kind)) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelWidth = with(density) {
        (labels.maxOfOrNull { measurer.measure(it, type.labelLarge, maxLines = 1).size.width } ?: 0).toDp()
    }.coerceIn(56.dp, 112.dp)
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp)) {
        v.streams.forEachIndexed { i, st ->
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                val icon = when (st.kind) {
                    StreamKind.MEDIA -> Icons.Rounded.MusicNote
                    StreamKind.CAST -> Icons.Rounded.Cast
                    StreamKind.RING -> Icons.Rounded.NotificationsActive
                    StreamKind.ALARM -> Icons.Rounded.Alarm
                }
                Icon(icon, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    labels[i], style = type.labelLarge, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(labelWidth),
                )
                Spacer(Modifier.width(8.dp))
                LevelSlider("$key:stream:$i", st.fraction, st.set, scheme.primary, input, Modifier.weight(1f).height(28.dp))
            }
        }
        v.ringer?.let { r ->
            Spacer(Modifier.height(8.dp))
            val (icon, label) = when (r.mode) {
                android.media.AudioManager.RINGER_MODE_SILENT -> Icons.Rounded.NotificationsOff to R.string.hud_silent
                android.media.AudioManager.RINGER_MODE_VIBRATE -> Icons.Rounded.Vibration to R.string.hud_vibrate
                else -> Icons.Rounded.NotificationsActive to R.string.hud_ring
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardButton(
                    "$key:ringer",
                    IslandAction(stringResource(label), icon) { r.next() },
                    input,
                    Modifier.height(40.dp),
                    container = scheme.secondaryContainer,
                    content = scheme.onSecondaryContainer,
                    iconOnly = false,
                    leadingIcon = true,
                )
            }
        }
    }
}

/** The next turn, as a navigation app shows it: a big arrow, how far, what to do, and when you arrive. */
@Composable
private fun ColumnScope.NavCard(c: IslandContent, nav: LiveDetail.Navigation, key: String, input: IslandInput) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val accent = c.readableAccent(scheme.primary)
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val image = nav.image
        if (image != null) Picture(image, Modifier.size(56.dp), RoundedCornerShape(14.dp)) else IconWithRing(c, 56.dp, 32.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            nav.distance?.let { Text(it, style = type.headlineSmall, color = accent, maxLines = 1) }
            Text(
                nav.instruction ?: c.text,
                style = if (nav.distance != null) type.bodyLarge else type.titleMedium,
                color = scheme.onSurface,
                maxLines = if (c.detail != null) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            // The rest of the app's words (the street, "toward Centre"), so nothing it wrote is lost.
            c.detail?.let {
                Text(it, style = type.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val trip = listOfNotNull(nav.arrive?.let { stringResource(R.string.island_nav_arrive, it) }, nav.left).joinToString(" · ")
    if (trip.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(
            trip,
            style = type.labelLarge,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 92.dp, end = 20.dp),
        )
    }
    if (c.actions.isNotEmpty()) {
        Spacer(Modifier.weight(1f))
        ActionRow(c, nav, key, input)
        Spacer(Modifier.height(14.dp))
    }
}

/** The flashlight: its brightness on a thick slider that follows the finger, and a button to turn it off. */
@Composable
private fun TorchCard(c: IslandContent, t: LiveDetail.Torch, key: String, input: IslandInput) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val warm = c.readableAccent(scheme.primary)
    val sliderId = "$key:torch"
    val dragging = input.seeking?.takeIf { it.first == sliderId }?.second
    val percent = (dragging ?: t.level)?.let { torchPercent(torchLevel(it, t.max), t.max) }
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.FlashlightOn, contentDescription = null, tint = warm, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(c.text, style = type.titleMedium, color = scheme.onSurface, maxLines = 1, modifier = Modifier.weight(1f))
        Text(
            percent?.let { stringResource(R.string.island_torch_level, it) } ?: c.short.orEmpty(),
            style = type.titleMedium.merge(Tabular),
            color = warm,
        )
    }
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        val set = t.set
        val level = t.level
        if (set != null && level != null) {
            TorchSlider(sliderId, level, set, warm, input, Modifier.weight(1f).height(56.dp))
        } else {
            // A flash that only turns on and off: its state, and the button.
            Box(
                Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(28.dp)).background(warm.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(c.short.orEmpty(), style = type.titleMedium, color = warm)
            }
        }
        Spacer(Modifier.width(12.dp))
        CardButton(
            "$key:off",
            IslandAction(stringResource(R.string.island_torch_turn_off), Icons.Rounded.FlashlightOff) { t.off() },
            input,
            Modifier.size(56.dp),
            container = scheme.surfaceContainerHighest,
            content = scheme.onSurface,
            iconOnly = true,
        )
    }
}

/** A thick rounded slider, filled from the left; the flash follows the finger as it drags. */
@Composable
private fun TorchSlider(id: String, level: Float, set: (Float) -> Unit, color: Color, input: IslandInput, modifier: Modifier) {
    val setNow by rememberUpdatedState(set)
    DisposableEffect(id) { onDispose { input.targets.remove(id) } }
    val dragging = input.seeking?.takeIf { it.first == id }?.second
    val shown by animateFloatAsState(dragging ?: level, spring(stiffness = 1500f), label = "torch")
    Box(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .onGloballyPositioned { coords -> input.targets.set(HitTargets.Seek(id, coords.box(), live = true) { f -> setNow(f) }) },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(color.copy(alpha = 0.22f))
            val w = max(size.height, size.width * shown)
            drawRoundRect(
                color,
                size = androidx.compose.ui.geometry.Size(w, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
            )
        }
        Icon(
            Icons.Rounded.LightMode,
            contentDescription = null,
            tint = Color.Black.copy(alpha = 0.72f),
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 18.dp).size(20.dp),
        )
    }
}

/** The notification's buttons as pills; a call gets round red and green ones instead. */
@Composable
internal fun ActionRow(c: IslandContent, l: LiveDetail?, key: String, input: IslandInput) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (l is LiveDetail.Call) Alignment.CenterHorizontally else Alignment.End),
    ) {
        c.actions.forEachIndexed { i, a ->
            val id = "$key:action:$i"
            if (l is LiveDetail.Call && a.icon != null) {
                val hangUp = i == 0
                CardButton(
                    id, a, input, Modifier.size(width = 72.dp, height = 44.dp),
                    container = if (hangUp) Color(0xFFE5484D) else Color(GREEN),
                    content = if (hangUp) Color.White else Color(0xFF00210E),
                    iconOnly = true,
                )
            } else {
                CardButton(
                    id, a, input, Modifier.height(40.dp),
                    container = scheme.surfaceContainerHighest.copy(alpha = 0.9f),
                    content = scheme.onSurface,
                    iconOnly = false,
                )
            }
        }
    }
}

@Composable
private fun MediaCard(c: IslandContent, m: LiveDetail.Media, key: String, input: IslandInput) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val accent = c.readableAccent(scheme.primary).let { if (m.tint != null) lerpToWhite(it) else it }
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val art = m.art
        if (art != null) Picture(art, Modifier.size(56.dp), RoundedCornerShape(14.dp)) else IconWithRing(c, 56.dp, 28.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, style = type.titleMedium, color = Color.White, maxLines = 1, modifier = Modifier.basicMarquee())
            m.artist?.let { Text(it, style = type.bodyMedium, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            m.output?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Headphones, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.island_media_playing_on, it),
                        style = type.labelMedium,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Bars(m.playing, accent, Modifier.size(BARS_WIDTH, 16.dp))
    }

    // Position: worked out from the last playback state, ticking only while this card is shown.
    val now by produceState(SystemClock.elapsedRealtime(), m.playing) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            if (!m.playing) break
            delay(250)
        }
    }
    val seekId = "$key:seek"
    val dragging = input.seeking?.takeIf { it.first == seekId }?.second
    val position = mediaPosition(m.position, m.speed, m.updatedAt, now, m.duration, m.playing)
    val shown = dragging?.let { (it * m.duration).toLong() } ?: position
    val fraction = if (m.duration > 0) (shown.toFloat() / m.duration).coerceIn(0f, 1f) else 0f
    val wave by animateFloatAsState(if (m.playing && dragging == null) 1f else 0f, spring(stiffness = 200f), label = "wave")
    val seek = m.seek
    val seekUpdated by rememberUpdatedState(seek)
    if (seek != null) DisposableEffect(seekId) { onDispose { input.targets.remove(seekId) } }

    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(formatClock(shown), style = type.labelSmall.merge(Tabular), color = Color.White.copy(alpha = 0.75f))
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .weight(1f)
                .height(24.dp)
                .onGloballyPositioned { coords ->
                    if (seek != null) {
                        input.targets.set(HitTargets.Seek(seekId, coords.box()) { f -> seekUpdated?.invoke((f * m.duration).toLong()) })
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            LinearWavyProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
                color = accent,
                trackColor = Color.White.copy(alpha = 0.22f),
                amplitude = { wave },
                // A still wave when paused: no frames are drawn for it.
                waveSpeed = if (m.playing) WavyProgressIndicatorDefaults.LinearDeterminateWavelength else 0.dp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(if (m.duration > 0) formatClock(m.duration) else "", style = type.labelSmall.merge(Tabular), color = Color.White.copy(alpha = 0.75f))
    }

    Spacer(Modifier.height(10.dp))
    Row(
        Modifier.fillMaxWidth(),
        // Five buttons (with the app's own two) sit closer together.
        horizontalArrangement = Arrangement.spacedBy(if (c.actions.size > 3) 12.dp else 20.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        c.actions.forEachIndexed { i, a ->
            // Play/pause is the big one, filled with the album's colour.
            val big = a.icon == Icons.Rounded.Pause || a.icon == Icons.Rounded.PlayArrow
            CardButton(
                "$key:media:$i", a, input,
                Modifier.size(width = if (big) 72.dp else 48.dp, height = 48.dp),
                container = if (big) accent else Color.White.copy(alpha = 0.12f),
                content = if (big) Color(cardTint(m.tint ?: 0xFF202020.toInt())) else Color.White,
                iconOnly = true,
            )
        }
    }

    m.volume?.let { v ->
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (v.remote) Icons.Rounded.Cast else Icons.AutoMirrored.Rounded.VolumeDown,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.75f),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            LevelSlider("$key:volume", v.fraction, v.set, accent, input, Modifier.weight(1f).height(24.dp))
            Spacer(Modifier.width(10.dp))
            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
        }
    }
}

/** A volume slider: sets the level as the finger drags, and stays where it was let go. */
@Composable
private fun LevelSlider(id: String, fraction: Float, onSet: (Float) -> Unit, color: Color, input: IslandInput, modifier: Modifier) {
    val set by rememberUpdatedState(onSet)
    // Until the new level is reported, show where the finger left it.
    var left by remember(fraction) { mutableStateOf<Float?>(null) }
    DisposableEffect(id) { onDispose { input.targets.remove(id) } }
    val dragging = input.seeking?.takeIf { it.first == id }?.second
    LaunchedEffect(dragging) { if (dragging != null) left = dragging }
    val shown by animateFloatAsState(dragging ?: left ?: fraction, spring(stiffness = 1500f), label = "volume")
    Canvas(
        modifier.onGloballyPositioned { coords ->
            input.targets.set(HitTargets.Seek(id, coords.box(), live = true) { f -> set(f) })
        },
    ) {
        val bh = 6.dp.toPx()
        val top = (size.height - bh) / 2
        val r = androidx.compose.ui.geometry.CornerRadius(bh / 2)
        drawRoundRect(Color.White.copy(alpha = 0.22f), topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(size.width, bh), cornerRadius = r)
        val w = (size.width * shown).coerceAtLeast(if (shown > 0f) bh else 0f)
        if (w > 0f) drawRoundRect(color, topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(w, bh), cornerRadius = r)
        drawCircle(Color.White, radius = 8.dp.toPx(), center = Offset(thumbX(w, size.width, 8.dp.toPx()), size.height / 2))
    }
}

/** A softer, lighter version of a colour, for controls on a tinted card. */
private fun lerpToWhite(c: Color): Color = Color(
    red = c.red + (1 - c.red) * 0.45f,
    green = c.green + (1 - c.green) * 0.45f,
    blue = c.blue + (1 - c.blue) * 0.45f,
)

@Composable
private fun ChargingCard(start: LiveDetail.Charging) {
    val context = LocalContext.current
    val type = MaterialTheme.typography
    // Live numbers, read every 2 s only while this card is on screen.
    val live by produceState(start) {
        while (true) {
            value = readCharging(context, start)
            delay(2000)
        }
    }
    val green = Color(GREEN)
    val locale = LocalConfiguration.current.locales[0]
    Box(Modifier.fillMaxSize()) {
        Wave(live.level / 100f, green.copy(alpha = 0.22f), Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = green, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(6.dp))
                Text("${live.level}%", style = type.displaySmall, color = Color.White)
                Spacer(Modifier.weight(1f))
                live.fullIn?.let { Text(it, style = type.bodyMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 2) }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat(live.watts?.let { String.format(locale, "%.1f W", it) })
                Stat(live.volts?.let { String.format(locale, "%.2f V", it) })
                Stat(live.celsius?.let { String.format(locale, "%.1f °C", it) })
            }
        }
    }
}

@Composable
private fun Stat(text: String?) {
    Text(text ?: "–", style = MaterialTheme.typography.titleMedium.merge(Tabular), color = Color.White)
}

private fun readCharging(context: Context, previous: LiveDetail.Charging): LiveDetail.Charging = runCatching {
    val sticky: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = sticky?.let {
        val l = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val s = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (l >= 0 && s > 0) l * 100 / s else null
    } ?: previous.level
    val mv = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)?.takeIf { it > 0 }
    val tenths = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }
    val current = context.getSystemService(BatteryManager::class.java)
        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        .takeIf { it != Int.MIN_VALUE }
    previous.copy(
        level = level,
        watts = if (current != null && mv != null) chargingWatts(current, mv) else previous.watts,
        volts = mv?.let { it / 1000.0 } ?: previous.volts,
        celsius = tenths?.let { it / 10.0 } ?: previous.celsius,
    )
}.getOrDefault(previous)

/** A gently moving water line at [level] (0..1). */
@Composable
private fun Wave(level: Float, color: Color, modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(2600)), label = "phase")
    val shown by animateFloatAsState(level.coerceIn(0f, 1f), spring(stiffness = 120f), label = "level")
    Canvas(modifier) {
        val y0 = size.height * (1 - shown)
        val amp = 6.dp.toPx()
        val path = Path().apply {
            moveTo(0f, size.height)
            var x = 0f
            while (x <= size.width) {
                lineTo(x, y0 + amp * sin(phase + x / size.width * 2 * PI.toFloat() * 1.5f))
                x += 4f
            }
            lineTo(size.width, size.height)
            close()
        }
        drawPath(path, color)
    }
}

// ---- buttons --------------------------------------------------------------------------

private fun LayoutCoordinates.box(): Box {
    val r = boundsInWindow()
    return Box(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt())
}

/**
 * A button on a card. A single card's window takes no touches; the island's touch window finds
 * this button through [input] and draws it pressed (it squeezes into a squircle, the Expressive
 * way). In the open stack the window does take touches, and the button is clicked directly.
 */
@Composable
private fun CardButton(
    id: String,
    action: IslandAction,
    input: IslandInput,
    modifier: Modifier,
    container: Color,
    content: Color,
    iconOnly: Boolean,
    leadingIcon: Boolean = false,
) {
    val current by rememberUpdatedState(action)
    // In the open stack the draw window takes touches, so the button is a Compose button too.
    val interaction = remember { MutableInteractionSource() }
    val touched by interaction.collectIsPressedAsState()
    val pressed = input.pressed == id || touched
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.5f, stiffness = 900f), label = "scale")
    val corner by animateDpAsState(if (pressed) 14.dp else 28.dp, spring(stiffness = 900f), label = "corner")
    DisposableEffect(id) { onDispose { input.targets.remove(id) } }
    Box(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(corner))
            .background(container)
            .onGloballyPositioned { input.targets.set(HitTargets.Button(id, it.box()) { current.run() }) }
            .clickable(interaction, indication = null, role = Role.Button) {
                current.run()
                input.poke()
            }
            .padding(horizontal = if (iconOnly) 0.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        val icon: ImageVector? = action.icon
        val image = action.image
        if (icon != null && iconOnly) {
            Icon(icon, contentDescription = action.label, tint = content, modifier = Modifier.size(24.dp))
        } else if (image != null && iconOnly) {
            // An app's own icon, in the card's colour like the rest.
            Image(image, contentDescription = action.label, colorFilter = ColorFilter.tint(content), modifier = Modifier.size(22.dp))
        } else if (icon != null && leadingIcon) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(action.label, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
            }
        } else {
            Text(action.label, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
        }
    }
}
