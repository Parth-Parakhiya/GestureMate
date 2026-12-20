package com.gesturemate.app

/** The status card's list of what's on: the first [Summary.shown] names, and how many [Summary.more]. */
data class Summary(val shown: List<String>, val more: Int)

/** Up to [max] of the enabled features' [names] by name; the rest as a count. */
fun statusSummary(names: List<String>, max: Int = 3): Summary =
    if (names.size <= max) Summary(names, 0) else Summary(names.take(max), names.size - max)
