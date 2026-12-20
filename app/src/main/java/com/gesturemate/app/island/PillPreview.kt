package com.gesturemate.app.island

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gesturemate.app.R

/** The camera hole the preview pill sits around. */
private val CAMERA_DP = 10.dp

/**
 * The island at [size] as it looks with something showing: a black capsule as tall as the real
 * pill, a side slot either side of the camera. Changing the size animates it.
 */
@Composable
fun PillPreview(size: IslandSize, modifier: Modifier = Modifier) {
    // TalkBack reads what it shows: "Island size: Medium".
    val label = stringResource(
        R.string.island_size_preview,
        stringResource(
            when (size) {
                IslandSize.SMALL -> R.string.island_size_small
                IslandSize.MEDIUM -> R.string.island_size_medium
                IslandSize.LARGE -> R.string.island_size_large
            },
        ),
    )
    // Same parts as the real compact pill (pillSides): a slot each side of a camera-wide gap.
    val width by animateDpAsState((2 * size.slotDp + size.heightDp).dp, label = "pillWidth")
    val height by animateDpAsState(size.heightDp.dp, label = "pillHeight")
    Box(
        modifier
            .semantics { contentDescription = label }
            .size(width, height)
            .background(Color.Black, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(CAMERA_DP).background(Color(0xFF1C1C1E), CircleShape))
    }
}
