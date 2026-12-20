package com.gesturemate.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Apps where GestureMate stays out of the way: status-bar double-tap, brightness slide, edges, floating button, island. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExclusionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    var apps by remember { mutableStateOf<List<InstalledApps.App>?>(null) }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.Default) { InstalledApps.launchable(context) }
    }
    var excluded by remember { mutableStateOf(Prefs.excludedApps(context)) }
    var ignoreGames by remember { mutableStateOf(Prefs.ignoreGames(context)) }
    var query by remember { mutableStateOf("") }
    // Excluded apps first, in the order they had when the page opened or the search last changed:
    // a switch flipped now doesn't make its row jump under the finger.
    val ordered = remember(apps, query) { apps?.let { excludedFirst(it, Prefs.excludedApps(context), query) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.setting_excluded)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
    ) { insets ->
        LazyColumn(Modifier.fillMaxSize().padding(insets)) {
            item {
                Text(
                    stringResource(R.string.excluded_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                ListItem(
                    content = { Text(stringResource(R.string.excluded_games)) },
                    supportingContent = { Text(stringResource(R.string.excluded_games_sub)) },
                    trailingContent = { SettingsSwitch(ignoreGames) },
                    modifier = Modifier.toggleable(ignoreGames, role = Role.Switch) {
                        ignoreGames = it
                        Prefs.of(context).edit().putBoolean(Prefs.KEY_IGNORE_GAMES, it).apply()
                    },
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    placeholder = { Text(stringResource(R.string.excluded_search)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            val shown = ordered
            if (shown == null) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else {
                if (shown.isEmpty() && query.isNotBlank()) {
                    item {
                        Text(
                            stringResource(R.string.excluded_none_match),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                items(shown, key = { it.packageName }) { app ->
                    val coveredByGames = ignoreGames && app.isGame
                    val checked = coveredByGames || app.packageName in excluded
                    ListItem(
                        leadingContent = { AppIconImage(app.packageName) },
                        content = { Text(app.label) },
                        supportingContent = if (app.isGame) {
                            { Text(stringResource(R.string.excluded_is_game)) }
                        } else {
                            null
                        },
                        trailingContent = {
                            SettingsSwitch(checked, enabled = !coveredByGames)
                        },
                        modifier = Modifier.toggleable(
                            value = checked,
                            enabled = !coveredByGames,
                            role = Role.Switch,
                        ) { on ->
                            Prefs.setExcluded(context, app.packageName, on)
                            excluded = Prefs.excludedApps(context)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppIconImage(packageName: String) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { 40.dp.roundToPx() }
    val icon by produceState<ImageBitmap?>(null, packageName) {
        value = withContext(Dispatchers.IO) {
            InstalledApps.icon(context, packageName, sizePx)?.asImageBitmap()
        }
    }
    Box(Modifier.size(40.dp)) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(40.dp)) }
    }
}
