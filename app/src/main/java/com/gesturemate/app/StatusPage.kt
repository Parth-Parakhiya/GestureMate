package com.gesturemate.app

import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.util.Date

/**
 * What GestureMate needs and whether it has it, each with a Fix; and the recent gestures, to spot
 * accidental triggers. Re-checked every time it comes back on screen (after a Fix).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatusPage(
    status: AppStatus,
    onBack: () -> Unit,
    /** GestureMate's accessibility service: the same three ways in as Home's card. */
    onTurnOn: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSecurity: () -> Unit,
    onRecheck: () -> Unit,
    /** Every gesture paused (also the GestureMate tile in Quick Settings). */
    paused: Boolean,
    onPause: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        onRecheck()
        onPauseOrDispose { }
    }
    val pageState = LocalPageState.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(pageState?.bar ?: rememberTopAppBarState())
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.status_title)) },
                navigationIcon = { BackButton(onBack) },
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
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // At the top: reachable without Quick Settings, which TalkBack users may find harder.
            Column {
                MainSwitch(stringResource(R.string.status_pause_switch), paused, onPause)
                Text(
                    stringResource(R.string.status_pause_switch_sub),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            Checks(context, status, onTurnOn, onOpenSettings, onOpenSecurity)
            Recent(context)
        }
    }
}

@Composable
private fun Checks(
    context: Context,
    status: AppStatus,
    onTurnOn: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSecurity: () -> Unit,
) {
    val shown = checksShown(StatusChecks.uses(context))
    val problems = problems(shown, StatusChecks.granted(context, status))
    Section(stringResource(R.string.section_checks)) {
        if (problems.isEmpty()) {
            ListItem(
                leadingContent = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                content = { Text(stringResource(R.string.status_all_good), style = MaterialTheme.typography.titleMedium) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
        shown.forEach { check ->
            val problem = check in problems
            val state = stringResource(if (problem) R.string.s8_status_attention else R.string.s8_status_ok)
            ListItem(
                leadingContent = {
                    if (problem) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    } else {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                },
                content = { Text(stringResource(check.title)) },
                supportingContent = if (problem) {
                    { Text(stringResource(check.problem)) }
                } else {
                    null
                },
                trailingContent = if (problem) {
                    {
                        FilledTonalButton(onClick = {
                            when {
                                check != Check.ACCESSIBILITY -> StatusChecks.openFix(context, check)
                                status.advancedProtection -> onOpenSecurity()
                                status.serviceOn -> onOpenSettings()
                                else -> onTurnOn()
                            }
                        }) { Text(stringResource(R.string.status_fix)) }
                    }
                } else {
                    null
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.semantics(mergeDescendants = true) { stateDescription = state },
            )
        }
    }
}

@Composable
private fun Recent(context: Context) {
    var events by remember { mutableStateOf(RecentGestures.read(context)) }
    // Live: a gesture made with the page open (from the tile, or a motion) shows up at once.
    DisposableEffect(Unit) {
        val prefs = context.getSharedPreferences(RecentGestures.FILE, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> events = RecentGestures.read(context) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val time = remember { DateFormat.getTimeFormat(context) }
    val date = remember { java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.SHORT) }
    val yesterday = stringResource(R.string.s8_yesterday)
    Section(stringResource(R.string.section_recent)) {
        if (events.isEmpty()) {
            ListItem(
                content = { Text(stringResource(R.string.recent_empty)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
        events.asReversed().forEach { e ->
            ListItem(
                content = { Text(stringResource(e.feature.title)) },
                supportingContent = {
                    Text(
                        e.block?.let { stringResource(it.label) } ?: actionLabel(e.choice),
                        color = if (e.block != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingContent = {
                    val clock = time.format(Date(e.at))
                    val text = when (dayLabel(e.at, System.currentTimeMillis())) {
                        DayLabel.TODAY -> clock
                        DayLabel.YESTERDAY -> "$yesterday $clock"
                        DayLabel.OLDER -> "${date.format(java.time.Instant.ofEpochMilli(e.at).atZone(java.time.ZoneId.systemDefault()))} $clock"
                    }
                    Text(text, style = MaterialTheme.typography.labelMedium)
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
    }
    if (events.isNotEmpty()) {
        TextButton(onClick = { RecentGestures.clear(context) }) { Text(stringResource(R.string.recent_clear)) }
    }
}

private val Check.title: Int
    get() = when (this) {
        Check.ACCESSIBILITY -> R.string.check_accessibility
        Check.NOTIFICATIONS -> R.string.check_notifications
        Check.NOTIFICATION_ACCESS -> R.string.check_listener
        Check.DND_ACCESS -> R.string.check_dnd
        Check.WRITE_SETTINGS -> R.string.check_write
        Check.BATTERY -> R.string.check_battery
    }

private val Check.problem: Int
    get() = when (this) {
        Check.ACCESSIBILITY -> R.string.check_accessibility_problem
        Check.NOTIFICATIONS -> R.string.check_notifications_problem
        Check.NOTIFICATION_ACCESS -> R.string.check_listener_problem
        Check.DND_ACCESS -> R.string.check_dnd_problem
        Check.WRITE_SETTINGS -> R.string.check_write_problem
        Check.BATTERY -> R.string.check_battery_problem
    }

private val Block.label: Int
    get() = when (this) {
        Block.POCKET -> R.string.recent_blocked_pocket
        Block.TOO_SOON -> R.string.recent_blocked_too_soon
        Block.CALL -> R.string.recent_blocked_call
        Block.LOCK_SCREEN -> R.string.recent_blocked_lock
        Block.NEEDS_ACCESS -> R.string.recent_needs_access
        Block.UNAVAILABLE -> R.string.recent_unavailable
    }
