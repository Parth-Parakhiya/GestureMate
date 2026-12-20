package com.gesturemate.app

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile: one tap locks the phone. */
class GestureMateTile : TileService() {

    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        if (GestureMateService.instance?.lock() == true) return
        // Service is off: open GestureMate so the user can turn it on.
        openGestureMate()
    }
}
