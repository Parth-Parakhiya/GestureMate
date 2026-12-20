package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class SettingsIndexTest {
    private val t = mapOf(1 to "Wi‑Fi", 2 to "VPN", 3 to "Sensitivity", 4 to "Turn off the flashlight", 5 to "Café mode")
    private fun e(id: Int) = SearchEntry(id, null, Page.Home)
    private fun q(s: String, vararg ids: Int) = search(s, ids.map(::e), { t.getValue(it) }, { "" }).map { it.title }

    @Test fun hyphensAndCaseIgnored() = assertEquals(listOf(1), q("wifi", 1, 2))

    @Test fun accentsIgnored() = assertEquals(listOf(5), q("cafe", 5, 3))

    @Test fun prefixBeforeInfix() = assertEquals(listOf(4, 3), q("t", 3, 4))

    @Test fun fullWidthLettersFound() = assertEquals(listOf(2), q("ｖｐｎ", 1, 2))

    @Test fun blankFindsNothing() = assertEquals(emptyList<Int>(), q("  ", 1, 2))

    @Test fun titleBeforeSubtitleOrPage() {
        val entries = listOf(SearchEntry(3, 2, Page.Home), SearchEntry(2, null, Page.Home))
        val found = search("vpn", entries, { t.getValue(it) }, { "" }).map { it.title }
        assertEquals(listOf(2, 3), found)
    }

    @Test fun everyWordCanComeFromTitleOrPageName() {
        val entries = listOf(SearchEntry(3, null, Page.Gesture(Feature.CHOP)))
        val found = search("chop sensitivity", entries, { t.getValue(it) }, { "Chop" }).map { it.title }
        assertEquals(listOf(3), found)
    }

    @Test fun everySettingsRowIsIndexed() {
        val src = listOf("HomeScreen.kt", "GesturesScreen.kt", "IslandPage.kt").joinToString("\n") {
            File("src/main/java/com/gesturemate/app/$it").readText()
        }
        val rowCall = Regex("""(?:PrefSwitch|SwitchRow|PickerRow|ActionRow|OptionsRow|PrefSlider|SlotRow|LabeledSegmented)\(\s*(?:title = )?stringResource\(R\.string\.([a-z0-9_]+)""")
        // Rows drawn another way: a label over segmented buttons, the edge moves' list, a slider's
        // label held in a val, and the panel's style picker (its section title is its label).
        val otherRows = listOf(
            Regex("""Text\(\s*stringResource\(R\.string\.([a-z0-9_]+)\),\s*style = MaterialTheme\.typography\.bodyLarge,\s*modifier = Modifier\.padding\(start = 16\.dp, top = 12\.dp\)"""),
            Regex("""EdgeMove\.[A-Z_]+ to R\.string\.([a-z0-9_]+)"""),
            Regex("""val label = stringResource\(R\.string\.([a-z0-9_]+)\)"""),
        )
        val rows = rowCall.findAll(src).map { it.groupValues[1] }.toSet() +
            otherRows.flatMap { r -> r.findAll(src).map { it.groupValues[1] } } + "panel_style"
        val indexed = File("src/main/java/com/gesturemate/app/SettingsIndex.kt").readText().let { s ->
            Regex("""R\.string\.([a-z0-9_]+)""").findAll(s).map { it.groupValues[1] }.toSet()
        }
        assertEquals(emptySet<String>(), rows - indexed)
    }

    @Test fun rowsThePhoneCannotShowAreNotFound() {
        val tile = SearchEntry(1, null, Page.Home, SearchEntry.Needs.TILE)
        val names = mapOf(1 to "Quick Settings tile")
        fun find(sdk: Int) = search("quick settings", listOf(tile), { names.getValue(it) }, { "" }, SearchFacts(sdk, torchLevels = true))
        assertEquals(emptyList<SearchEntry>(), find(32))
        assertEquals(listOf(tile), find(33))
    }

    @Test fun torchLevelNeedsLevels() {
        val level = SearchEntry(1, null, Page.Home, SearchEntry.Needs.TORCH_LEVELS)
        val names = mapOf(1 to "Flashlight brightness")
        fun find(levels: Boolean) = search("brightness", listOf(level), { names.getValue(it) }, { "" }, SearchFacts(37, levels))
        assertEquals(emptyList<SearchEntry>(), find(false))
        assertEquals(listOf(level), find(true))
    }

    @Test fun theIndexMarksRowsOnlySomePhonesShow() {
        assertEquals(SearchEntry.Needs.TILE, SETTINGS_INDEX.single { it.title == R.string.more_tile }.needs)
        assertEquals(SearchEntry.Needs.TORCH_LEVELS, SETTINGS_INDEX.single { it.title == R.string.torch_level }.needs)
    }
}
