package com.gesturemate.app

import androidx.compose.ui.unit.Density
import kotlin.math.min

/**
 * Segmented buttons hold one short word each and don't wrap: with large text they become a list of
 * radio rows instead. Four or more options run out of room sooner.
 */
fun stackSegments(fontScale: Float, options: Int): Boolean =
    fontScale >= 1.5f || (options >= 4 && fontScale >= 1.3f)

/** The compact pill sits around the camera, a fixed height: like the status bar, its text doesn't grow. */
const val ISLAND_PILL_FONT_CAP = 1.0f

/** The island's cards have some room: their text grows, up to this. */
const val ISLAND_CARD_FONT_CAP = 1.3f

/** [d] with its font scale capped at [cap]; sizes in dp are untouched. */
fun cappedDensity(d: Density, cap: Float): Density = Density(d.density, min(d.fontScale, cap))
