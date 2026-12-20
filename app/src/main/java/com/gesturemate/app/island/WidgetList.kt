package com.gesturemate.app.island

/** One app widget in the island: its id under [IslandWidget.HOST_ID] and the app that provides it. */
data class WidgetRef(val id: Int, val pkg: String)

/** The island's widgets, in order, saved as "id:package,id:package". */
object WidgetList {
    const val MAX = 4

    fun parse(s: String?): List<WidgetRef> {
        if (s.isNullOrEmpty()) return emptyList()
        val out = ArrayList<WidgetRef>()
        for (part in s.split(',')) {
            val at = part.indexOf(':')
            if (at < 0) continue
            val id = part.substring(0, at).toIntOrNull() ?: continue
            if (id <= 0 || out.any { it.id == id }) continue
            out += WidgetRef(id, part.substring(at + 1))
            if (out.size == MAX) break
        }
        return out
    }

    fun encode(l: List<WidgetRef>): String = l.joinToString(",") { "${it.id}:${it.pkg}" }

    /** Appends [r]; ignored when the list is full or already has that id. */
    fun add(l: List<WidgetRef>, r: WidgetRef): List<WidgetRef> =
        if (l.size >= MAX || l.any { it.id == r.id }) l else l + r

    fun remove(l: List<WidgetRef>, id: Int): List<WidgetRef> = l.filter { it.id != id }

    /** Moves the widget [delta] places (negative is up), stopping at either end. */
    fun move(l: List<WidgetRef>, id: Int, delta: Int): List<WidgetRef> {
        val from = l.indexOfFirst { it.id == id }
        if (from < 0) return l
        val to = (from + delta).coerceIn(0, l.size - 1)
        if (to == from) return l
        return l.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** The saved list; if there is none, the single widget older versions kept ([oldId] is -1 or 0 for none). */
    fun migrate(list: String?, oldId: Int, oldPkg: String?): List<WidgetRef> = when {
        list != null -> parse(list)
        oldId > 0 -> listOf(WidgetRef(oldId, oldPkg.orEmpty()))
        else -> emptyList()
    }
}
