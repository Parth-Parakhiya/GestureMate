package com.gesturemate.app

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.gesturemate.app.island.AlertGroup
import com.gesturemate.app.island.alertStrings
import com.gesturemate.app.island.IslandFitPreview
import com.gesturemate.app.island.IslandListener
import com.gesturemate.app.island.IslandSize
import com.gesturemate.app.island.IslandWidget
import com.gesturemate.app.island.WidgetList
import com.gesturemate.app.island.PillPreview
import com.gesturemate.app.island.onCount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---- the island's page ----------------------------------------------------------------

@Composable
internal fun IslandOptions(status: AppStatus, onOpenAlerts: (AlertGroup) -> Unit) {
    val context = LocalContext.current
    val on = prefOn(GesturePrefs.ISLAND_ON)
    val running = status.serviceOn && !status.serviceStopped
    var fitting by remember { mutableStateOf(false) }
    val access = status.islandListener
    IslandPreviewStrip(on)
    // Outside the group: a card of its own, not a row.
    if (!access) {
        NoticeCard(
            icon = Icons.Filled.Info,
            title = stringResource(R.string.island_access_title),
            body = stringResource(R.string.island_access_body),
        ) {
            FilledTonalButton(onClick = {
                val component = IslandListener.component(context)
                val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
                runCatching { context.startActivity(detail) }
                    .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
            }) { Text(stringResource(R.string.g_permission_button)) }
        }
    }
    Section(stringResource(R.string.island_live)) {
        PrefSwitch(stringResource(R.string.island_live_media), stringResource(R.string.island_live_media_sub), GesturePrefs.ISLAND_LIVE_MEDIA, enabled = access)
        PrefSwitch(stringResource(R.string.island_live_calls), null, GesturePrefs.ISLAND_LIVE_CALLS, enabled = access)
        PrefSwitch(stringResource(R.string.island_live_timers), null, GesturePrefs.ISLAND_LIVE_TIMERS, enabled = access)
        PrefSwitch(stringResource(R.string.island_live_nav), null, GesturePrefs.ISLAND_LIVE_NAV, enabled = access)
        PrefSwitch(stringResource(R.string.island_live_updates), stringResource(R.string.island_live_updates_sub), GesturePrefs.ISLAND_LIVE_UPDATES, enabled = access)
        // The flashlight needs no notification access: the island sees it directly.
        PrefSwitch(stringResource(R.string.island_live_torch), stringResource(R.string.island_live_torch_sub), GesturePrefs.ISLAND_LIVE_TORCH)
        val timeout = prefInt(GesturePrefs.ISLAND_MEDIA_TIMEOUT_S)
        OptionsRow(
            stringResource(R.string.island_media_timeout),
            listOf(15, 30, 60, 300).map { it to if (it < 60) stringResource(R.string.g_seconds, it.toString()) else minutesText(it / 60) },
            timeout,
        ) { context.put(GesturePrefs.ISLAND_MEDIA_TIMEOUT_S, it) }
        PrefSwitch(stringResource(R.string.island_keep_charging), stringResource(R.string.island_keep_charging_sub), GesturePrefs.ISLAND_KEEP_CHARGING)
    }
    Section(stringResource(R.string.island_peeks_title)) {
        val peeks = prefOn(GesturePrefs.ISLAND_PEEKS)
        PrefSwitch(stringResource(R.string.island_peeks), stringResource(R.string.island_peeks_sub), GesturePrefs.ISLAND_PEEKS, enabled = access)
        PrefSwitch(stringResource(R.string.island_peek_all), stringResource(R.string.island_peek_all_sub), GesturePrefs.ISLAND_PEEK_ALL, enabled = access && peeks)
        PrefSwitch(stringResource(R.string.island_reply), stringResource(R.string.island_reply_sub), GesturePrefs.ISLAND_REPLY, enabled = access && peeks)
        var picking by remember { mutableStateOf(false) }
        val excluded = rememberPref(GesturePrefs.ISLAND_PEEK_EXCLUDED) { GesturePrefs.islandPeekExcluded(it) }
        PickerRow(
            title = stringResource(R.string.island_peek_apps),
            value = if (excluded.isEmpty()) {
                stringResource(R.string.island_none)
            } else {
                pluralStringResource(R.plurals.island_peek_apps_count, excluded.size, excluded.size)
            },
            // Greyed, with the reason, rather than a row that silently does nothing.
            hint = if (access && peeks) null else stringResource(R.string.island_peek_apps_needs),
            enabled = access && peeks,
        ) { picking = true }
        if (picking) PeekAppsDialog(excluded) { picking = false }
    }
    Section(stringResource(R.string.island_alerts)) {
        AlertGroup.entries.forEach { group ->
            val count = alertsOn(group, status)
            PickerRow(
                title = stringResource(group.title),
                value = pluralStringResource(R.plurals.island_group_count, count, count, group.keys.size),
            ) { onOpenAlerts(group) }
        }
    }
    Section(stringResource(R.string.s8_widgets)) {
        IslandWidgetsList()
    }
    Section(stringResource(R.string.island_behavior)) {
        PrefSwitch(stringResource(R.string.bubble_lock_screen), null, GesturePrefs.ISLAND_LOCK_SCREEN)
        PrefSlider(
            stringResource(R.string.island_collapse), GesturePrefs.ISLAND_COLLAPSE_S, 3..15, 1,
            valueText = { stringResource(R.string.g_seconds, it.toString()) },
        )
    }
    Section(stringResource(R.string.island_look)) {
        val size = rememberPref(GesturePrefs.ISLAND_SIZE) { GesturePrefs.islandSize(it) }
        LabeledSegmented(
            stringResource(R.string.island_size),
            listOf(
                IslandSize.SMALL to stringResource(R.string.island_size_small),
                IslandSize.MEDIUM to stringResource(R.string.island_size_medium),
                IslandSize.LARGE to stringResource(R.string.island_size_large),
            ),
            size,
        ) { context.put(GesturePrefs.ISLAND_SIZE, it.name) }
        ActionRow(
            title = stringResource(R.string.island_fit),
            subtitle = stringResource(R.string.island_fit_sub),
            action = stringResource(R.string.island_fit_go),
            enabled = on && running,
            onClick = { fitting = true },
        )
        PrefSwitch(stringResource(R.string.setting_haptics), stringResource(R.string.island_haptics_sub), GesturePrefs.ISLAND_HAPTICS)
    }
    Section(stringResource(R.string.g_try)) {
        ActionRow(
            title = stringResource(R.string.island_test),
            subtitle = stringResource(R.string.island_test_sub),
            action = stringResource(R.string.island_test_go),
            enabled = on && running,
            onClick = { GestureMateService.instance?.islandTest() },
        )
    }
    if (fitting) IslandFitSheet { fitting = false }
}

@Composable
private fun minutesText(m: Int): String = stringResource(R.string.island_minutes_short, m)

/** Turning Bluetooth devices on asks for Nearby devices first; without it the switch stays off. */
@Composable
private fun BluetoothSwitch(granted: Boolean) {
    val context = LocalContext.current
    val on = prefOn(GesturePrefs.ISLAND_EV_BLUETOOTH)
    val haptic = rememberToggleHaptic()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) context.put(GesturePrefs.ISLAND_EV_BLUETOOTH, true)
    }
    val title = stringResource(R.string.island_ev_bluetooth)
    ListItem(
        content = { Text(title) },
        supportingContent = { Text(stringResource(R.string.island_ev_bluetooth_sub)) },
        trailingContent = { SettingsSwitch(on && granted) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = searchHighlight(title).toggleable(value = on && granted, role = Role.Switch) { want ->
            haptic(want)
            when {
                !want -> context.put(GesturePrefs.ISLAND_EV_BLUETOOTH, false)
                granted -> context.put(GesturePrefs.ISLAND_EV_BLUETOOTH, true)
                else -> ask.launch(Manifest.permission.BLUETOOTH_CONNECT)
            }
        },
    )
}

/** The widgets in the island, in order: each can move or go; "Add widget" picks another (up to the limit). */
@Composable
private fun IslandWidgetsList() {
    val context = LocalContext.current
    val activity = context as? Activity
    val widgets = rememberPref(GesturePrefs.ISLAND_WIDGETS) { IslandWidget.list(it) }
    var picking by remember { mutableStateOf(false) }
    var binding by remember { mutableIntStateOf(-1) }
    val bind = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val pending = binding
        binding = -1
        if (pending < 0) return@rememberLauncherForActivityResult
        if (r.resultCode == Activity.RESULT_OK && activity != null) IslandWidgetSetup.bound(activity, pending) else IslandWidgetSetup.cancel(context, pending)
    }
    widgets.forEachIndexed { i, ref ->
        val (name, app) = remember(ref) {
            val pm = context.packageManager
            val label = IslandWidgetSetup.label(context, ref.id) ?: ref.pkg
            val appLabel = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(ref.pkg, 0)).toString() }.getOrNull()
            label to appLabel
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                if (app != null && app != name) {
                    Text(app, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            IconButton(onClick = { IslandWidgetSetup.move(context, ref.id, -1) }, enabled = i > 0) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = stringResource(R.string.s8_widget_up))
            }
            IconButton(onClick = { IslandWidgetSetup.move(context, ref.id, 1) }, enabled = i < widgets.size - 1) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.s8_widget_down))
            }
            IconButton(onClick = { IslandWidgetSetup.remove(context, ref.id) }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.s8_widget_remove))
            }
        }
    }
    val full = widgets.size >= WidgetList.MAX
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp, bottom = 4.dp)) {
        TextButton(onClick = { picking = true }, enabled = !full) { Text(stringResource(R.string.s8_widget_add)) }
        Text(
            stringResource(if (full) R.string.s8_widget_max else R.string.island_widget_sub),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, end = 16.dp),
        )
    }
    if (picking) {
        WidgetPickerDialog(onDismiss = { picking = false }) { info ->
            picking = false
            val (newId, ask) = IslandWidgetSetup.start(context, info)
            when {
                ask != null -> {
                    binding = newId
                    runCatching { bind.launch(ask) }.onFailure { binding = -1; IslandWidgetSetup.cancel(context, newId) }
                }
                activity != null -> IslandWidgetSetup.bound(activity, newId)
                else -> IslandWidgetSetup.cancel(context, newId)
            }
        }
    }
}

@Composable
private fun WidgetPickerDialog(onDismiss: () -> Unit, onPick: (AppWidgetProviderInfo) -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val widgets by produceState<List<Triple<AppWidgetProviderInfo, String, ImageBitmap?>>?>(null) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            IslandWidgetSetup.providers(context).map { info ->
                val app = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString() }.getOrNull()
                val name = info.loadLabel(pm)
                val icon = runCatching { info.loadIcon(context, density.density.let { (it * 160).toInt() })?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull()
                Triple(info, if (app != null && app != name) "$app · $name" else name, icon)
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.island_widget_pick)) },
        text = {
            val list = widgets
            if (list == null) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(list, key = { it.first.provider.flattenToString() }) { (info, name, icon) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) { onPick(info) }
                                .padding(vertical = 8.dp),
                        ) {
                            if (icon != null) Image(icon, null, Modifier.size(32.dp)) else Spacer(Modifier.size(32.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_close)) } },
    )
}

/** Picks apps whose notifications never peek; lists apps with a launcher icon. */
@Composable
private fun PeekAppsDialog(excluded: Set<String>, onDone: () -> Unit) {
    val context = LocalContext.current
    val apps by produceState<List<Pair<String, String>>?>(null) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .filter { it.first != context.packageName }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }
        }
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.island_peek_apps)) },
        text = {
            val list = apps
            if (list == null) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(list, key = { it.first }) { (pkg, label) ->
                        val checked = pkg in excluded
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .toggleable(value = checked, role = Role.Checkbox) { on ->
                                    GesturePrefs.setIslandPeekExcluded(context, if (on) excluded + pkg else excluded - pkg)
                                }
                                .padding(vertical = 6.dp),
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(12.dp))
                            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.dialog_close)) } },
    )
}

/** Steppers for the island's position and size, with an outline drawn on the real island meanwhile. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IslandFitSheet(onDone: () -> Unit) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        GesturePrefs.islandFit(context) // records this phone before any nudge is made
        IslandFitPreview.active.value = true
        onDispose { IslandFitPreview.active.value = false }
    }
    ModalBottomSheet(onDismissRequest = onDone, scrimColor = Color.Transparent) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                stringResource(R.string.island_fit),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            NoteText(stringResource(R.string.island_fit_sub))
            Stepper(stringResource(R.string.island_fit_x), GesturePrefs.ISLAND_FIT_X, -40..40)
            Stepper(stringResource(R.string.island_fit_y), GesturePrefs.ISLAND_FIT_Y, -40..40)
            Stepper(stringResource(R.string.island_size), GesturePrefs.ISLAND_FIT_GROW, -10..30)
            TextButton(
                onClick = {
                    Prefs.of(context).edit()
                        .remove(GesturePrefs.ISLAND_FIT_X).remove(GesturePrefs.ISLAND_FIT_Y).remove(GesturePrefs.ISLAND_FIT_GROW)
                        .apply()
                },
                modifier = Modifier.padding(horizontal = 12.dp),
            ) { Text(stringResource(R.string.island_fit_reset)) }
        }
    }
}

@Composable
private fun Stepper(title: String, key: String, range: IntRange) {
    val context = LocalContext.current
    val value = prefInt(key).coerceIn(range)
    ListItem(
        content = { Text(title) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = { context.put(key, value - 1) }, enabled = value > range.first) {
                    Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.island_less))
                }
                Text(
                    stringResource(R.string.g_dp, value),
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(64.dp),
                )
                FilledTonalIconButton(onClick = { context.put(key, value + 1) }, enabled = value < range.last) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.island_more))
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/** How many of [group]'s alerts are on, live. Bluetooth counts only with Nearby devices allowed. */
@Composable
private fun alertsOn(group: AlertGroup, status: AppStatus): Int =
    rememberPref(*group.keys.toTypedArray()) { ctx ->
        onCount({ key -> GesturePrefs.on(ctx, key) && (key != GesturePrefs.ISLAND_EV_BLUETOOTH || status.bluetooth) }, group)
    }

/** The top of a screen with the island around its camera, at the chosen size; dimmed while off. */
@Composable
internal fun IslandPreviewStrip(on: Boolean, modifier: Modifier = Modifier) {
    val size = rememberPref(GesturePrefs.ISLAND_SIZE) { GesturePrefs.islandSize(it) }
    // Not black: the pill is.
    Box(
        modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        PillPreview(size, Modifier.alpha(if (on) 1f else 0.38f))
    }
}

/** One group of the island's alerts, as a page of its own. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AlertGroupPage(group: AlertGroup, status: AppStatus, onBack: () -> Unit) {
    val pageState = LocalPageState.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(pageState?.bar ?: rememberTopAppBarState())
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(group.title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(pageState?.scroll ?: rememberScrollState())
                .padding(insets)
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
        ) {
            Section(stringResource(R.string.island_alerts)) {
                group.keys.forEach { key -> AlertSwitch(key, status) }
            }
        }
    }
}

/** One alert's switch, with the title (and note) it had on the island page. */
@Composable
private fun AlertSwitch(key: String, status: AppStatus) {
    if (key == GesturePrefs.ISLAND_EV_BLUETOOTH) return BluetoothSwitch(status.bluetooth)
    val (title, sub) = alertStrings(key)
    PrefSwitch(stringResource(title), sub?.let { stringResource(it) }, key)
}
