package com.gestura.app.island

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import com.gestura.app.GesturePrefs
import com.gestura.app.Prefs

/**
 * Is the island's widget gone for good? Only when Android has no info for it AND the app that
 * provided it is uninstalled: during an app update the info is briefly missing, and the user's
 * choice must survive that. [providerInstalled] is null when the provider isn't known.
 */
fun widgetGone(infoMissing: Boolean, providerInstalled: Boolean?): Boolean = infoMissing && providerInstalled == false

/**
 * The app widgets the user put in the island, in order. The settings screen picks and binds them
 * (see IslandWidgetSetup); this keeps their views alive and updated while the island is on and
 * the screen is on.
 */
class IslandWidget(private val context: Context) {

    private val host = AppWidgetHost(context, HOST_ID)
    private val manager = AppWidgetManager.getInstance(context)
    private var listening = false
    /** False while the screen is off: nobody sees the widgets, so they take no updates. */
    private var awake = true
    private val hostViews = LinkedHashMap<Int, AppWidgetHostView>()
    private var shown: List<WidgetRef> = emptyList()

    /** The loaded widgets' views, in list order. */
    fun views(): List<Pair<WidgetRef, AppWidgetHostView>> = shown.mapNotNull { r -> hostViews[r.id]?.let { r to it } }

    /** The first widget's view, null when none is set (or it was uninstalled). */
    val view: AppWidgetHostView? get() = views().firstOrNull()?.second

    /** Loads the chosen widgets; returns whether there is at least one to show. */
    fun sync(on: Boolean): Boolean {
        val refs = if (on) list(context) else emptyList()
        val loaded = ArrayList<WidgetRef>()
        for (ref in refs) {
            val info = runCatching { manager.getAppWidgetInfo(ref.id) }.getOrNull()
            if (info == null) {
                if (widgetGone(infoMissing = true, providerInstalled = providerInstalled(ref.pkg))) forget(ref.id)
                continue
            }
            if (hostViews[ref.id] == null) {
                // The island is always dark, so widgets draw their night look.
                val night = Configuration(context.resources.configuration).apply {
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
                }
                val themed = ContextThemeWrapper(context.createConfigurationContext(night), android.R.style.Theme_DeviceDefault)
                runCatching { host.createView(themed, ref.id, info) }.getOrNull()?.let { hostViews[ref.id] = it }
            }
            if (hostViews[ref.id] != null) loaded += ref
        }
        hostViews.keys.retainAll(loaded.map { it.id }.toSet())
        shown = loaded
        if (loaded.isEmpty()) {
            stop()
            return false
        }
        listen(awake)
        return true
    }

    /** Takes updates only while the screen is on. */
    fun listen(on: Boolean) {
        awake = on
        if (on && hostViews.isNotEmpty() && !listening) listening = runCatching { host.startListening() }.isSuccess
        if (!on && listening) {
            runCatching { host.stopListening() }
            listening = false
        }
    }

    fun stop() {
        if (listening) runCatching { host.stopListening() }
        listening = false
        hostViews.clear()
        shown = emptyList()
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
        /** Gestura's widget host; the settings screen allocates ids under the same one. */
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
