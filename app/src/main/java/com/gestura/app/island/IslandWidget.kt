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
 * The one app widget the user put in the island. The settings screen picks and binds it (see
 * IslandWidgetSetup); this keeps its view alive and updated while the island is on and the
 * screen is on.
 */
class IslandWidget(private val context: Context) {

    private val host = AppWidgetHost(context, HOST_ID)
    private val manager = AppWidgetManager.getInstance(context)
    private var listening = false
    /** False while the screen is off: nobody sees the widget, so it takes no updates. */
    private var awake = true
    private var shownId = NO_WIDGET

    /** The widget's view, null when none is set (or it was uninstalled). */
    var view: AppWidgetHostView? = null
        private set

    /** Loads the chosen widget; returns whether there is one to show. */
    fun sync(on: Boolean): Boolean {
        val id = if (on) GesturePrefs.int(context, GesturePrefs.ISLAND_WIDGET_ID) else NO_WIDGET
        val info = if (id == NO_WIDGET) null else runCatching { manager.getAppWidgetInfo(id) }.getOrNull()
        if (info == null) {
            if (id != NO_WIDGET && widgetGone(infoMissing = true, providerInstalled = providerInstalled())) forget(id)
            stop()
            return false
        }
        if (id != shownId || view == null) {
            // The island is always dark, so the widget draws its night look.
            val night = Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            }
            val themed = ContextThemeWrapper(context.createConfigurationContext(night), android.R.style.Theme_DeviceDefault)
            view = runCatching { host.createView(themed, id, info) }.getOrNull()
            shownId = id
        }
        listen(awake)
        return view != null
    }

    /** Takes updates only while the screen is on. */
    fun listen(on: Boolean) {
        awake = on
        if (on && view != null && !listening) listening = runCatching { host.startListening() }.isSuccess
        if (!on && listening) {
            runCatching { host.stopListening() }
            listening = false
        }
    }

    fun stop() {
        if (listening) runCatching { host.stopListening() }
        listening = false
        view = null
        shownId = NO_WIDGET
    }

    private fun providerInstalled(): Boolean? {
        val pkg = Prefs.device(context).getString(GesturePrefs.ISLAND_WIDGET_PKG, null)?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: RuntimeException) {
            null
        }
    }

    /** The widget's app was uninstalled: give the id back and clear the choice. */
    private fun forget(id: Int) {
        runCatching { host.deleteAppWidgetId(id) }
        Prefs.device(context).edit()
            .putInt(GesturePrefs.ISLAND_WIDGET_ID, NO_WIDGET)
            .remove(GesturePrefs.ISLAND_WIDGET_PKG)
            .apply()
    }

    companion object {
        /** Gestura's widget host; the settings screen allocates ids under the same one. */
        const val HOST_ID = 0x15A4D
        const val NO_WIDGET = -1
    }
}
