package com.example.system

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.MainActivity
import com.example.R
import com.example.assist.AssistPermissionNavigator
import com.example.assist.BubbleStartResult
import com.example.assist.CapitainBubbleService

/**
 * Reactive Quick Settings tile reflecting floating bubble status.
 * Tapping toggles the floating bubble if overlay/notification permissions are granted,
 * or opens the corresponding system Settings screen when missing.
 */
class CapitainTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val running = CapitainBubbleService.isRunning.value
        if (running) {
            AssistPermissionNavigator.stopBubble(this)
            syncTileState(overrideRunning = false)
            return
        }

        if (!AssistPermissionNavigator.canDrawOverlays(this) ||
            !AssistPermissionNavigator.hasPostNotifications(this)
        ) {
            val result = AssistPermissionNavigator.startBubbleOrRedirect(this)
            if (result != BubbleStartResult.STARTED) {
                syncTileState(overrideRunning = false)
                return
            }
        } else {
            AssistPermissionNavigator.startBubbleOrRedirect(this)
            syncTileState(overrideRunning = true)
            return
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_START_VOICE, true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                404,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun syncTileState(overrideRunning: Boolean? = null) {
        val active = overrideRunning ?: CapitainBubbleService.isRunning.value
        qsTile?.apply {
            label = getString(R.string.app_name)
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (active) {
                    getString(R.string.tile_bubble_active)
                } else {
                    getString(R.string.tile_bubble_inactive)
                }
            }
            updateTile()
        }
    }

    companion object {
        const val EXTRA_START_VOICE = "com.example.START_VOICE"
    }
}
