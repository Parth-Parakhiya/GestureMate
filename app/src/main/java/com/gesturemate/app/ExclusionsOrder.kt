package com.gesturemate.app

/**
 * The exclusions list as shown: apps whose name has [query] (matched like settings search, so
 * accents and full-width letters don't matter), the excluded ones first, each part by name.
 */
fun excludedFirst(apps: List<InstalledApps.App>, excluded: Set<String>, query: String): List<InstalledApps.App> {
    val q = normalizeQuery(query)
    val byName = compareBy<InstalledApps.App, String>(String.CASE_INSENSITIVE_ORDER) { it.label }
    val (pinned, rest) = apps
        .filter { q.isEmpty() || normalizeQuery(it.label).contains(q) }
        .partition { it.packageName in excluded }
    return pinned.sortedWith(byName) + rest.sortedWith(byName)
}
