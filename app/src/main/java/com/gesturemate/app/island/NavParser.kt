package com.gesturemate.app.island

/**
 * A turn-by-turn step: how far to the next turn, what to do there, when you arrive and how long is
 * left, and [detail], the rest of its words (a street, "toward Centre") that fit none of those.
 */
data class NavInfo(
    val distance: String?,
    val instruction: String?,
    val arrive: String?,
    val left: String?,
    val detail: String? = null,
)

private val SEPARATORS = Regex("""\s*[·•|]\s*""")
private val DASH = Regex("""\s+[-–—]\s+""")
/** No-break and thin spaces (Android writes "3:05 PM" with a narrow one) read as plain spaces. */
private val ODD_SPACES = Regex("""[\u00A0\u2007\u2009\u202F]""")
// Units in the app's languages (en, de, es, fr, hi, ja, pt) as navigation apps abbreviate them.
private const val HOURS = """hours?|hrs|hr|h|stunden?|std\.?|heures?|horas?|घंटे|घंटा|घं[.॰]?|時間"""
private const val MINUTES = """minutes?|minuten|minutos?|mins|min\.?|मिनट|मि[.॰]?|分"""
private const val LENGTHS = """km|mi|ft|yd|m|किमी|कि[.॰]?मी[.॰]?|मी[.॰]?"""
/** "250 m", "In 250 m", "Dans 1,2 km", "En 250 m", "Em 1,2 km", "250 मी". */
private val DISTANCE = Regex("""^(?:(?:in|dans|en|em)\s+)?(\d+(?:[.,]\d+)?\s?(?:$LENGTHS))$""", RegexOption.IGNORE_CASE)
/** "12 min", "12 Min.", "1 Std. 5 Min.", "1 h 05", "15 minutos", "12 मिनट", "1 時間 5 分". */
private val DURATION = Regex(
    """^(?:\d+\s?(?:$HOURS)(?:\s+\d+(?:\s?(?:$MINUTES))?)?|\d+\s?(?:$MINUTES))$""",
    RegexOption.IGNORE_CASE,
)
private val CLOCK = Regex("""\d{1,2}:\d{2}(?:\s?[AaPp]\.?\s?[Mm]\.?)?""")

private fun isDistance(p: String) = DISTANCE.matches(p)
private fun isDuration(p: String) = DURATION.matches(p)
private fun hasClock(p: String) = CLOCK.containsMatchIn(p)
private fun isTripData(p: String) = isDistance(p) || isDuration(p) || hasClock(p)

/**
 * A text's pieces: split at "·", "•" and "|"; a spaced dash splits only between trip data
 * ("12 min - 3.4 km"), never inside an instruction ("onto A1 - Great North Rd").
 */
private fun pieces(s: String?): List<String> =
    s?.replace(ODD_SPACES, " ")?.split(SEPARATORS)?.flatMap { p ->
        val parts = p.split(DASH).map { it.trim() }
        if (parts.size > 1 && parts.any(::isTripData)) parts else listOf(p.trim())
    }?.filter { it.isNotEmpty() }.orEmpty()

/**
 * Reads a navigation notification's texts the way navigation apps write them: "250 m" or
 * "0.3 mi" for the next turn, an instruction, and a line like "12 min · 3.4 km · 10:42 ETA".
 * [shortText] (Android 16's chip text) is trusted first for the distance; the trip's remaining
 * distance in the time line is only used when nothing else gives one. Words that are none of
 * these are kept as the detail, so nothing the app wrote is lost.
 */
fun navInfo(title: String?, text: String?, subText: String?, shortText: String?): NavInfo {
    val short = pieces(shortText)
    val head = pieces(title)
    val body = pieces(text)
    val sub = pieces(subText)

    val distance = (short + head + body + sub).firstNotNullOfOrNull { DISTANCE.matchEntire(it)?.groupValues?.get(1) }
    val left = (short + sub + body + head).firstOrNull(::isDuration)
    val arrive = (sub + body + head + short).firstNotNullOfOrNull { CLOCK.find(it)?.value?.trim() }
    val words = (head + body).filter { !isTripData(it) }
    val instruction = words.firstOrNull()
    val detail = words.drop(1).distinct().joinToString(" · ").ifEmpty { null }
    return NavInfo(distance, instruction, arrive, left, detail)
}
