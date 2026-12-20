package com.gesturemate.app

import android.annotation.SuppressLint
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

// What the panel's toggles share in both styles: the Quick Settings press, haptics and long-press.

/**
 * The settings page a long-press on [action]'s toggle opens, as in Quick Settings, or null when
 * it has none (a long-press then does the same as a tap).
 */
fun longPressSettings(action: TapAction): String? = when (action) {
    TapAction.WIFI, TapAction.INTERNET -> Settings.ACTION_WIFI_SETTINGS
    TapAction.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
    TapAction.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
    TapAction.DO_NOT_DISTURB -> "android.settings.ZEN_MODE_SETTINGS"
    TapAction.RING_VIBRATE, TapAction.SILENT -> Settings.ACTION_SOUND_SETTINGS
    TapAction.AUTO_ROTATE, TapAction.AUTO_BRIGHTNESS -> Settings.ACTION_DISPLAY_SETTINGS
    TapAction.BATTERY_SAVER -> Settings.ACTION_BATTERY_SAVER_SETTINGS
    else -> null
}

/** The haptic for a toggle turning [on]: Android's own toggle haptics on 14+, a tick before. */
@SuppressLint("InlinedApi")
fun toggleHaptic(on: Boolean, sdk: Int): Int = when {
    sdk >= 34 && on -> HapticFeedbackConstants.TOGGLE_ON
    sdk >= 34 -> HapticFeedbackConstants.TOGGLE_OFF
    else -> HapticFeedbackConstants.CLOCK_TICK
}

/** Plays [constant] on [view] if the app's haptics switch is on. */
internal fun panelHaptic(view: View, constant: Int) {
    if (Prefs.vibrates(view.context)) view.performHapticFeedback(constant)
}

/** The haptic for a toggle that has just turned [on]. */
internal fun toggled(view: View, on: Boolean) = panelHaptic(view, toggleHaptic(on, Build.VERSION.SDK_INT))

/** Squeezes a tile slightly while it is pressed, and springs it back, as Quick Settings does. */
@Composable
internal fun Modifier.pressSqueeze(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.96f else 1f,
        spring(dampingRatio = 1f, stiffness = 1600f),
        label = "squeeze",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
