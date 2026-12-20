package com.gesturemate.app.island

/**
 * Decides what the island shows. Pure: callers pass the time in and call [tick]
 * at [nextDeadline]. Rules:
 *  - the highest-priority activity is the main one (newest wins a tie), and the one a left
 *    swipe would bring shows beside it; [cycle] moves through them in ranked order, wrapping,
 *    and pins its choice until it goes away or a new activity with a higher priority than the
 *    pinned one arrives;
 *  - alerts show one at a time, queue behind each other (at most [MAX_QUEUED]
 *    waiting, oldest dropped), and an alert with the same key as one showing or
 *    waiting replaces it where it is;
 *  - alerts wait while the island is expanded; expanding puts a showing alert
 *    back at the front of the line;
 *  - expanded needs an activity or an expandable alert (a peek), and collapses
 *    [expandTimeoutMs] after the last touch; an open peek doesn't time out on its own, and
 *    closing it finishes it;
 *  - charging is quiet: it shows only when nothing else is active and [keepCharging] is on;
 *  - with a [widget] set, expanding with nothing else to show opens the widget card, which stays
 *    until it is closed, whatever activities come and go;
 *  - the user's expand ([expand] with stack) opens the stack when it has two or more cards and no
 *    alert is up: every activity in ranked order, charging too, then the [widgets] (not on the
 *    [lockScreen]). If it shrinks to one card while open, that card shows as it would alone.
 */
class IslandState(var expandTimeoutMs: Long = 6000) {

    /** While the user types a reply under the card, the card doesn't time out. */
    var holdOpen = false

    data class View(
        val main: IslandActivity?,
        val second: IslandActivity?,
        val alert: IslandAlert?,
        val expanded: Boolean,
        /** A widget is set, so the idle island can open it. */
        val widget: Boolean = false,
        /** The open card is the widget's. */
        val widgetOpen: Boolean = false,
        /** How many activities are running, and where [main] is among them (ranked order). */
        val count: Int = 0,
        val index: Int = 0,
        /** The open card is the stack of every activity and widget. */
        val stackOpen: Boolean = false,
        /** What the stack shows (or would), top to bottom. */
        val stack: List<StackCard> = emptyList(),
    )

    private val activities = LinkedHashMap<String, IslandActivity>()
    private val queue = ArrayDeque<IslandAlert>()
    private var pinned: String? = null
    private var current: IslandAlert? = null
    private var alertEnds = 0L
    private var expanded = false
    private var lastTouch = 0L
    private var widgetOpen = false
    private var stackOpen = false

    var widget = false
        set(value) {
            field = value
            if (!value && widgetOpen) {
                widgetOpen = false
                expanded = false
            }
            publish()
        }

    var view: View = View(null, null, null, false)
        private set

    /** The loaded widgets' ids, in the user's order, for the stack. */
    var widgets: List<Int> = emptyList()
        set(value) {
            field = value
            publish()
        }

    /** The lock screen is showing: the stack leaves the widgets out. */
    var lockScreen = false
        set(value) {
            field = value
            publish()
        }

    var keepCharging = true
        set(value) {
            field = value
            if (expanded && !widgetOpen && !stackOpen && current == null && visible().isEmpty()) expanded = false
            publish()
        }

    fun upsert(a: IslandActivity) {
        val isNew = a.key !in activities
        activities[a.key] = a
        val pin = pinned?.let { activities[it] }
        if (isNew && pin != null && a.priority < pin.priority) pinned = null
        publish()
    }

    fun remove(key: String) {
        activities.remove(key) ?: return
        if (pinned == key) pinned = null
        if (expanded && !widgetOpen && !stackOpen && current == null && visible().isEmpty()) expanded = false
        publish()
    }

    fun post(alert: IslandAlert, now: Long) {
        val showing = current
        val queuedAt = queue.indexOfFirst { it.key == alert.key }
        when {
            showing != null && showing.key == alert.key -> {
                current = alert
                alertEnds = now + alert.durationMs
            }
            queuedAt >= 0 -> queue[queuedAt] = alert
            showing == null && !expanded -> {
                current = alert
                alertEnds = now + alert.durationMs
            }
            else -> {
                queue.addLast(alert)
                while (queue.size > MAX_QUEUED) queue.removeFirst()
            }
        }
        publish()
    }

    /** Is an alert with this key showing or waiting? */
    fun has(key: String): Boolean = current?.key == key || queue.any { it.key == key }

    fun dismissAlert(now: Long) {
        if (current == null) return
        expanded = false
        next(now)
        publish()
    }

    /** Takes away an alert whose source is gone (a notification removed elsewhere). */
    fun removeAlert(key: String, now: Long) {
        if (current?.key == key) {
            expanded = false
            next(now)
        } else {
            queue.removeAll { it.key == key }
        }
        publish()
    }

    /** [stack]: the user asked (a tap or swipe down on the island), so the stack may open. */
    fun expand(now: Long, stack: Boolean = false) {
        if (current?.expandable == true) {
            expanded = true
            lastTouch = now
            publish()
            return
        }
        if (stack && current == null && stackCards().size >= 2) {
            stackOpen = true
            widgetOpen = false
            expanded = true
            lastTouch = now
            publish()
            return
        }
        if (visible().isEmpty()) {
            if (!widget || current != null) return
            widgetOpen = true
            expanded = true
            lastTouch = now
            publish()
            return
        }
        current?.let { queue.addFirst(it) }
        current = null
        expanded = true
        lastTouch = now
        publish()
    }

    fun collapse(now: Long) {
        if (!expanded) return
        expanded = false
        widgetOpen = false
        stackOpen = false
        next(now) // an open peek is done once closed; otherwise the next alert in line
        publish()
    }

    fun touch(now: Long) {
        lastTouch = now
    }

    /** Brings the next ([step] 1) or previous (-1) activity to the pill, wrapping around. */
    fun cycle(step: Int) {
        val r = ranked()
        if (r.size < 2) return
        val i = r.indexOfFirst { it.key == view.main?.key }.coerceAtLeast(0)
        val next = r[(i + step).mod(r.size)]
        pinned = if (next.key == r.first().key) null else next.key
        publish()
    }

    /** Brings the activity beside the pill to the pill. */
    fun swap() = cycle(1)

    fun screenOff() {
        expanded = false
        widgetOpen = false
        stackOpen = false
        current = null
        queue.clear()
        publish()
    }

    fun tick(now: Long) {
        if (expanded && !holdOpen && now >= lastTouch + expandTimeoutMs) {
            collapse(now)
            return
        }
        if (current != null && !expanded && now >= alertEnds) {
            next(now)
            publish()
        }
    }

    fun nextDeadline(): Long? {
        val alert = if (current != null && !expanded) alertEnds else null
        val collapse = if (expanded && !holdOpen) lastTouch + expandTimeoutMs else null
        return listOfNotNull(alert, collapse).minOrNull()
    }

    private fun next(now: Long) {
        current = queue.removeFirstOrNull()
        current?.let { alertEnds = now + it.durationMs }
    }

    private fun visible(): List<IslandActivity> {
        val others = activities.values.filter { it.priority != IslandPriority.CHARGING }
        return if (others.isNotEmpty() || !keepCharging) others else activities.values.toList()
    }

    private fun ranked(): List<IslandActivity> =
        visible().sortedWith(compareBy<IslandActivity> { it.priority }.thenByDescending { it.startedAt })

    private fun stackCards(): List<StackCard> {
        // Charging joins the stack whenever the phone charges: [keepCharging] is about the idle pill only.
        val charging = activities.values.firstOrNull { it.priority == IslandPriority.CHARGING }
        return stackCards(ranked(), charging, widgets, lockScreen)
    }

    /** An open stack that lost cards shows its last one as it would alone, or closes when none is left. */
    private fun settleStack(cards: List<StackCard>) {
        if (!stackOpen || cards.size >= 2) return
        stackOpen = false
        when (val only = cards.singleOrNull()) {
            is StackCard.Widget -> widgetOpen = true
            // The main activity's own card; charging the pill hides (Keep charging off) has none.
            is StackCard.Live -> if (visible().none { it.key == only.key }) expanded = false
            null -> expanded = false
        }
    }

    private fun publish() {
        val cards = stackCards()
        settleStack(cards)
        val ranked = ranked()
        val pin = pinned?.let { p -> ranked.firstOrNull { it.key == p } }
        val main = pin ?: ranked.firstOrNull()
        val index = ranked.indexOfFirst { it.key == main?.key }.coerceAtLeast(0)
        val second = if (ranked.size >= 2) ranked[(index + 1) % ranked.size] else null
        view = View(main, second, current, expanded, widget, widgetOpen, ranked.size, index, stackOpen && expanded, cards)
    }

    companion object {
        const val MAX_QUEUED = 3
    }
}

/** One card in the open island's stack: a live activity, or one of the user's widgets. */
sealed interface StackCard {
    data class Live(val activity: IslandActivity) : StackCard {
        val key: String get() = activity.key
    }

    data class Widget(val id: Int) : StackCard
}

/**
 * The stack, top to bottom: the activities in [ranked] order, then [charging] (shown even when
 * the pill hides it behind others) unless it is already there, then the [widgets], which the lock
 * screen leaves out.
 */
fun stackCards(ranked: List<IslandActivity>, charging: IslandActivity?, widgets: List<Int>, lockScreen: Boolean): List<StackCard> {
    val live = if (charging != null && ranked.none { it.key == charging.key }) ranked + charging else ranked
    val shown = if (lockScreen) emptyList() else widgets
    return live.map { StackCard.Live(it) } + shown.map { StackCard.Widget(it) }
}

/**
 * Does an upward drag close the stack? Only one the list couldn't scroll at all ([consumedUpPx]
 * nothing: the content fits, or it was already at the end), once it went past [thresholdPx].
 */
fun stackClosesOnDrag(consumedUpPx: Float, overscrollUpPx: Float, thresholdPx: Float): Boolean =
    consumedUpPx <= 0f && overscrollUpPx > thresholdPx
