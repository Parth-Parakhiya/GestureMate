package com.gesturemate.app

import androidx.compose.runtime.DisposableEffect
import android.content.SharedPreferences
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    scroll: ScrollState,
    appBar: TopAppBarState,
    status: AppStatus,
    onOpenAccessibility: () -> Unit,
    onAddTile: (() -> Unit)?,
    onLockNow: () -> Unit,
    onRemindChanged: (Boolean) -> Unit,
    onDismissChecks: () -> Unit,
    onOpenExclusions: () -> Unit,
    onOpenFeature: (Feature) -> Unit,
    onReportByEmail: () -> Unit,
    onReportOnGitHub: () -> Unit,
    onSearch: (path: List<Page>, highlight: String) -> Unit,
    /** The full-screen disclosure, before Android's switch the first time. */
    onShowDisclosure: () -> Unit,
    onOpenStatus: () -> Unit,
    /** The testers' recording page: a long press on "Report a problem". */
    onOpenRecording: () -> Unit,
    /** Ends a pause (the Paused card's button). */
    onResume: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    var feedback by remember { mutableStateOf(Prefs.feedback(context)) }
    var fade by remember { mutableStateOf(Prefs.fade(context)) }
    var remind by remember { mutableStateOf(Prefs.remind(context)) }
    val doubleTapOn = featureOn(Feature.DOUBLE_TAP)
    val homeEnabled = Prefs.homeEnabled(context) && doubleTapOn
    val lockScreenEnabled = Prefs.lockScreen(context) && doubleTapOn

    var showReport by remember { mutableStateOf(false) }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(appBar)

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(insets)
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SettingsSearch(onOpen = onSearch, modifier = Modifier.fillMaxWidth())
            StatusCard(
                status = status,
                anyEnabled = doubleTapOn || gesturesOn(context) > 0,
                onNames = Feature.entries.filter { featureOn(it) }.map { stringResource(it.title) },
                // The disclosure comes first until the user has tapped Agree on it (having the
                // service on once doesn't count: it may have been turned on from Android's settings).
                onTurnOn = { if (Prefs.disclosureAgreed(context)) onOpenAccessibility() else onShowDisclosure() },
                onOpenSettings = onOpenAccessibility,
                onOpenSecurity = { openSecuritySettings(context) },
                attention = attentionCount(StatusChecks.problems(context, status)),
                onOpenStatus = onOpenStatus,
                onResume = onResume,
            )
            if (!status.serviceOn && !status.advancedProtection && needsRestrictedGuide(context)) RestrictedGuide()

            if (status.conflict) ConflictCard(onOpenSettings = onOpenAccessibility)

            if (status.touchExploration) {
                NoticeCard(
                    icon = Icons.Filled.Info,
                    title = stringResource(R.string.talkback_title),
                    body = stringResource(R.string.talkback_body),
                    content = onAddTile?.let { add ->
                        {
                            FilledTonalButton(onClick = add) { Text(stringResource(R.string.more_tile)) }
                        }
                    },
                )
            }

            val checks = buildList {
                if (homeEnabled) add(QuickCheck(R.string.check_home, status.homeChecked))
                if (lockScreenEnabled) add(QuickCheck(R.string.check_lock_screen, status.lockScreenChecked))
                if (homeEnabled) add(QuickCheck(R.string.check_drawer, status.drawerChecked))
            }
            if (status.serviceOn && !status.serviceStopped && !status.checksDismissed &&
                checks.any { !it.done }
            ) {
                QuickCheckCard(checks = checks, onDismiss = onDismissChecks)
            }

            IslandCard(onOpen = { onOpenFeature(Feature.ISLAND) })

            // Every gesture, grouped the way Pixel's Settings would group them. Protection & more
            // also holds the settings that apply to all gestures.
            homeGroups().forEach { (section, features) ->
                Section(stringResource(section.title)) {
                    features.forEach { feature -> HubRow(feature, onOpen = { onOpenFeature(feature) }) }
                    if (section == Feature.Section.PROTECTION) {
                        OptionsRow(
                            stringResource(R.string.setting_feedback),
                            listOf(
                                FeedbackMode.ALL to stringResource(R.string.feedback_all),
                                FeedbackMode.VIBRATION to stringResource(R.string.feedback_vibration),
                                FeedbackMode.OFF to stringResource(R.string.feedback_off),
                            ),
                            feedback,
                        ) {
                            feedback = it
                            prefs.edit().putString(Prefs.KEY_FEEDBACK, it.name).apply()
                        }
                        SwitchRow(
                            title = stringResource(R.string.setting_fade),
                            subtitle = stringResource(R.string.setting_fade_sub),
                            checked = fade,
                        ) {
                            fade = it
                            prefs.edit().putBoolean(Prefs.KEY_FADE, it).apply()
                        }
                        ExcludedAppsRow(onOpenExclusions)
                    }
                }
            }

            Section(stringResource(R.string.section_more)) {
                SwitchRow(
                    title = stringResource(R.string.setting_remind),
                    subtitle = stringResource(R.string.setting_remind_sub),
                    checked = remind,
                ) {
                    remind = it
                    prefs.edit().putBoolean(Prefs.KEY_REMIND, it).apply()
                    onRemindChanged(it)
                }
                if (onAddTile != null) {
                    ActionRow(
                        title = stringResource(R.string.more_tile),
                        subtitle = stringResource(R.string.more_tile_sub),
                        action = stringResource(R.string.more_tile_btn),
                        onClick = onAddTile,
                    )
                }
                ActionRow(
                    title = stringResource(R.string.more_lock),
                    subtitle = stringResource(R.string.more_lock_sub),
                    action = stringResource(R.string.more_lock_btn),
                    enabled = status.serviceOn && !status.serviceStopped,
                    onClick = onLockNow,
                )
                ActionRow(
                    title = stringResource(R.string.more_feedback),
                    subtitle = stringResource(R.string.more_feedback_sub),
                    action = stringResource(R.string.more_feedback_btn),
                    onClick = { showReport = true },
                    onLongPress = onOpenRecording,
                    longPressLabel = stringResource(R.string.record_title),
                )
            }

            PrivacyNote()
        }
    }

    if (showReport) {
        AlertDialog(
            onDismissRequest = { showReport = false },
            title = { Text(stringResource(R.string.more_feedback)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.feedback_choose))
                    FilledTonalButton(
                        onClick = { showReport = false; onReportByEmail() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.feedback_email)) }
                    FilledTonalButton(
                        onClick = { showReport = false; onReportOnGitHub() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.feedback_github)) }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showReport = false }) { Text(stringResource(R.string.dialog_cancel)) }
            },
        )
    }

}

/** Apps where the status-bar strip, edge handles and floating button stay out of the way. */
@Composable
private fun ExcludedAppsRow(onOpen: () -> Unit) {
    val context = LocalContext.current
    val excludedCount = Prefs.excludedApps(context).size
    PickerRow(
        title = stringResource(R.string.setting_excluded),
        value = when {
            Prefs.ignoreGames(context) && excludedCount > 0 ->
                pluralStringResource(R.plurals.setting_excluded_games_and, excludedCount, excludedCount)
            Prefs.ignoreGames(context) -> stringResource(R.string.setting_excluded_games)
            excludedCount > 0 -> pluralStringResource(R.plurals.setting_excluded_count, excludedCount, excludedCount)
            else -> stringResource(R.string.setting_excluded_none)
        },
        onClick = onOpen,
    )
}

/**
 * The island gets a card of its own at the top, like the hero card on Pixel's Settings pages: a
 * live preview of the pill at the chosen size, its switch, and the way into its settings.
 */
@Composable
private fun IslandCard(onOpen: () -> Unit) {
    val context = LocalContext.current
    val on = featureOn(Feature.ISLAND)
    val haptic = rememberToggleHaptic()
    val scheme = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IslandPreviewStrip(on)
            // Title and switch read as one control: "Island, on".
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .toggleable(
                        value = on,
                        role = Role.Switch,
                        onValueChange = { haptic(it); setFeatureOn(context, Feature.ISLAND, it) },
                    )
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.island_title), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.island_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
                SettingsSwitch(on)
            }
            FilledTonalButton(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.island_card_open))
            }
        }
    }
}

/** The double-tap page: where it works, what it does, and how fast. */
@Composable
internal fun DoubleTapOptions(onOpenExclusions: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    var homeEnabled by remember { mutableStateOf(Prefs.homeEnabled(context)) }
    var lockScreenEnabled by remember { mutableStateOf(Prefs.lockScreen(context)) }
    var statusBar by remember { mutableStateOf(Prefs.statusBar(context)) }
    var timeout by remember { mutableIntStateOf(Prefs.timeout(context).toInt()) }
    var doubleAction by remember { mutableStateOf(Prefs.doubleAction(context)) }
    var tripleAction by remember { mutableStateOf(Prefs.tripleAction(context)) }
    var picking by rememberSaveable { mutableStateOf<ActionSlot?>(null) }

    // The page's main switch changes all three at once; follow it.
    DisposableEffect(Unit) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                Prefs.KEY_HOME -> homeEnabled = Prefs.homeEnabled(context)
                Prefs.KEY_LOCK_SCREEN -> lockScreenEnabled = Prefs.lockScreen(context)
                Prefs.KEY_STATUS_BAR -> statusBar = Prefs.statusBar(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    Section(stringResource(R.string.section_where)) {
        SwitchRow(
            title = stringResource(R.string.setting_home),
            subtitle = stringResource(R.string.setting_home_sub),
            checked = homeEnabled,
        ) {
            homeEnabled = it
            prefs.edit().putBoolean(Prefs.KEY_HOME, it).apply()
        }
        SwitchRow(
            title = stringResource(R.string.setting_lock_screen),
            subtitle = stringResource(R.string.setting_lock_screen_sub),
            checked = lockScreenEnabled,
        ) {
            lockScreenEnabled = it
            prefs.edit().putBoolean(Prefs.KEY_LOCK_SCREEN, it).apply()
        }
        SwitchRow(
            title = stringResource(R.string.setting_status_bar),
            subtitle = stringResource(R.string.setting_status_bar_sub),
            checked = statusBar,
        ) {
            statusBar = it
            prefs.edit().putBoolean(Prefs.KEY_STATUS_BAR, it).apply()
        }
        if (statusBar) ExcludedAppsRow(onOpenExclusions)
    }

    Section(stringResource(R.string.section_actions)) {
        PickerRow(
            title = stringResource(R.string.setting_double_action),
            value = actionLabel(doubleAction),
            onClick = { picking = ActionSlot.DOUBLE },
        )
        PickerRow(
            title = stringResource(R.string.setting_triple_action),
            value = actionLabel(tripleAction),
            hint = if (!tripleAction.isNone) stringResource(R.string.setting_triple_hint) else null,
            onClick = { picking = ActionSlot.TRIPLE },
        )
        SpeedSlider(timeout) {
            timeout = it
            prefs.edit().putInt(Prefs.KEY_TIMEOUT, it).apply()
        }
    }

    Section(stringResource(R.string.g_try)) {
        Text(
            text = stringResource(R.string.practice_sub),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        PracticePad(timeoutMs = timeout)
    }

    picking?.let { slot ->
        ActionPickerSheet(
            title = stringResource(
                if (slot == ActionSlot.DOUBLE) R.string.setting_double_action
                else R.string.setting_triple_action
            ),
            allowNone = slot == ActionSlot.TRIPLE,
            slotKey = if (slot == ActionSlot.DOUBLE) Prefs.DOUBLE_TAP.key else Prefs.TRIPLE_TAP.key,
            selected = if (slot == ActionSlot.DOUBLE) doubleAction else tripleAction,
            onPick = { choice ->
                if (slot == ActionSlot.DOUBLE) {
                    doubleAction = choice
                    GesturePrefs.setAction(context, Prefs.DOUBLE_TAP, choice)
                } else {
                    tripleAction = choice
                    GesturePrefs.setAction(context, Prefs.TRIPLE_TAP, choice)
                }
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

private enum class ActionSlot { DOUBLE, TRIPLE }

private data class QuickCheck(val label: Int, val done: Boolean)

// ---- Status -----------------------------------------------------------------

/** What Home's status card shows: the first that applies, most urgent first. */
internal enum class HomeCard { OFF, PAUSED, ATTENTION, ALL_OFF, READY }

internal fun homeCard(off: OffReason?, paused: Boolean, attention: Int, anyEnabled: Boolean): HomeCard = when {
    off != null -> HomeCard.OFF
    paused -> HomeCard.PAUSED
    attention > 0 -> HomeCard.ATTENTION
    !anyEnabled -> HomeCard.ALL_OFF
    else -> HomeCard.READY
}

@Composable
private fun StatusCard(
    status: AppStatus,
    anyEnabled: Boolean,
    /** The names of the features that are on, in the list's order. */
    onNames: List<String>,
    /** Status rows that need attention (GestureMate being off not counted). */
    attention: Int,
    onTurnOn: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenStatus: () -> Unit,
    onResume: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val reason = offReason(status.serviceOn && !status.serviceStopped, status.serviceStopped, status.advancedProtection)
    val card = homeCard(reason, status.paused, attention, anyEnabled)
    // Off, paused and "needs attention" all want the user to act: the warning colours.
    val warn = card == HomeCard.OFF || card == HomeCard.PAUSED || card == HomeCard.ATTENTION
    val container by animateColorAsState(
        if (warn) scheme.errorContainer else scheme.primaryContainer, label = "status-bg"
    )
    val content = if (warn) scheme.onErrorContainer else scheme.onPrimaryContainer

    data class Look(val icon: ImageVector, val title: String, val body: String)
    val look = when (card) {
        HomeCard.OFF -> when (reason) {
            OffReason.ADVANCED_PROTECTION ->
                Look(Icons.Filled.Shield, stringResource(R.string.status_ap_title), stringResource(R.string.status_ap_body))
            OffReason.STOPPED ->
                Look(Icons.Filled.Refresh, stringResource(R.string.status_stopped_title), stringResource(R.string.status_stopped_body))
            else -> Look(Icons.Filled.Warning, stringResource(R.string.status_off_title), stringResource(R.string.status_off_body))
        }
        HomeCard.PAUSED ->
            Look(Icons.Filled.PauseCircle, stringResource(R.string.status_pause_title), stringResource(R.string.status_pause_body))
        HomeCard.ATTENTION -> Look(
            Icons.Filled.Warning,
            pluralStringResource(R.plurals.status_attention_title, attention, attention),
            stringResource(R.string.status_attention_body),
        )
        HomeCard.ALL_OFF ->
            Look(Icons.Filled.PauseCircle, stringResource(R.string.status_all_off_title), stringResource(R.string.status_all_off_body))
        HomeCard.READY -> {
            // What's on, by name, so the card says what GestureMate is doing for you right now.
            val summary = statusSummary(onNames)
            val names = summary.shown.joinToString(", ")
            val body = if (summary.more > 0) {
                pluralStringResource(R.plurals.status_on_some, summary.more, names, summary.more)
            } else {
                stringResource(R.string.status_on_list, names)
            }
            Look(Icons.Filled.CheckCircle, stringResource(R.string.status_on_title), body)
        }
    }

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            // The whole card opens the Status page: what GestureMate needs, recent gestures, pause.
            .clickable(onClickLabel = stringResource(R.string.status_open_label), role = Role.Button, onClick = onOpenStatus),
    ) {
        Column(
            Modifier
                .padding(24.dp)
                .animateContentSize()
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(content.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(look.icon, contentDescription = null, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                look.title,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(6.dp))
            Text(look.body, style = MaterialTheme.typography.bodyLarge)

            if (warn) {
                Spacer(Modifier.height(20.dp))
                val protectedOff = reason == OffReason.ADVANCED_PROTECTION
                Button(
                    onClick = when {
                        card == HomeCard.PAUSED -> onResume
                        card == HomeCard.ATTENTION -> onOpenStatus
                        protectedOff -> onOpenSecurity
                        status.serviceOn -> onOpenSettings
                        else -> onTurnOn
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.error,
                        contentColor = scheme.onError,
                    ),
                ) {
                    Text(
                        stringResource(
                            when {
                                card == HomeCard.PAUSED -> R.string.status_resume
                                card == HomeCard.ATTENTION -> R.string.status_attention_button
                                protectedOff -> R.string.status_ap_button
                                else -> R.string.status_off_button
                            },
                        ),
                    )
                }
                if (card == HomeCard.OFF && !protectedOff) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.status_off_steps),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConflictCard(onOpenSettings: () -> Unit) {
    NoticeCard(
        icon = Icons.Filled.Info,
        title = stringResource(R.string.conflict_title),
        body = stringResource(R.string.conflict_body),
    ) {
        FilledTonalButton(onClick = onOpenSettings) {
            Text(stringResource(R.string.conflict_button))
        }
    }
}

@Composable
private fun QuickCheckCard(checks: List<QuickCheck>, onDismiss: () -> Unit) {
    NoticeCard(
        icon = Icons.Filled.CheckCircle,
        title = stringResource(R.string.check_title),
        body = stringResource(R.string.check_body),
    ) {
        checks.forEach { check ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 4.dp),
            ) {
                if (check.done) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                } else {
                    Box(
                        Modifier
                            .size(20.dp)
                            .padding(2.dp)
                            .border(2.dp, MaterialTheme.colorScheme.onTertiaryContainer, CircleShape)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(stringResource(check.label), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(4.dp))
        // The card's own text colour: the theme's primary can be as light as the card in dark theme.
        TextButton(
            onClick = onDismiss,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer),
        ) { Text(stringResource(R.string.check_dismiss)) }
    }
}

@Composable
internal fun NoticeCard(
    icon: ImageVector,
    title: String,
    body: String,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = scheme.tertiaryContainer,
            contentColor = scheme.onTertiaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(body, style = MaterialTheme.typography.bodyMedium)
                if (content != null) {
                    Spacer(Modifier.height(12.dp))
                    content()
                }
            }
        }
    }
}

// ---- Dialogs ----------------------------------------------------------------

// ---- Building blocks --------------------------------------------------------

@Composable
internal fun Section(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(start = 16.dp, bottom = 8.dp)
                .semantics { heading() },
        )
        // Each row is its own rounded segment with a small gap, as in Android 16 Settings.
        SegmentedColumn(Modifier.fillMaxWidth(), content)
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val haptic = rememberToggleHaptic()
    ListItem(
        content = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { SettingsSwitch(checked) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = searchHighlight(title).toggleable(
            value = checked,
            role = Role.Switch,
            onValueChange = { haptic(it); onChange(it) },
        ),
    )
}

@Composable
internal fun PickerRow(title: String, value: String, hint: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
    ListItem(
        content = { Text(title) },
        supportingContent = {
            Column {
                Text(value, color = MaterialTheme.colorScheme.primary)
                if (hint != null) {
                    Text(
                        hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = searchHighlight(title)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f),
    )
}

@Composable
internal fun ActionRow(
    title: String,
    subtitle: String,
    action: String,
    enabled: Boolean = true,
    /** A hidden extra on a long press of the row (not of its button); [longPressLabel] names it for TalkBack. */
    onLongPress: (() -> Unit)? = null,
    longPressLabel: String? = null,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val currentLongPress by rememberUpdatedState(onLongPress)
    var modifier = searchHighlight(title)
    if (onLongPress != null) {
        modifier = modifier
            // Watches before the button does (Initial pass) so the whole row, button included, can be held.
            // Keyed on Unit: a recomposition mid-hold must not cancel it.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    // Held still for the long-press time; lifting, moving past the touch slop (a scroll)
                    // or someone else consuming the touch cancels it.
                    val held = try {
                        withTimeout(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                val c = e.changes.firstOrNull { it.id == down.id }
                                if (c == null || !c.pressed || c.isConsumed ||
                                    (c.position - down.position).getDistance() > viewConfiguration.touchSlop
                                ) break
                            }
                        }
                        false
                    } catch (_: PointerEventTimeoutCancellationException) {
                        true
                    }
                    if (held) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentLongPress?.invoke()
                        // Swallow the rest of this press so the button under the finger doesn't also click.
                        do {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            e.changes.forEach { it.consume() }
                        } while (e.changes.any { it.pressed })
                    }
                }
            }
            // TalkBack users can't long press the row; they get the same thing as an action.
            .semantics {
                customActions = listOf(CustomAccessibilityAction(longPressLabel.orEmpty()) { currentLongPress?.invoke(); true })
            }
    }
    ListItem(
        content = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            FilledTonalButton(onClick = onClick, enabled = enabled) { Text(action) }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = modifier,
    )
}

@Composable
private fun SpeedSlider(timeoutMs: Int, onChange: (Int) -> Unit) {
    val range = Prefs.MIN_TIMEOUT..Prefs.MAX_TIMEOUT
    val steps = (Prefs.MAX_TIMEOUT - Prefs.MIN_TIMEOUT) / Prefs.TIMEOUT_STEP - 1

    val label = stringResource(R.string.setting_speed)
    val valueText = stringResource(R.string.setting_speed_value, timeoutMs)

    Column(searchHighlight(label).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        val sliderState = rememberSliderState(
            value = timeoutMs.toFloat(),
            steps = steps,
            trackRange = range.first.toFloat()..range.last.toFloat(),
        )
        sliderState.value = timeoutMs.toFloat() // follow external changes
        Slider(
            state = sliderState,
            onValueChange = { v ->
                val snapped = (v / Prefs.TIMEOUT_STEP).roundToInt() * Prefs.TIMEOUT_STEP
                onChange(snapped.coerceIn(range))
            },
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = valueText
            },
        )
        Row {
            Text(
                stringResource(R.string.setting_speed_fast),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.setting_speed_slow),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---- Practice pad -----------------------------------------------------------

private sealed interface PadState {
    data object Idle : PadState
    data object Waiting : PadState
    data class Hit(val gapMs: Long) : PadState
    data class TooSlow(val gapMs: Long) : PadState
}

/** What a tap on the practice pad means, from the gap since the one before it. */
enum class PadVerdict { FIRST, HIT, TOO_SLOW }

/**
 * The real detector's rule: within [timeoutMs] counts. Up to half as long again is "Too slow",
 * close enough to be a try at a double-tap; slower than that starts over. [gapMs] null: the first tap.
 */
fun judgeGap(gapMs: Long?, timeoutMs: Int): PadVerdict = when {
    gapMs == null -> PadVerdict.FIRST
    gapMs <= timeoutMs -> PadVerdict.HIT
    gapMs <= timeoutMs * 3L / 2 -> PadVerdict.TOO_SLOW
    else -> PadVerdict.FIRST
}

/** Uses the same timing rule as the real detector so users can tune the speed. */
@Composable
internal fun PracticePad(timeoutMs: Int) {
    var lastDownAt by remember { mutableLongStateOf(0L) }
    var state by remember { mutableStateOf<PadState>(PadState.Idle) }

    LaunchedEffect(state) {
        if (state is PadState.Hit || state is PadState.TooSlow) {
            delay(1800)
            state = PadState.Idle
        }
    }

    val scheme = MaterialTheme.colorScheme
    val hit = state is PadState.Hit
    val bg by animateColorAsState(
        if (hit) scheme.primary else scheme.surfaceContainerHighest, label = "pad-bg"
    )
    val fg = if (hit) scheme.onPrimary else scheme.onSurfaceVariant

    val (icon: ImageVector, message: String) = when (val s = state) {
        PadState.Idle -> Icons.Filled.Lock to stringResource(R.string.practice_idle)
        PadState.Waiting -> Icons.Filled.Lock to stringResource(R.string.practice_waiting)
        is PadState.Hit -> Icons.Filled.CheckCircle to
            stringResource(R.string.practice_hit, s.gapMs)
        is PadState.TooSlow -> Icons.Filled.Info to
            stringResource(R.string.practice_slow, s.gapMs)
    }

    Box(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .heightIn(min = 168.dp) // grows with large fonts instead of clipping
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            // TalkBack reads the result aloud as it changes.
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .pointerInput(timeoutMs) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val now = down.uptimeMillis
                    val gap = if (lastDownAt != 0L) now - lastDownAt else null
                    val verdict = judgeGap(gap, timeoutMs)
                    // The result shows for less time than a uiautomator dump takes: the checks read this.
                    if (BuildConfig.DEBUG) android.util.Log.d("GestureMate", "pad $verdict ${gap ?: 0} ms")
                    state = when (verdict) {
                        PadVerdict.HIT -> {
                            lastDownAt = 0L
                            PadState.Hit(gap!!)
                        }
                        PadVerdict.TOO_SLOW -> {
                            lastDownAt = now
                            PadState.TooSlow(gap!!)
                        }
                        PadVerdict.FIRST -> {
                            lastDownAt = now
                            PadState.Waiting
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 24.dp),
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                message,
                color = fg,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        }
    }
}

// ---- Footer -----------------------------------------------------------------

@Composable
private fun PrivacyNote() {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Filled.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.privacy_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
