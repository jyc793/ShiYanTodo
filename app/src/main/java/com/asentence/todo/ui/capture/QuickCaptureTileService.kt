package com.asentence.todo.ui.capture

import android.app.PendingIntent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.service.quicksettings.PendingIntentActivityWrapper
import androidx.core.service.quicksettings.TileServiceCompat

class QuickCaptureTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "拾言快记"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = QuickCaptureActivity.createLaunchIntent(this)
        val wrapper = PendingIntentActivityWrapper(
            this,
            70_001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT,
            false,
        )
        TileServiceCompat.startActivityAndCollapse(this, wrapper)
    }
}
