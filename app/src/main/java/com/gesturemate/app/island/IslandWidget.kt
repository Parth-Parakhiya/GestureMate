package com.gesturemate.app.island

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.widget.RemoteViews
import com.gesturemate.app.GesturePrefs
import com.gesturemate.app.Prefs

/**
 * Is the island's widget gone for good? Only when Android has no info for it AND the app that
 * provided it is uninstalled: during an app update the info is briefly missing, and the user's
 * choice must survive that. [providerInstalled] is null when the provider isn't known.
 */
fun widgetGone(infoMissing: Boolean, providerInstalled: Boolean?): Boolean = infoMissing && providerInstalled == false

/**
 * The app widgets the user put in the island, in order. The settings screen picks and binds them
 * (see IslandWidgetSetup); this checks they still exist and makes a widget's view only while its
 * card is on screen ([open] / [close]), so widgets out of view hold no views or pictures. It
 * listens for updates while the island is on and the screen is on.
 */
class IslandWidget(private val context: Context) {

    private val host = Host(context)
    private val manager = AppWidgetManager.getInstance(context)
    private var listening = false
    /** False while the screen is off: nobody sees the widgets, so they take no updates. */
    private var awake = true
    private var shown: List<Pair<WidgetRef, AppWidgetProviderInfo>> = emptyList()

    /** The loaded widgets and their providers' info, in list order. */
    fun widgets(): List<Pair<WidgetRef, AppWidgetProviderInfo>> = shown

    /** Loads the chosen widgets; returns whether there is at least one to show. */
    fun sync(on: Boolean): Boolean {
        val refs = if (on) list(context) else emptyList()
        val loaded = ArrayList<Pair<WidgetRef, AppWidgetProviderInfo>>()
        for (ref in refs) {
            val info = runCatching { manager.getAppWidgetInfo(ref.id) }.getOrNull()
            if (info == null) {
                if (widgetGone(infoMissing = true, providerInstalled = providerInstalled(ref.pkg))) forget(ref.id)
                continue
            }
            loaded += ref to info
        }
        shown = loaded
        if (loaded.isEmpty()) {
            stop()
            return false
        }
        listen(awake)
        return true
    }

    /** A view for widget [id], for a card coming on screen; null if it can't be made. */
    fun open(id: Int): AppWidgetHostView? {
        val info = shown.firstOrNull { it.first.id == id }?.second ?: return null
        // The island is always dark, so widgets draw their night look.
        val night = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
        }
        val themed = ContextThemeWrapper(context.createConfigurationContext(night), android.R.style.Theme_DeviceDefault)
        return runCatching { host.createView(themed, id, info) }.getOrNull()
    }

    /**
     * A card went off screen: its view drops what it drew and ignores further updates. (Android
     * keeps the last view made for an id until another replaces it; this one holds nothing now.)
     */
    fun close(view: AppWidgetHostView) {
        (view as? IslandHostView)?.released = true
        runCatching { view.removeAllViews() }
    }

    /** Takes updates only while the screen is on. */
    fun listen(on: Boolean) {
        awake = on
        if (on && shown.isNotEmpty() && !listening) listening = runCatching { host.startListening() }.isSuccess
        if (!on && listening) {
            runCatching { host.stopListening() }
            listening = false
        }
    }

    fun stop() {
        if (listening) runCatching { host.stopListening() }
        listening = false
        shown = emptyList()
    }

    private class Host(context: Context) : AppWidgetHost(context, HOST_ID) {
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
            IslandHostView(context)
    }

    /** A widget's view that stops drawing updates once its card has gone ([released]). */
    private class IslandHostView(context: Context) : AppWidgetHostView(context) {
        var released = false

        override fun updateAppWidget(remoteViews: RemoteViews?) {
            if (!released) super.updateAppWidget(remoteViews)
        }
    }

    private fun providerInstalled(pkg: String): Boolean? {
        if (pkg.isEmpty()) return null
        return try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: RuntimeException) {
            null
        }
    }

    /** The widget's app was uninstalled: give the id back and take it off the list. */
    private fun forget(id: Int) {
        runCatching { host.deleteAppWidgetId(id) }
        save(context, WidgetList.remove(list(context), id))
    }

    companion object {
        /** GestureMate's widget host; the settings screen allocates ids under the same one. */
        const val HOST_ID = 0x15A4D
        const val NO_WIDGET = -1

        /**
         * The saved widgets. The first read after an update moves the single widget older versions
         * kept (ISLAND_WIDGET_ID/PKG) into the list and removes the old keys.
         */
        fun list(context: Context): List<WidgetRef> {
            val prefs = Prefs.device(context)
            val raw = prefs.getString(GesturePrefs.ISLAND_WIDGETS, null)
            if (!prefs.contains(GesturePrefs.ISLAND_WIDGET_ID) && !prefs.contains(GesturePrefs.ISLAND_WIDGET_PKG)) return WidgetList.parse(raw)
            val migrated = WidgetList.migrate(raw, prefs.getInt(GesturePrefs.ISLAND_WIDGET_ID, NO_WIDGET), prefs.getString(GesturePrefs.ISLAND_WIDGET_PKG, null))
            prefs.edit()
                .putString(GesturePrefs.ISLAND_WIDGETS, WidgetList.encode(migrated))
                .remove(GesturePrefs.ISLAND_WIDGET_ID)
                .remove(GesturePrefs.ISLAND_WIDGET_PKG)
                .apply()
            return migrated
        }

        fun save(context: Context, l: List<WidgetRef>) {
            Prefs.device(context).edit().putString(GesturePrefs.ISLAND_WIDGETS, WidgetList.encode(l)).apply()
        }
    }
}
