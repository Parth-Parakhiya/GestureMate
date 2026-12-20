package com.gesturemate.app.island

/**
 * System packages that post on behalf of something else (Fast Pair earbuds, system services):
 * their app name ("Google Play services") says nothing, so the pill uses the title instead.
 */
val SYSTEM_CARRIERS: Set<String> = setOf("android", "com.android.systemui", "com.google.android.gms")

private val SEPARATORS = listOf(" • ", " · ", " - ", " – ", " — ", ": ", " | ")
private val POSSESSIVE = Regex("""^\S+['’]s$""")
private const val MAX_WORDS = 3

/**
 * The one short label a notification peek shows beside the camera; the card shows the rest.
 * An app's own short text wins, then a messaging sender (never when private or locked), then
 * the app's name, except for [SYSTEM_CARRIERS], whose title says what it's about.
 */
fun peekLabel(
    pkg: String,
    appName: String,
    title: String?,
    shortText: String?,
    messaging: Boolean,
    private: Boolean,
    locked: Boolean,
): String {
    shortText?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() }
    if (messaging && !private && !locked && cleanTitle != null) return cleanTitle
    if (pkg in SYSTEM_CARRIERS) return cleanTitle?.let(::shortTitle) ?: appName
    return appName
}

/**
 * A title's first words: cut at the first separator ("Liberty 5 • Low battery"), a leading
 * possessive dropped ("Parth's"), at most three words. Null when nothing is left.
 */
fun shortTitle(title: String): String? {
    var t = title.trim()
    SEPARATORS.mapNotNull { s -> t.indexOf(s).takeIf { it >= 0 } }.minOrNull()?.let { t = t.substring(0, it) }
    var words = t.split(Regex("""\s+""")).filter { it.isNotEmpty() }
    if (words.firstOrNull()?.let(POSSESSIVE::matches) == true) words = words.drop(1)
    return words.take(MAX_WORDS).joinToString(" ").takeIf { it.isNotEmpty() }
}
