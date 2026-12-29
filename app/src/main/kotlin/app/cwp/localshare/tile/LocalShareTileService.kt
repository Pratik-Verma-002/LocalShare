package app.cwp.localshare.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.cwp.localshare.core.transfer.TransferEngine
import app.cwp.localshare.core.transfer.TransferForegroundService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class LocalShareTileService : TileService() {

    @Inject lateinit var transferEngine: TransferEngine

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val currentlyActive = transferEngine.isServerListening.value
        if (currentlyActive) {
            TransferForegroundService.stopReceiveMode(this)
        } else {
            TransferForegroundService.startReceiveMode(this)
        }
        qsTile?.apply {
            state = if (currentlyActive) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            updateTile()
        }
    }

    private fun updateTileState() {
        val active = transferEngine.isServerListening.value
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }
}
