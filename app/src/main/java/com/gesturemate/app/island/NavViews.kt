package com.gesturemate.app.island

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/** The texts of a notification's custom view, by the resource entry name of each TextView, and its icon. */
class NavTexts(val texts: Map<String, String>, val icon: Bitmap?) {
    fun first(vararg names: String): String? = names.firstNotNullOfOrNull { texts[it]?.takeIf { t -> t.isNotBlank() } }
}

/**
 * Some navigation apps (Google Maps among them) put the turn in a custom notification view, not
 * in the title and text. This builds that view in GestureMate's process, as the shade would, and reads
 * its TextViews by entry name ("nav_title", "nav_description", "nav_time"...). Layouts change
 * between app versions, so everything is guarded, and a notification is read at most once a second.
 */
object NavViews {
    private const val MIN_GAP_MS = 1000L
    private val icons = listOf("nav_notification_icon", "right_icon", "icon")
    private class Entry(val at: Long, val texts: NavTexts?)
    private val cache = HashMap<String, Entry>()

    fun read(context: Context, key: String, n: Notification): NavTexts? {
        val now = SystemClock.uptimeMillis()
        cache[key]?.let { if (now - it.at < MIN_GAP_MS) return it.texts }
        val texts = runCatching { load(context, n) }.getOrNull()
        cache[key] = Entry(now, texts)
        return texts
    }

    fun forget(key: String) {
        cache.remove(key)
    }

    @Suppress("DEPRECATION") // contentView/bigContentView are how custom views are carried
    private fun load(context: Context, n: Notification): NavTexts? {
        val remote = n.contentView ?: n.bigContentView ?: return null
        val root = remote.apply(context, FrameLayout(context))
        val texts = LinkedHashMap<String, String>()
        var icon: Bitmap? = null
        var iconRank = Int.MAX_VALUE
        fun walk(v: View) {
            val name = if (v.id != View.NO_ID) runCatching { v.resources.getResourceEntryName(v.id) }.getOrNull() else null
            if (name != null) {
                when (v) {
                    is TextView -> v.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts.putIfAbsent(name, it) }
                    is ImageView -> {
                        val rank = icons.indexOf(name)
                        if (rank in 0 until iconRank) {
                            v.drawable?.let { d ->
                                val size = 96
                                val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                                d.setBounds(0, 0, size, size)
                                d.draw(Canvas(b))
                                icon = b
                                iconRank = rank
                            }
                        }
                    }
                }
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return if (texts.isEmpty() && icon == null) null else NavTexts(texts, icon)
    }
}
