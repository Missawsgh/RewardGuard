package com.rewardguard.app.tile

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.rewardguard.app.MainActivity
import com.rewardguard.app.data.RuntimeState
import com.rewardguard.app.vpn.AdBlockVpnService

/**
 * Quick Settings Tile ("Reward Pause 60s") so players can swipe down mid-game and
 * temporarily allow rewarded ads with a single tap—no floating overlay permission required.
 */
class RewardPauseTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileUi()
    }

    override fun onClick() {
        super.onClick()
        val snapshot = RuntimeState.state.value
        when {
            !snapshot.vpnRunning -> {
                // If VPN isn't prepared yet, open the app so Android can show the VPN consent dialog.
                if (VpnService.prepare(this) != null) {
                    val intent = Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        val pi = android.app.PendingIntent.getActivity(
                            this,
                            10,
                            intent,
                            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                        )
                        startActivityAndCollapse(pi)
                    } else {
                        @Suppress("DEPRECATION")
                        startActivityAndCollapse(intent)
                    }
                } else {
                    AdBlockVpnService.start(this)
                }
            }
            snapshot.isRewardPaused -> {
                AdBlockVpnService.resumeNow(this)
            }
            else -> {
                AdBlockVpnService.pauseForReward(this)
            }
        }
        updateTileUi()
    }

    private fun updateTileUi() {
        val tile = qsTile ?: return
        val snapshot = RuntimeState.state.value

        when {
            !snapshot.vpnRunning -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.label = "Reward Pause"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "VPN off"
                }
            }
            snapshot.isRewardPaused -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "Reward Mode"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "${snapshot.rewardPauseRemainingSec}s left"
                }
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.label = "Reward Pause"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Tap for 60s"
                }
            }
        }
        tile.updateTile()
    }
}
