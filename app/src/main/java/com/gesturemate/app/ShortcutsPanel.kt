package com.gesturemate.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/** Where a gesture came from: the edge [side] (null: no side) and height [y] in screen pixels. */
data class PanelAnchor(val side: Side?, val y: Float? = null)

/**
 * The shortcuts panel: a card that springs out of the edge it was opened from,
 * level with the thumb. Toggles (flashlight, Do Not Disturb…) flip in place and
 * keep it open; Wi-Fi, Bluetooth and the like show their state and open
 * Android's controls; recent apps, apps and actions run and close it. Tapping
 * outside or Back closes it.
 */
class ShortcutsPanel(
    private val service: GestureMateService,
    /** On, off, or null if it has no state to show. */
    private val stateOf: (TapAction) -> Boolean?,
    private val onPick: (PanelItem) -> Unit,
    private val onToggle: (TapAction) -> Unit,
    private val onClosed: () -> Unit,
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private var owner: OverlayLifecycle? = null
    private var params: WindowManager.LayoutParams? = null
    private var visible = MutableTransitionState(false)

    /** What the open panel shows; null while it is hidden, so a ready window draws nothing. */
    private var spec by mutableStateOf<Spec?>(null)

    /** Kept on screen hidden between uses (see [prepare]), so opening only has to show it. */
    private var prepared = false
    private var open = false

    val isOpen: Boolean get() = open

    /** The window's view while it is attached, shown or ready. */
    val view: View? get() = root

    private class Spec(
        val strip: StripContent?,
        val card: PanelContent?,
        val anchor: PanelAnchor,
        val blur: Boolean,
        val visible: MutableTransitionState<Boolean>,
    )

    @SuppressLint("ViewConstructor")
    private inner class Root(context: Context) : FrameLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) close()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }

    /**
     * Adds the window now, hidden: it takes no touches or keys and draws nothing until [open].
     * Does nothing if it is already there.
     */
    fun prepare() {
        if (prepared) return
        prepared = true
        if (root == null && !attach(shown = false)) prepared = false
    }

    /** Removes the ready window; an open panel goes when it next closes. */
    fun release() {
        if (!prepared) return
        prepared = false
        if (!open) detach()
    }

    /**
     * @param side the edge to open on, or null for the middle of the screen
     * @param y the thumb's height in screen pixels, or null for the middle
     * @param recents packages for the Recent row, most recent first
     */
    fun open(side: Side?, y: Float?, recents: List<String>): Boolean {
        if (open) return true
        val next = specFor(side, y, recents)
        visible = next.visible
        val r = root
        val p = params
        if (r != null && p != null) {
            spec = next
            applyFlags(p, shown = true, blur = next.blur)
            if (runCatching { windowManager.updateViewLayout(r, p) }.isFailure) {
                spec = null
                return false
            }
            r.visibility = View.VISIBLE
            r.requestFocus()
            open = true
            return true
        }
        spec = next
        if (!attach(shown = true, blur = next.blur)) {
            spec = null
            return false
        }
        open = true
        return true
    }

    private fun specFor(side: Side?, y: Float?, recents: List<String>): Spec {
        val style = GesturePrefs.panelStyle(service)
        val blur = style == PanelStyle.CARD &&
            GesturePrefs.on(service, GesturePrefs.PANEL_BLUR) && windowManager.isCrossWindowBlurEnabled
        val items = GesturePrefs.panelItems(service)
        val toggles = items.mapNotNull { (it as? PanelItem.Action)?.action?.takeIf { a -> a.isPill } }
        val shortcuts = items.filterNot { it is PanelItem.Action && it.action.isPill }
        val labels = GesturePrefs.on(service, GesturePrefs.PANEL_LABELS)
        val shown = MutableTransitionState(false).apply { targetState = true }
        return if (style == PanelStyle.STRIP) {
            val columns = GesturePrefs.int(service, GesturePrefs.PANEL_STRIP_COLUMNS).coerceIn(1, 2)
            val content = StripContent(
                toggles = toggles,
                recents = stripRecents(recents, columns).map { PanelItem.App(it) },
                shortcuts = shortcuts,
                columns = columns,
                labels = labels,
            )
            Spec(content, null, PanelAnchor(stripSide(side), y), blur = false, shown)
        } else {
            val content = PanelContent(
                toggles = toggles,
                recents = recents.map { PanelItem.App(it) },
                shortcuts = shortcuts,
                columns = GesturePrefs.int(service, GesturePrefs.PANEL_COLUMNS).coerceIn(2, 6),
                labels = labels,
            )
            Spec(null, content, PanelAnchor(side, y), blur, shown)
        }
    }

    /** Shown: touchable and focusable (for Back), with this style's blur. Hidden: neither. */
    private fun applyFlags(p: WindowManager.LayoutParams, shown: Boolean, blur: Boolean = false) {
        val base = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        p.flags = when {
            !shown -> base or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            blur -> base or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            else -> base
        }
        p.blurBehindRadius = if (shown && blur) (24 * service.resources.displayMetrics.density).toInt() else 0
    }

    private fun attach(shown: Boolean, blur: Boolean = false): Boolean {
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            0,
            PixelFormat.TRANSLUCENT,
        ).apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        }
        applyFlags(p, shown, blur)

        val lifecycle = OverlayLifecycle()
        val frame = Root(service)
        val compose = ComposeView(service).apply {
            // Kept across raise()'s remove and re-add (the strip's scroll and any panel state);
            // disposed only when the window really goes (detach()).
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(lifecycle))
            setContent {
                val s = spec ?: return@setContent
                GestureMateTheme {
                    if (s.strip != null) {
                        PanelStrip(
                            s.strip, s.anchor.side ?: Side.RIGHT, s.anchor.y, s.visible, stateOf,
                            onToggle = onToggle,
                            onPick = ::pick,
                            onEdit = ::edit,
                            onSettings = ::openSettingsPage,
                            onClose = ::close,
                        )
                    } else if (s.card != null) {
                        Panel(s.card, s.anchor, s.blur, s.visible)
                    }
                }
            }
        }
        frame.addView(compose)
        if (!shown) frame.visibility = View.GONE
        lifecycle.attachTo(frame)
        lifecycle.attachTo(compose)
        if (runCatching { windowManager.addView(frame, p) }.isFailure) {
            lifecycle.destroy()
            return false
        }
        root = frame
        owner = lifecycle
        params = p
        if (shown) frame.requestFocus()
        return true
    }

    private fun detach() {
        val r = root ?: return
        runCatching { windowManager.removeViewImmediate(r) }
        owner?.destroy()
        root = null
        owner = null
        params = null
    }

    /** Animates out, then removes the window. */
    fun close() {
        if (!open) return
        visible.targetState = false
        handler.postDelayed({ remove() }, 220)
    }

    /**
     * Puts the open panel's window back on top, e.g. after an island window (the card, or the open
     * stack's own) was added over it. Re-adds the same view, so what it shows stays as it is.
     */
    fun raise() {
        if (!open) return
        val r = root ?: return
        val p = params ?: return
        runCatching { windowManager.removeViewImmediate(r) }
        if (runCatching { windowManager.addView(r, p) }.isSuccess) {
            r.requestFocus()
        } else {
            detach()
            prepared = false
            open = false
            spec = null
            onClosed()
        }
    }

    /** Closes at once: a ready window goes back to hidden, any other is removed. */
    fun remove() {
        handler.removeCallbacksAndMessages(null)
        if (!open) return
        open = false
        spec = null
        val r = root
        val p = params
        if (prepared && r != null && p != null) {
            r.visibility = View.GONE
            applyFlags(p, shown = false)
            if (runCatching { windowManager.updateViewLayout(r, p) }.isFailure) {
                detach()
                prepared = false
            }
        } else {
            detach()
        }
        onClosed()
    }

    /**
     * Closes the panel and opens a settings page (a long-press on a toggle). Posted: the press
     * handler is still running when it calls this, and must finish before its window goes.
     */
    private fun openSettingsPage(action: String) {
        handler.post {
            remove()
            // A fresh task: an old Settings task with this page at its root would come back with
            // whatever page was last on top of it.
            val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            runCatching { service.startActivity(Intent(action).addFlags(flags)) }
        }
    }

    private fun edit() {
        remove()
        service.openSettings(Feature.PANEL)
    }

    private fun pick(item: PanelItem) {
        // Remove the panel first so a screenshot or app launch doesn't include it.
        remove()
        handler.postDelayed({ onPick(item) }, 120)
    }

    private class PanelContent(
        val toggles: List<TapAction>,
        val recents: List<PanelItem.App>,
        val shortcuts: List<PanelItem>,
        val columns: Int,
        val labels: Boolean,
    ) {
        val isEmpty get() = toggles.isEmpty() && recents.isEmpty() && shortcuts.isEmpty()
    }

    @Composable
    private fun Panel(content: PanelContent, anchor: PanelAnchor, blurred: Boolean, visible: MutableTransitionState<Boolean>) {
        val scheme = MaterialTheme.colorScheme
        val noRipple = remember { MutableInteractionSource() }
        Box(Modifier.fillMaxSize()) {
            AnimatedVisibility(visibleState = visible, enter = fadeIn(EFFECTS), exit = fadeOut(EFFECTS_FAST)) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(scheme.scrim.copy(alpha = if (blurred) 0.2f else 0.36f))
                        .clickable(interactionSource = noRipple, indication = null) { close() },
                )
            }
            // Grows out of the edge, at the thumb.
            val origin = TransformOrigin(
                pivotFractionX = when (anchor.side) {
                    Side.LEFT -> 0f
                    Side.RIGHT -> 1f
                    null -> 0.5f
                },
                pivotFractionY = 0.5f,
            )
            AnchoredAt(anchor) {
                AnimatedVisibility(
                    visibleState = visible,
                    enter = scaleIn(
                        spring(dampingRatio = 0.8f, stiffness = 380f),
                        initialScale = 0.85f,
                        transformOrigin = origin,
                    ) + fadeIn(EFFECTS),
                    exit = scaleOut(
                        spring(dampingRatio = 0.6f, stiffness = 800f),
                        targetScale = 0.85f,
                        transformOrigin = origin,
                    ) + fadeOut(EFFECTS_FAST),
                ) {
                    Card(content)
                }
            }
        }
    }

    /**
     * Places its content beside [anchor]'s edge, centred on its height but kept
     * clear of the status and navigation bars.
     */
    @Composable
    private fun AnchoredAt(anchor: PanelAnchor, content: @Composable () -> Unit) {
        val insets = WindowInsets.safeDrawing
        Layout(content, Modifier.fillMaxSize()) { measurables, constraints ->
            val edge = 8.dp.roundToPx()
            val top = max(insets.getTop(this), 28.dp.roundToPx()) + edge
            val bottom = max(insets.getBottom(this), 28.dp.roundToPx()) + edge
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val placeables = measurables.map {
                it.measure(Constraints(maxWidth = w - 2 * edge, maxHeight = max(0, h - top - bottom)))
            }
            layout(w, h) {
                placeables.forEach { p ->
                    val x = when (anchor.side) {
                        Side.LEFT -> edge
                        Side.RIGHT -> w - p.width - edge
                        null -> (w - p.width) / 2
                    }
                    val wanted = anchor.y?.let { (it - p.height / 2f).roundToInt() } ?: ((h - p.height) / 2)
                    val y = wanted.coerceIn(top, max(top, h - bottom - p.height))
                    p.place(x, y)
                    // uiautomator can't see accessibility overlays, so the on-device checks read this.
                    if (BuildConfig.DEBUG) Log.d("GestureMate", "panel card $x $y ${x + p.width} ${y + p.height}")
                }
            }
        }
    }

    @Composable
    private fun Card(content: PanelContent) {
        val scheme = MaterialTheme.colorScheme
        val tileWidth = 76.dp
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainer,
            shadowElevation = 6.dp,
            modifier = Modifier.width(tileWidth * content.columns + 24.dp),
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.panel_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp),
                    )
                    IconButton(
                        onClick = ::edit,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.panel_edit),
                            modifier = Modifier.size(18.dp),
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (content.isEmpty) {
                    Text(
                        stringResource(R.string.panel_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
                if (content.toggles.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Toggles(content.toggles, content.labels)
                }
                if (content.recents.isNotEmpty()) {
                    SectionLabel(stringResource(R.string.panel_recent))
                    Grid(content.recents, content.columns, content.labels, tileWidth)
                }
                if (content.shortcuts.isNotEmpty()) {
                    if (content.recents.isNotEmpty() || content.toggles.isNotEmpty()) {
                        SectionLabel(stringResource(R.string.panel_items))
                    }
                    Grid(content.shortcuts, content.columns, content.labels, tileWidth)
                }
            }
        }
    }

    @Composable
    private fun SectionLabel(text: String) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 2.dp),
        )
    }

    @Composable
    private fun Grid(items: List<PanelItem>, columns: Int, labels: Boolean, tileWidth: Dp) {
        items.chunked(columns).forEach { row ->
            Row { row.forEach { item -> ShortcutTile(item, labels, tileWidth) { pick(item) } } }
        }
    }

    /**
     * Quick Settings–style pills, two to a row, showing their state live. Toggles flip in
     * place; the rest (Wi-Fi…) open Android's controls and close the panel.
     */
    @Composable
    private fun Toggles(toggles: List<TapAction>, labels: Boolean) {
        val states = rememberToggleStates(toggles, stateOf)
        val view = LocalView.current
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
            toggles.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { action ->
                        val flip = {
                            if (action.isToggle) {
                                val was = states[action] == true
                                onToggle(action)
                                states[action] = stateOf(action)
                                toggled(view, !was)
                            } else {
                                pick(PanelItem.Action(action))
                            }
                        }
                        TogglePill(action, states[action], labels, Modifier.weight(1f), flip) {
                            val page = longPressSettings(action)
                            if (page != null) {
                                panelHaptic(view, HapticFeedbackConstants.LONG_PRESS)
                                openSettingsPage(page)
                            } else {
                                flip()
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    @Composable
    private fun TogglePill(
        action: TapAction,
        state: Boolean?,
        labels: Boolean,
        modifier: Modifier,
        flip: () -> Unit,
        longPress: () -> Unit,
    ) {
        val scheme = MaterialTheme.colorScheme
        val on = state == true
        val colorSpring = spring<Color>(dampingRatio = 1f, stiffness = 1600f)
        val background by animateColorAsState(if (on) scheme.primary else scheme.surfaceContainerHighest, colorSpring, label = "pill")
        val foreground by animateColorAsState(if (on) scheme.onPrimary else scheme.onSurface, colorSpring, label = "pillText")
        // Quick Settings: a pill when off, a rounded square when on.
        val corner by animateDpAsState(if (on) 24.dp else 32.dp, spring(dampingRatio = 1f, stiffness = 1500f), label = "pillShape")
        val press = remember { MutableInteractionSource() }
        val label = stringResource(action.tileLabel)
        val stateText = stringResource(if (on) R.string.g_on else R.string.g_off)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .pressSqueeze(press)
                .height(64.dp)
                .clip(RoundedCornerShape(corner))
                .background(background)
                .combinedClickable(
                    interactionSource = press,
                    indication = ripple(),
                    role = if (action.isToggle) Role.Switch else Role.Button,
                    // The long-press haptic is ours, so it follows the app's haptics switch.
                    hapticFeedbackEnabled = false,
                    onLongClick = longPress,
                    onClick = flip,
                )
                .padding(horizontal = 18.dp)
                .semantics {
                    contentDescription = label
                    if (action.isToggle) {
                        toggleableState = ToggleableState(on)
                    } else if (state != null) {
                        stateDescription = stateText
                    }
                },
        ) {
            Icon(action.icon, contentDescription = null, tint = foreground, modifier = Modifier.size(22.dp))
            if (labels) {
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = foreground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state != null) {
                        Text(
                            stateText,
                            style = MaterialTheme.typography.labelSmall,
                            color = foreground.copy(alpha = 0.75f),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    companion object {
        /** The expressive effects springs: default for appearing, fast for going. */
        private val EFFECTS = spring<Float>(dampingRatio = 1f, stiffness = 1600f)
        private val EFFECTS_FAST = spring<Float>(dampingRatio = 1f, stiffness = 3800f)

        fun appLabel(context: Context, packageName: String): String = runCatching {
            val pm = context.packageManager
            pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString()
        }.getOrDefault(packageName)
    }
}

/** An app or action in the panel: its icon in a circle, with its name under it if [labels]. */
@Composable
internal fun ShortcutTile(item: PanelItem, labels: Boolean, width: Dp, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val label = when (item) {
        is PanelItem.Action -> stringResource(item.action.tileLabel)
        is PanelItem.App -> remember(item) { ShortcutsPanel.appLabel(context, item.packageName) }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(width)
            .clip(RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = label },
    ) {
        when (item) {
            is PanelItem.Action -> Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(item.action.icon, contentDescription = null, tint = scheme.onSurfaceVariant)
            }
            is PanelItem.App -> {
                val px = with(LocalDensity.current) { 52.dp.roundToPx() }
                // Decoded off the main thread, so the panel opens without waiting for icons.
                val icon by produceState(AppIcon.of(InstalledApps.cachedIcon(item.packageName, px)), item, px) {
                    if (value.loading) {
                        value = AppIcon(withContext(Dispatchers.IO) { InstalledApps.icon(context, item.packageName, px) }, loading = false)
                    }
                }
                val bitmap = icon.bitmap
                if (bitmap != null) {
                    Image(remember(bitmap) { bitmap.asImageBitmap() }, contentDescription = null, modifier = Modifier.size(52.dp))
                } else {
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        // The generic app icon only if it couldn't load; an empty circle while it does.
                        if (!icon.loading) Icon(TapAction.OPEN_APP.icon, contentDescription = null, tint = scheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (labels) {
            Spacer(Modifier.height(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** An app's icon in the panel: [loading] until it's decoded; a null [bitmap] after that means it failed. */
private class AppIcon(val bitmap: Bitmap?, val loading: Boolean) {
    companion object {
        fun of(cached: Bitmap?) = AppIcon(cached, loading = cached == null)
    }
}
