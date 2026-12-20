package com.gesturemate.app

import androidx.compose.ui.platform.LocalContext
import android.os.Build
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Home's search bar. Tapping it opens Android's full-screen search over the page; results come from
 * [SETTINGS_INDEX] in the phone's language and say which page they're on. Picking one opens that
 * page with the row highlighted ([onOpen] gets the pages to open and the row's title).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSearch(onOpen: (path: List<Page>, highlight: String) -> Unit, modifier: Modifier = Modifier) {
    val state = rememberSearchBarState()
    val text = rememberTextFieldState()
    val scope = rememberCoroutineScope()
    val res = LocalResources.current
    val appName = stringResource(R.string.app_name)
    val context = LocalContext.current
    // Asked of the camera only once someone types: Home's first frame doesn't wait for it.
    val facts = remember { lazy { SearchFacts(Build.VERSION.SDK_INT, Torch.supportsLevels(context)) } }
    val pageName: (Page) -> String = { page ->
        when (page) {
            Page.Home -> appName
            is Page.Gesture -> res.getString(page.feature.title)
            Page.Exclusions -> res.getString(R.string.setting_excluded)
            is Page.IslandAlerts -> res.getString(R.string.search_in, res.getString(R.string.island_title), res.getString(page.group.title))
            Page.Disclosure -> res.getString(R.string.disclosure_title)
            Page.Status -> res.getString(R.string.status_title)
            Page.Record -> res.getString(R.string.record_title)
        }
    }
    val input: @Composable () -> Unit = {
        SearchBarDefaults.InputField(
            textFieldState = text,
            searchBarState = state,
            onSearch = {},
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        )
    }
    SearchBar(state = state, inputField = input, modifier = modifier)
    ExpandedFullScreenSearchBar(state = state, inputField = input) {
        val query = text.text.toString()
        val results = remember(query, res) { if (query.isBlank()) emptyList() else search(query, SETTINGS_INDEX, res::getString, pageName, facts.value) }
        if (query.isNotBlank() && results.isEmpty()) {
            Text(
                stringResource(R.string.search_none),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Said as it appears, so a TalkBack user typing hears there's nothing.
                modifier = Modifier.padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        LazyColumn {
            items(results) { e ->
                val title = stringResource(e.title)
                ListItem(
                    content = { Text(title) },
                    supportingContent = { Text(pageName(e.page)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.fillMaxWidth().clickable {
                        scope.launch {
                            state.snapTo(0f)
                            text.clearText()
                        }
                        onOpen(pathTo(e.page), title)
                    },
                )
            }
        }
    }
}
