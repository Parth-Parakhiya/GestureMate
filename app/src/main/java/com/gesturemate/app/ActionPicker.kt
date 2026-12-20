package com.gesturemate.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Label for a choice, with the app's name for "Open an app" and the shortcut's for "App shortcut". */
@Composable
fun actionLabel(choice: ActionChoice): String {
    val context = LocalContext.current
    return if (choice.action == TapAction.OPEN_APP && choice.app != null) {
        val name = remember(choice.app) { ShortcutsPanel.appLabel(context, choice.app) }
        stringResource(R.string.action_open_app_named, name)
    } else if (choice.action == TapAction.APP_SHORTCUT && choice.app != null) {
        // Keyed on the stored shortcut too, so replacing it updates the name.
        remember(choice.app, AppShortcuts.load(context, choice.app)) { AppShortcuts.label(context, choice.app) }
    } else {
        stringResource(choice.action.label)
    }
}

/**
 * Bottom sheet listing every action, grouped like Android's settings.
 * @param screenOff the gesture can run with the screen off: mark which actions still work then
 * @param exclude actions that make no sense here (e.g. the panel inside the panel)
 * @param forBubble a floating-button slot, which also lists the bubble-only actions
 * @param slotKey the preference key of the slot being set; without one, App shortcut isn't offered
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionPickerSheet(
    title: String,
    selected: ActionChoice,
    onPick: (ActionChoice) -> Unit,
    onDismiss: () -> Unit,
    allowNone: Boolean = true,
    screenOff: Boolean = false,
    exclude: Set<TapAction> = emptySet(),
    /** The floating button's slots: the only ones that offer the button's own menu. */
    forBubble: Boolean = false,
    slotKey: String? = null,
) {
    var choosingApp by remember { mutableStateOf(false) }
    var choosingShortcut by rememberSaveable { mutableStateOf(false) }
    if (choosingShortcut && slotKey != null) {
        ShortcutPickerSheet(
            slotKey = slotKey,
            onStored = { onPick(ActionChoice(TapAction.APP_SHORTCUT, slotKey)) },
            onDismiss = { choosingShortcut = false },
        )
        return
    }
    if (choosingApp) {
        AppPickerSheet(
            onPick = { pkg -> onPick(ActionChoice(TapAction.OPEN_APP, pkg)) },
            onDismiss = { choosingApp = false },
        )
        return
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        LazyColumn(Modifier.padding(bottom = 24.dp)) {
            item {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                        .semantics { heading() },
                )
                if (screenOff) {
                    Text(
                        stringResource(R.string.action_screen_off_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                }
            }
            TapAction.Group.entries.forEach { group ->
                val actions = TapAction.entries.filter {
                    it.group == group && it !in exclude && (forBubble || !it.bubbleOnly) && (slotKey != null || !it.noPanel) && (allowNone || it != TapAction.NONE)
                }
                if (actions.isEmpty()) return@forEach
                if (group != TapAction.Group.NONE) {
                    item(key = group.name) {
                        Text(
                            stringResource(group.label),
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.primary,
                            modifier = Modifier
                                .padding(start = 24.dp, top = 16.dp, bottom = 4.dp)
                                .semantics { heading() },
                        )
                    }
                }
                items(actions, key = { it.name }) { action ->
                    val isSelected = selected.action == action
                    val needs = when (action.needs) {
                        TapAction.Needs.DND_ACCESS -> stringResource(R.string.action_needs_dnd)
                        TapAction.Needs.WRITE_SETTINGS -> stringResource(R.string.action_needs_write)
                        TapAction.Needs.NOTHING -> null
                    }
                    ListItem(
                        leadingContent = { Icon(action.icon, contentDescription = null) },
                        content = {
                            Text(
                                if ((action == TapAction.OPEN_APP || action == TapAction.APP_SHORTCUT) && isSelected) actionLabel(selected)
                                else stringResource(action.label),
                            )
                        },
                        supportingContent = needs?.let { { Text(it) } },
                        trailingContent = {
                            when {
                                isSelected -> Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                )
                                screenOff && action.worksScreenOff && action != TapAction.NONE -> Icon(
                                    Icons.Rounded.DarkMode,
                                    contentDescription = stringResource(R.string.action_works_screen_off),
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        colors = ListItemDefaults.colors(
                            containerColor = if (isSelected) scheme.secondaryContainer else Color.Transparent,
                        ),
                        // Selectable, so TalkBack says which action is chosen ("selected").
                        modifier = Modifier.selectable(selected = isSelected, role = Role.RadioButton) {
                            when (action) {
                                TapAction.OPEN_APP -> choosingApp = true
                                TapAction.APP_SHORTCUT -> choosingShortcut = true
                                else -> onPick(ActionChoice(action))
                            }
                        },
                    )
                }
            }
        }
    }
}

/** Searchable list of launchable apps. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPickerSheet(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<InstalledApps.App>?>(null) }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.Default) { InstalledApps.launchable(context) }
    }
    var query by remember { mutableStateOf("") }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val iconPx = with(LocalDensity.current) { 40.dp.roundToPx() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Text(
            stringResource(R.string.picker_choose_app),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            placeholder = { Text(stringResource(R.string.excluded_search)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        val list = apps
        if (list == null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            return@ModalBottomSheet
        }
        val shown = list.filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }
        LazyColumn(Modifier.padding(bottom = 24.dp)) {
            items(shown, key = { it.packageName }) { app ->
                ListItem(
                    leadingContent = {
                        val bitmap = remember(app.packageName) { InstalledApps.icon(context, app.packageName, iconPx) }
                        if (bitmap != null) {
                            Image(bitmap.asImageBitmap(), contentDescription = null, modifier = Modifier.size(40.dp))
                        }
                    },
                    content = { Text(app.label) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(role = Role.Button) {
                        onPick(app.packageName)
                        onDismiss()
                    },
                )
            }
        }
    }
}
