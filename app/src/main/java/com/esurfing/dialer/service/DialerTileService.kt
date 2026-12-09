package com.esurfing.dialer.service

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.esurfing.dialer.ESurfingApp
import com.esurfing.dialer.core.engine.DialerPhase

class DialerTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val app = application as ESurfingApp
        if (app.dialerEngine.snapshot.value.running) {
            DialerForegroundService.stop(this)
        } else {
            DialerForegroundService.start(this)
        }
        syncTile()
    }

    private fun syncTile() {
        val tile = qsTile ?: return
        val snap = (application as ESurfingApp).dialerEngine.snapshot.value
        tile.state = if (snap.running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "校园网认证"
        tile.subtitle = when {
            !snap.running -> "已关闭"
            snap.phase == DialerPhase.ONLINE -> "已认证"
            snap.phase == DialerPhase.WAITING_WIFI -> "等待 Wi-Fi"
            else -> snap.phase.displayTitle
        }
        tile.updateTile()
    }

    companion object {
        fun requestListeningState(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, DialerTileService::class.java))
            }
        }
    }
}
