package com.gesturemate.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Why the service isn't running, for the status card and the watchdog's notification. */
enum class OffReason { OFF, STOPPED, ADVANCED_PROTECTION }

/**
 * Null while GestureMate runs. Advanced Protection comes first: it keeps the service off whatever the
 * user does in accessibility settings, so "turn it on again" would be the wrong advice.
 */
fun offReason(serviceOn: Boolean, stopped: Boolean, advancedProtection: Boolean): OffReason? = when {
    serviceOn -> null
    advancedProtection -> OffReason.ADVANCED_PROTECTION
    stopped -> OffReason.STOPPED
    else -> OffReason.OFF
}

/**
 * Android 17 turns off accessibility services that aren't accessibility tools while Advanced
 * Protection is on. Android 16 has Advanced Protection too, but leaves them alone.
 */
fun advancedProtectionBlocks(sdk: Int, enabled: Boolean): Boolean = sdk >= 37 && enabled

/** PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE and PACKAGE_SOURCE_LOCAL_FILE (API 33). */
private val SIDELOADED_SOURCES = setOf(3, 4)

/**
 * Android 13+ blocks accessibility for apps installed from a file until the user allows
 * "restricted settings" in App info. Once GestureMate has been on, they are past it.
 */
fun needsRestrictedGuide(sdk: Int, packageSource: Int, everEnabled: Boolean): Boolean =
    sdk >= 33 && packageSource in SIDELOADED_SOURCES && !everEnabled

fun needsRestrictedGuide(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 33) return false
    val source = runCatching {
        context.packageManager.getInstallSourceInfo(context.packageName).packageSource
    }.getOrDefault(0)
    return needsRestrictedGuide(Build.VERSION.SDK_INT, source, Prefs.everEnabled(context))
}

/** What GestureMate uses accessibility for, and what it never does. Shown before Android's switch. */
@Composable
fun DisclosureContent() {
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(stringResource(R.string.disclosure_intro), style = MaterialTheme.typography.bodyLarge)
        Section(stringResource(R.string.disclosure_uses_title)) {
            InfoRow(Icons.Rounded.TouchApp, stringResource(R.string.disclosure_uses))
            InfoRow(Icons.Rounded.Apps, stringResource(R.string.disclosure_apps))
            InfoRow(Icons.Rounded.Sensors, stringResource(R.string.disclosure_gestures))
            InfoRow(Icons.Rounded.History, stringResource(R.string.disclosure_recents))
            InfoRow(Icons.Rounded.SwapHoriz, stringResource(R.string.disclosure_previous_app))
        }
        Section(stringResource(R.string.disclosure_never_title)) {
            InfoRow(Icons.Rounded.VisibilityOff, stringResource(R.string.disclosure_never_text))
            InfoRow(
                Icons.Rounded.Keyboard,
                stringResource(R.string.disclosure_never_keys),
                stringResource(R.string.disclosure_never_keys_sub),
            )
            InfoRow(Icons.Rounded.CloudOff, stringResource(R.string.disclosure_never_network))
            InfoRow(Icons.Rounded.Block, stringResource(R.string.disclosure_never_share))
        }
        // Its own row, set apart: the one line people should take away.
        ListItem(
            leadingContent = { Icon(Icons.Rounded.Smartphone, contentDescription = null) },
            headlineContent = {
                Text(stringResource(R.string.disclosure_stays), style = MaterialTheme.typography.titleMedium)
            },
            colors = ListItemDefaults.colors(
                containerColor = Color.Transparent,
                headlineColor = MaterialTheme.colorScheme.onPrimaryContainer,
                leadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
            modifier = Modifier.background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(24.dp)),
        )
    }
}

@Composable
private fun InfoRow(icon: ImageVector, title: String, body: String? = null) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = body?.let { { Text(it) } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/**
 * The disclosure as its own page, from Home's "turn on" before GestureMate was ever on. Agree is the
 * only way on to Android's switch; Decline (or Back) returns to an app that keeps working.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DisclosurePage(onAgree: () -> Unit, onDecline: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onDecline) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        bottomBar = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDecline) { Text(stringResource(R.string.disclosure_decline)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onAgree) { Text(stringResource(R.string.disclosure_agree)) }
            }
        },
    ) { insets ->
        Column(
            Modifier
                .fillMaxSize()
                // Insets outside the scroll: the text stops above the buttons instead of running
                // under them (the button row has no background of its own).
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.disclosure_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .semantics { heading() },
            )
            DisclosureContent()
        }
    }
}

/** On a sideloaded install: how to get past Android's "restricted setting" block. */
@Composable
fun RestrictedGuide() {
    val context = LocalContext.current
    NoticeCard(
        icon = Icons.Rounded.Lock,
        title = stringResource(R.string.restricted_title),
        body = stringResource(R.string.restricted_body),
    ) {
        FilledTonalButton(onClick = {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                )
            }
        }) { Text(stringResource(R.string.restricted_button)) }
    }
}

/** Android's security settings, where Advanced Protection lives. */
fun openSecuritySettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
}
