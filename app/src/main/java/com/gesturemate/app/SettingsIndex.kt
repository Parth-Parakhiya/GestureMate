package com.gesturemate.app

import androidx.annotation.StringRes
import com.gesturemate.app.island.AlertGroup
import com.gesturemate.app.island.alertStrings
import java.text.Normalizer

/** One setting search can find: its row's title (and the line under it) and the page it's on. */
data class SearchEntry(
    @StringRes val title: Int,
    @StringRes val subtitle: Int?,
    val page: Page,
    /** What the phone must have for the row to show at all; null for every phone. */
    val needs: Needs? = null,
) {
    enum class Needs {
        /** The Quick Settings tile button (Android 13+). */
        TILE,
        /** A flashlight that dims. */
        TORCH_LEVELS,
    }
}

/** What this phone can show, so search leaves out rows it never will. */
data class SearchFacts(val sdk: Int, val torchLevels: Boolean) {
    fun allows(needs: SearchEntry.Needs?): Boolean = when (needs) {
        null -> true
        SearchEntry.Needs.TILE -> sdk >= 33
        SearchEntry.Needs.TORCH_LEVELS -> torchLevels
    }

    companion object {
        /** Every row: for callers that don't filter by phone. */
        val ALL = SearchFacts(Int.MAX_VALUE, torchLevels = true)
    }
}

private fun rows(page: Page, vararg rows: Pair<Int, Int?>) = rows.map { (t, s) -> SearchEntry(t, s, page) }

private fun gesture(f: Feature, vararg rows: Pair<Int, Int?>) = rows(Page.Gesture(f), *rows)

private infix fun Int.sub(s: Int) = this to s

private val Int.only get() = this to null

/**
 * Every settings row, by the strings it shows, so search works in every language. A row that's on
 * several pages has an entry for each. SettingsIndexTest checks that no row is missing.
 */
val SETTINGS_INDEX: List<SearchEntry> = buildList<SearchEntry> {
    // The gestures themselves, found by name, open their page.
    Feature.entries.forEach { add(SearchEntry(it.title, it.desc, Page.Gesture(it))) }
    add(SearchEntry(R.string.setting_excluded, R.string.excluded_intro, Page.Exclusions))
    // The Status page: what GestureMate needs and recent gestures.
    add(SearchEntry(R.string.status_title, R.string.section_checks, Page.Status))
    add(SearchEntry(R.string.section_recent, R.string.status_title, Page.Status))
    addAll(
        rows(
            Page.Home,
            R.string.setting_feedback sub R.string.setting_feedback_sub,
            R.string.setting_fade sub R.string.setting_fade_sub,
            R.string.setting_excluded.only,
            R.string.setting_remind sub R.string.setting_remind_sub,
            R.string.more_tile sub R.string.more_tile_sub,
            R.string.more_lock sub R.string.more_lock_sub,
            R.string.more_feedback sub R.string.more_feedback_sub,
        ),
    )
    addAll(
        gesture(
            Feature.DOUBLE_TAP,
            R.string.setting_home sub R.string.setting_home_sub,
            R.string.setting_lock_screen sub R.string.setting_lock_screen_sub,
            R.string.setting_status_bar sub R.string.setting_status_bar_sub,
            R.string.setting_excluded.only,
            R.string.setting_double_action.only,
            R.string.setting_triple_action.only,
            R.string.setting_speed.only,
        ),
    )
    for (f in listOf(Feature.CHOP, Feature.TWIST, Feature.SHAKE)) {
        addAll(gesture(f, R.string.g_sensitivity.only, R.string.g_lock_screen sub R.string.g_lock_screen_sub))
        if (f != Feature.SHAKE) {
            addAll(gesture(f, R.string.g_screen_off sub R.string.g_screen_off_sub))
            // Under "Screen off too" in awake mode (phones without a wake-up motion sensor).
            addAll(gesture(f, R.string.s8_still_too sub R.string.s8_still_too_sub))
        }
    }
    // Shown when the gesture turns on the flashlight (Chop's usual action).
    addAll(gesture(Feature.CHOP, R.string.torch_level.only, R.string.torch_auto_off.only))
    addAll(
        gesture(
            Feature.BACK_TAP,
            R.string.back_tap_double.only, R.string.back_tap_triple.only, R.string.g_sensitivity.only,
            R.string.g_lock_screen sub R.string.g_lock_screen_sub,
        ),
    )
    addAll(gesture(Feature.FLIP, R.string.flip_mode.only, R.string.flip_hold.only))
    addAll(
        gesture(
            Feature.PUT_AWAY,
            R.string.put_away_face_down sub R.string.put_away_face_down_sub,
            R.string.put_away_pocket.only, R.string.put_away_delay.only,
        ),
    )
    addAll(
        gesture(
            Feature.WAVE,
            R.string.wave_once.only, R.string.wave_twice.only, R.string.wave_cover.only,
            R.string.wave_media_only sub R.string.wave_media_only_sub,
        ),
    )
    addAll(
        gesture(
            Feature.VOLUME,
            R.string.volume_up.only, R.string.volume_down.only, R.string.g_lock_screen sub R.string.g_lock_screen_sub,
        ),
    )
    addAll(
        gesture(
            Feature.EDGE,
            R.string.edge_left.only, R.string.edge_right.only,
            R.string.edge_swipe_in.only, R.string.edge_swipe_in_up.only, R.string.edge_swipe_in_down.only,
            R.string.edge_swipe_in_hold.only, R.string.edge_slide_up.only, R.string.edge_slide_down.only,
            R.string.edge_double_tap.only, R.string.edge_style.only,
            R.string.edge_adjust_button sub R.string.edge_adjust_button_sub,
            R.string.edge_position.only, R.string.edge_length.only, R.string.edge_width.only,
            R.string.edge_hide_fullscreen.only, R.string.edge_hide_keyboard.only,
            R.string.s8_edge_lock sub R.string.s8_edge_lock_sub,
        ),
    )
    addAll(
        gesture(
            Feature.BUBBLE,
            R.string.bubble_tap.only, R.string.bubble_double.only, R.string.bubble_long.only,
            R.string.bubble_size.only, R.string.bubble_idle.only,
            R.string.edge_hide_fullscreen.only, R.string.s8_kb_title.only, R.string.bubble_lock_screen.only,
        ),
    )
    addAll(
        gesture(
            Feature.BRIGHTNESS,
            R.string.brightness_adaptive sub R.string.brightness_adaptive_sub, R.string.brightness_speed.only,
        ),
    )
    addAll(
        gesture(
            Feature.PANEL,
            R.string.panel_style.only, R.string.panel_strip_columns.only, R.string.panel_columns.only, R.string.panel_labels.only,
            R.string.panel_recents sub R.string.panel_recents_sub, R.string.panel_blur.only,
        ),
    )
    addAll(
        gesture(
            Feature.ISLAND,
            R.string.island_live_media sub R.string.island_live_media_sub,
            R.string.island_live_calls.only, R.string.island_live_timers.only, R.string.island_live_nav.only,
            R.string.island_live_updates sub R.string.island_live_updates_sub,
            R.string.island_live_torch sub R.string.island_live_torch_sub,
            R.string.island_media_timeout.only,
            R.string.island_keep_charging sub R.string.island_keep_charging_sub,
            R.string.island_peeks sub R.string.island_peeks_sub,
            R.string.island_peek_all sub R.string.island_peek_all_sub,
            R.string.island_reply sub R.string.island_reply_sub,
            R.string.island_peek_apps.only,
            R.string.s8_widgets.only,
            R.string.bubble_lock_screen.only, R.string.island_collapse.only,
            R.string.island_size.only,
            R.string.island_fit sub R.string.island_fit_sub,
            R.string.setting_haptics sub R.string.island_haptics_sub,
            R.string.island_test sub R.string.island_test_sub,
        ),
    )
    AlertGroup.entries.forEach { group ->
        add(SearchEntry(group.title, null, Page.Gesture(Feature.ISLAND)))
        group.keys.forEach { key ->
            val (t, s) = alertStrings(key)
            add(SearchEntry(t, s, Page.IslandAlerts(group)))
        }
    }
}.map {
    // Rows some phones never show: a search there would open a page without them.
    when (it.title) {
        R.string.more_tile -> it.copy(needs = SearchEntry.Needs.TILE)
        R.string.torch_level -> it.copy(needs = SearchEntry.Needs.TORCH_LEVELS)
        else -> it
    }
}

/** The pages to open for [page], Home first: an alert group sits under the island's page. */
fun pathTo(page: Page): List<Page> = when (page) {
    Page.Home -> listOf(Page.Home)
    is Page.IslandAlerts -> listOf(Page.Home, Page.Gesture(Feature.ISLAND), page)
    else -> listOf(Page.Home, page)
}

private val DASHES_AND_SPACES = Regex("[\\u2010-\\u2015\\-\\s]")
private val MARKS = Regex("\\p{Mn}+")

/**
 * Lowercase, without accents, hyphens, dashes or spaces, full-width letters made plain (as a
 * Japanese keyboard types them): "Wi‑Fi", "wifi" and "ｗｉｆｉ" are the same.
 */
fun normalizeQuery(s: String): String =
    MARKS.replace(Normalizer.normalize(s.lowercase(), Normalizer.Form.NFKD), "").replace(DASHES_AND_SPACES, "")

/**
 * The entries matching [query], best first: a title that starts with it, then a title that has it,
 * then entries where every word of it is in the title, the line under it or the page's name.
 * Ties keep the index's order. A blank query finds nothing.
 */
fun search(
    query: String,
    entries: List<SearchEntry>,
    text: (Int) -> String,
    pageName: (Page) -> String,
    facts: SearchFacts = SearchFacts.ALL,
): List<SearchEntry> {
    val words = query.split(Regex("\\s+")).map(::normalizeQuery).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val whole = words.joinToString("")
    return entries.mapIndexedNotNull { i, e ->
        if (!facts.allows(e.needs)) return@mapIndexedNotNull null
        val title = normalizeQuery(text(e.title))
        val rank = when {
            title.startsWith(whole) -> 0
            title.contains(whole) -> 1
            else -> {
                val rest = listOfNotNull(title, e.subtitle?.let { normalizeQuery(text(it)) }, normalizeQuery(pageName(e.page)))
                if (words.all { w -> rest.any { it.contains(w) } }) 2 else return@mapIndexedNotNull null
            }
        }
        Triple(rank, i, e)
    }.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }
}
