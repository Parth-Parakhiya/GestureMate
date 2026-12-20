package com.gesturemate.app

import androidx.annotation.StringRes
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** One gesture row on the home screen, and its own settings page. */
enum class Feature(
    val onKey: String,
    /** Its group on the home screen; null for the island, which has a card of its own. */
    val section: Section?,
    @StringRes val title: Int,
    @StringRes val desc: Int,
    @StringRes val how: Int,
    /** Has a live "Try it" card. */
    val testable: Boolean = false,
) {
    /** Double- and triple-tap. Its switch turns the three places it works on or off together. */
    DOUBLE_TAP("", Section.TAPS_TOUCH, R.string.double_tap_title, R.string.double_tap_desc, R.string.double_tap_how),
    CHOP(GesturePrefs.CHOP_ON, Section.MOTION, R.string.chop_title, R.string.chop_desc, R.string.chop_how, testable = true),
    TWIST(GesturePrefs.TWIST_ON, Section.MOTION, R.string.twist_title, R.string.twist_desc, R.string.twist_how, testable = true),
    BACK_TAP(GesturePrefs.BACK_TAP_ON, Section.MOTION, R.string.back_tap_title, R.string.back_tap_desc, R.string.back_tap_how, testable = true),
    SHAKE(GesturePrefs.SHAKE_ON, Section.MOTION, R.string.shake_title, R.string.shake_desc, R.string.shake_how, testable = true),
    FLIP(GesturePrefs.FLIP_ON, Section.MOTION, R.string.flip_title, R.string.flip_desc, R.string.flip_how, testable = true),
    PUT_AWAY(GesturePrefs.PUT_AWAY_ON, Section.MOTION, R.string.put_away_title, R.string.put_away_desc, R.string.put_away_how),
    EDGE(GesturePrefs.EDGE_ON, Section.TAPS_TOUCH, R.string.edge_title, R.string.edge_desc, R.string.edge_how),
    BUBBLE(GesturePrefs.BUBBLE_ON, Section.TAPS_TOUCH, R.string.bubble_title, R.string.bubble_desc, R.string.bubble_how),
    BRIGHTNESS(GesturePrefs.BRIGHTNESS_ON, Section.TAPS_TOUCH, R.string.brightness_title, R.string.brightness_desc, R.string.brightness_how),
    ISLAND(GesturePrefs.ISLAND_ON, null, R.string.island_title, R.string.island_desc, R.string.island_how),
    PANEL("", Section.TAPS_TOUCH, R.string.panel_title, R.string.panel_desc, R.string.panel_how),
    VOLUME(GesturePrefs.VOLUME_ON, Section.BUTTONS, R.string.volume_title, R.string.volume_desc, R.string.volume_how, testable = true),
    WAVE(GesturePrefs.WAVE_ON, Section.MOTION, R.string.wave_title, R.string.wave_desc, R.string.wave_how, testable = true),
    POCKET(GesturePrefs.POCKET_GUARD, Section.PROTECTION, R.string.pocket_title, R.string.pocket_desc, R.string.pocket_desc);

    /** The home screen's groups, in the order Pixel's Settings would put them. */
    enum class Section(@StringRes val title: Int) {
        TAPS_TOUCH(R.string.section_taps_touch),
        MOTION(R.string.gestures_section_motion),
        BUTTONS(R.string.gestures_section_buttons),
        PROTECTION(R.string.section_protection),
    }

    /** Has its own on/off switch (the panel is opened by other gestures instead). */
    val hasSwitch: Boolean get() = onKey.isNotEmpty() || this == DOUBLE_TAP

    /** Counts towards "N gestures on" (pocket protection is a safety setting, not a gesture). */
    val isGesture: Boolean get() = onKey.isNotEmpty() && this != POCKET
}

/** The home screen's groups with their gestures, in order; the island isn't in one. */
fun homeGroups(): List<Pair<Feature.Section, List<Feature>>> =
    Feature.Section.entries.map { section -> section to Feature.entries.filter { it.section == section } }

/**
 * Live link between a gesture page and the service: while a page is open, the
 * service runs that gesture's detector even if it is off, and reports what it
 * notices here instead of running the action.
 */
object GestureLab {

    /**
     * A detection, or a near miss with how strong the movement was (1.0 = just enough).
     * [up]: for the volume keys, which key was pressed twice (null for everything else).
     */
    data class Event(val feature: Feature, val hit: Boolean, val strength: Float, val at: Long, val up: Boolean? = null)

    private val _testing = MutableStateFlow<Feature?>(null)
    val testing: StateFlow<Feature?> = _testing.asStateFlow()

    private val _recording = MutableStateFlow<Segment?>(null)

    /** The segment being recorded, or null when not recording. While set, no gesture runs its action. */
    val recording: StateFlow<Segment?> = _recording.asStateFlow()

    /** Starts recording, or relabels the running recording (same file) with [segment]. */
    fun startRecording(segment: Segment) {
        _recording.value = segment
    }

    fun stopRecording() {
        _recording.value = null
    }

    /**
     * For a gesture about to run its action: while recording, report it as noticed and say true (the
     * action must not run). Main thread, where recording starts, so nothing in flight slips through.
     */
    fun holdBackWhileRecording(feature: Feature): Boolean {
        if (_recording.value == null) return false
        report(feature, hit = true, strength = 1f)
        return true
    }

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 16)
    val events: SharedFlow<Event> = _events.asSharedFlow()

    fun startTesting(feature: Feature) {
        _testing.value = feature
    }

    fun stopTesting(feature: Feature) {
        if (_testing.value == feature) _testing.value = null
    }

    fun report(feature: Feature, hit: Boolean, strength: Float, up: Boolean? = null) {
        _events.tryEmit(Event(feature, hit, strength, System.currentTimeMillis(), up))
    }
}
