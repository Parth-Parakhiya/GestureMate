package com.gestura.app.island

/** A turn-by-turn step: how far to the next turn, what to do there, when you arrive and how long is left. */
data class NavInfo(val distance: String?, val instruction: String?, val arrive: String?, val left: String?)

private val SEPARATORS = Regex("""\s*[·•|]\s*|\s+[-–—]\s+""")
private val DISTANCE = Regex("""^(?:in\s+)?(\d+(?:[.,]\d+)?\s?(?:m|km|mi|ft|yd))$""", RegexOption.IGNORE_CASE)
private val DURATION = Regex(
    """^(?:\d+\s?(?:hr|hrs|h|hours?)(?:\s+\d+\s?(?:min|mins|minutes?))?|\d+\s?(?:min|mins|minutes?))$""",
    RegexOption.IGNORE_CASE,
)
private val CLOCK = Regex("""\d{1,2}:\d{2}(?:\s?[AaPp]\.?\s?[Mm]\.?)?""")

private fun pieces(s: String?): List<String> =
    s?.split(SEPARATORS)?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

/**
 * Reads a navigation notification's texts the way navigation apps write them: "250 m" or
 * "0.3 mi" for the next turn, an instruction, and a line like "12 min · 3.4 km · 10:42 ETA".
 * [shortText] (Android 16's chip text) is trusted first for the distance; the trip's remaining
 * distance in the time line is only used when nothing else gives one.
 */
fun navInfo(title: String?, text: String?, subText: String?, shortText: String?): NavInfo {
    val short = pieces(shortText)
    val head = pieces(title)
    val body = pieces(text)
    val sub = pieces(subText)
    fun isDistance(p: String) = DISTANCE.matches(p)
    fun isDuration(p: String) = DURATION.matches(p)
    fun hasClock(p: String) = CLOCK.containsMatchIn(p)

    val distance = (short + head + body + sub).firstNotNullOfOrNull { DISTANCE.matchEntire(it)?.groupValues?.get(1) }
    val left = (short + sub + body + head).firstOrNull(::isDuration)
    val arrive = (sub + body + head + short).firstNotNullOfOrNull { CLOCK.find(it)?.value?.trim() }
    val instruction = (head + body).firstOrNull { !isDistance(it) && !isDuration(it) && !hasClock(it) }
    return NavInfo(distance, instruction, arrive, left)
}
