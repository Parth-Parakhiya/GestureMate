package com.gesturemate.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * App shortcuts (the older CREATE_SHORTCUT kind): one is stored per slot, on this phone only (device
 * prefs, not backed up) because it may hold a phone number or an address. Never logged.
 */
object AppShortcuts {
    const val PREFIX = "app_shortcut_"
    private const val ICON_PX = 96

    data class Stored(val name: String, val uri: String, val iconPng: String?)

    fun key(slotKey: String) = PREFIX + slotKey

    fun load(context: Context, slotKey: String): Stored? {
        val raw = Prefs.device(context).getString(key(slotKey), null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            Stored(o.getString("name"), o.getString("uri"), o.optString("icon").takeIf { it.isNotEmpty() })
        }.getOrNull()
    }

    fun store(context: Context, slotKey: String, value: Stored) {
        val o = JSONObject().put("name", value.name).put("uri", value.uri)
        value.iconPng?.let { o.put("icon", it) }
        Prefs.device(context).edit().putString(key(slotKey), o.toString()).apply()
    }

    fun clear(context: Context, slotKey: String) {
        Prefs.device(context).edit().remove(key(slotKey)).apply()
    }

    /** What a picker row reads for a slot: the stored name, or "set up again". */
    fun label(context: Context, slotKey: String): String =
        load(context, slotKey)?.name ?: context.getString(R.string.s8_shortcut_missing)

    /**
     * Reads a CREATE_SHORTCUT result; null when the app made a home-screen-only shortcut, or one
     * that can't be read (on Android 12, extras holding another app's own classes throw on reading).
     */
    fun fromResult(context: Context, data: Intent?): Stored? = runCatching { read(context, data) }.getOrNull()

    @Suppress("DEPRECATION") // The legacy extras are all an app can still hand over without the launcher role.
    private fun read(context: Context, data: Intent?): Stored? {
        data ?: return null
        val target = data.getParcelableExtra<Intent>(Intent.EXTRA_SHORTCUT_INTENT) ?: return null
        val name = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME)?.takeIf { it.isNotBlank() } ?: return null
        val icon = data.getParcelableExtra<Bitmap>(Intent.EXTRA_SHORTCUT_ICON)
            ?: data.getParcelableExtra<Intent.ShortcutIconResource>(Intent.EXTRA_SHORTCUT_ICON_RESOURCE)?.let { res ->
                runCatching {
                    val other = context.packageManager.getResourcesForApplication(res.packageName)
                    val drawable = other.getDrawable(other.getIdentifier(res.resourceName, null, null), null)
                    val bitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
                    drawable.setBounds(0, 0, ICON_PX, ICON_PX)
                    drawable.draw(Canvas(bitmap))
                    bitmap
                }.getOrNull()
            }
        return Stored(name, target.toUri(Intent.URI_INTENT_SCHEME), icon?.let(::encodeIcon))
    }

    private fun encodeIcon(bitmap: Bitmap): String {
        val scaled = Bitmap.createScaledBitmap(bitmap, ICON_PX, ICON_PX, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun decodeIcon(png: String?): Bitmap? = png?.let {
        runCatching { Base64.decode(it, Base64.NO_WRAP).let { b -> BitmapFactory.decodeByteArray(b, 0, b.size) } }.getOrNull()
    }

    /** Apps that offer shortcuts to create. */
    fun creators(context: Context): List<ResolveInfo> =
        context.packageManager.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT), 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .sortedBy { it.loadLabel(context.packageManager).toString().lowercase() }
}

/**
 * Lists the apps that can make a shortcut and starts the chosen one's own setup screen. When it
 * returns a shortcut GestureMate may start, it is stored and [onStored] runs; otherwise (none returned,
 * or one [ShortcutIntent.sanitize] refuses) nothing is stored and the user is told it only works on
 * the home screen, which is where it can still be used.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortcutPickerSheet(slotKey: String, onStored: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        // Refused now rather than stored and refused at every run as "not set up".
        val stored = AppShortcuts.fromResult(context, result.data)
            ?.takeIf { ShortcutIntent.sanitize(context, it.uri) != null }
        if (stored == null) {
            Toast.makeText(context, R.string.s8_shortcut_home_only, Toast.LENGTH_LONG).show()
        } else {
            AppShortcuts.store(context, slotKey, stored)
            onStored()
        }
    }
    val creators = remember { AppShortcuts.creators(context) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(
            stringResource(R.string.s8_shortcut_pick),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.padding(bottom = 24.dp)) {
            items(creators, key = { it.activityInfo.packageName + "/" + it.activityInfo.name }) { info ->
                val pm = context.packageManager
                ListItem(
                    leadingContent = {
                        val icon = remember(info) {
                            runCatching { info.loadIcon(pm).toBitmapOrNull(80) }.getOrNull()
                        }
                        if (icon != null) Image(icon.asImageBitmap(), contentDescription = null, modifier = Modifier.size(40.dp))
                    },
                    content = { Text(info.loadLabel(pm).toString()) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(role = Role.Button) {
                        val start = Intent(Intent.ACTION_CREATE_SHORTCUT)
                            .setClassName(info.activityInfo.packageName, info.activityInfo.name)
                        runCatching { launcher.launch(start) }
                    },
                )
            }
        }
    }
}

private fun android.graphics.drawable.Drawable.toBitmapOrNull(size: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    setBounds(0, 0, size, size)
    draw(Canvas(bitmap))
    return bitmap
}
