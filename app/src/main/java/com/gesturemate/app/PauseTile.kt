package com.gesturemate.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.StringRes

/** How the GestureMate tile looks: its state and its subtitle. */
data class TileLook(val state: Int, @StringRes val subtitle: Int)

/**
 * On (active), Paused, or Off while the service isn't running. Off is inactive, not unavailable:
 * Quick Settings ignores taps on unavailable tiles, and a tap must open GestureMate to turn it on.
 */
fun tileLook(serviceRunning: Boolean, paused: Boolean): TileLook = when {
    !serviceRunning -> TileLook(Tile.STATE_INACTIVE, R.string.tile_off)
    paused -> TileLook(Tile.STATE_INACTIVE, R.string.tile_paused)
    else -> TileLook(Tile.STATE_ACTIVE, R.string.tile_on)
}

/** Quick Settings tile "GestureMate": one tap pauses or resumes every gesture. Long-press opens GestureMate. */
class PauseTile : TileService() {

    override fun onStartListening() = show()

    override fun onClick() {
        if (GestureMateService.instance == null) return openGestureMate()
        Prefs.setPaused(this, !Prefs.paused(this))
        show()
    }

    private fun show() {
        val look = tileLook(GestureMateService.instance != null, Prefs.paused(this))
        qsTile?.apply {
            state = look.state
            subtitle = getString(look.subtitle)
            updateTile()
        }
    }

    companion object {
        /** Asks Quick Settings to redraw the tile (a pause from the app, the service starting or stopping). */
        fun refresh(context: Context) {
            runCatching { requestListeningState(context, ComponentName(context, PauseTile::class.java)) }
        }
    }
}

/** Opens GestureMate from a tile and closes the shade: the service is off, so the user can turn it on. */
// The Intent overload is only used below Android 14, where it is the only option.
@SuppressLint("StartActivityAndCollapseDeprecated")
fun TileService.openGestureMate() {
    val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
    } else {
        @Suppress("DEPRECATION")
        startActivityAndCollapse(intent)
    }
}
