package com.gesturemate.app

import com.gesturemate.app.island.AlertGroup

/** A page of the settings app. Home is always the bottom of the stack. */
sealed interface Page {
    data object Home : Page
    data class Gesture(val feature: Feature) : Page
    data object Exclusions : Page
    /** One group of the island's alerts. */
    data class IslandAlerts(val group: AlertGroup) : Page
    /** The accessibility disclosure, before Android's switch (Home's "turn on"). */
    data object Disclosure : Page
    /** What GestureMate needs and whether it has it, recent gestures, and pause (Home's status card). */
    data object Status : Page
    /** Testers' recording page, reached by a long press on "Report a problem". */
    data object Record : Page
}

fun Page.encode(): String = when (this) {
    Page.Home -> "Home"
    is Page.Gesture -> "Gesture:${feature.name}"
    Page.Exclusions -> "Exclusions"
    is Page.IslandAlerts -> "Alerts:${group.name}"
    Page.Disclosure -> "Disclosure"
    Page.Status -> "Status"
    Page.Record -> "Record"
}

/** The page a token names, or null for anything unknown (an older or newer build's token). */
fun decodePage(s: String): Page? {
    val name = s.substringBefore(':')
    val arg = s.substringAfter(':', "")
    return when (name) {
        "Home" -> Page.Home
        "Gesture" -> Feature.entries.firstOrNull { it.name == arg }?.let { Page.Gesture(it) }
        "Exclusions" -> Page.Exclusions
        "Disclosure" -> Page.Disclosure
        "Status" -> Page.Status
        "Record" -> Page.Record
        "Alerts" -> AlertGroup.entries.firstOrNull { it.name == arg }?.let { Page.IslandAlerts(it) }
        else -> null
    }
}

/**
 * The pages the user went through, Home first; Back pops one. Saved across rotation and process
 * death as one string. [opening] tells one opening of the pages from another: a stack built afresh
 * (GestureMate launched, or a gesture's page opened from outside) gets a new one; push, pop and copy
 * keep it.
 */
class BackStack(pages: List<Page> = listOf(Page.Home), val opening: Int = nextOpening()) {
    private val list = pages.toMutableList().apply {
        if (firstOrNull() != Page.Home) add(0, Page.Home)
    }

    val pages: List<Page> get() = list
    val top: Page get() = list.last()
    val depth: Int get() = list.size

    fun push(p: Page) {
        list += p
    }

    /** False at Home, which stays. */
    fun pop(): Boolean {
        if (list.size <= 1) return false
        list.removeAt(list.lastIndex)
        return true
    }

    fun copy(): BackStack = BackStack(list, opening)

    fun encode(): String = list.joinToString("|") { it.encode() }

    companion object {
        private var openings = 0

        @Synchronized
        private fun nextOpening() = ++openings

        fun decode(s: String?): BackStack =
            BackStack(s?.split('|')?.mapNotNull { decodePage(it) }.orEmpty())
    }
}

/**
 * A page the service asked GestureMate to open (the panel's Edit button). Handed over in memory as well
 * as in the intent: when Android brings GestureMate's task back from a saved state it can drop the new
 * intent altogether, and the old page would show. MainActivity takes it whenever it comes to the
 * front. The service and the settings screen share one process, so memory is enough.
 */
object PageRequest {
    @Volatile private var pending: Feature? = null

    fun ask(feature: Feature) {
        pending = feature
    }

    fun take(): Feature? = synchronized(this) { pending.also { pending = null } }

    /** Asks for [feature], then runs [start]; if [start] throws, the request is dropped too. */
    fun offer(feature: Feature, start: () -> Unit) {
        ask(feature)
        try {
            start()
        } catch (e: RuntimeException) {
            take()
            throw e
        }
    }
}
