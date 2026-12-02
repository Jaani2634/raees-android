package com.raees.assistant

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick Settings tile: "Raees Suno".
 * Notification shade se ek tap par Raees khulta hai aur sunna shuru
 * karta hai. Tile ko user khud shade me edit karke lagata hai.
 */
class RaeesTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let {
            it.state = Tile.STATE_ACTIVE
            it.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("auto_listen", true)
        }
        startActivityAndCollapse(intent)
    }
}
