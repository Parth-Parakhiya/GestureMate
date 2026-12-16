package com.gestura.app

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile: one tap locks the phone. */
class GesturaTile : TileService() {

    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        if (GesturaService.instance?.lock() == true) return
        // Service is off: open Gestura so the user can turn it on.
        openGestura()
    }
}
