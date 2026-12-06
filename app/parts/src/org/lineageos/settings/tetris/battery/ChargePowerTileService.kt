/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.tetris.battery

import android.app.PendingIntent
import android.content.Intent
import android.os.UserHandle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lineageos.settings.tetris.R
import org.lineageos.settings.tetris.consent.TermsConsent

class ChargePowerTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening = scope.launch {
            while (isActive) {
                val accepted = TermsConsent.isAccepted(this@ChargePowerTileService)
                val value = withContext(Dispatchers.IO) { ChargePowerSession.manager.readState() }
                qsTile?.apply {
                    label = getString(R.string.charge_power_title)
                    state = when {
                        UserHandle.myUserId() != UserHandle.USER_SYSTEM -> Tile.STATE_UNAVAILABLE
                        !accepted -> Tile.STATE_INACTIVE
                        !value.available && !value.enabled -> Tile.STATE_UNAVAILABLE
                        value.enabled && value.confirmed -> Tile.STATE_ACTIVE
                        else -> Tile.STATE_INACTIVE
                    }
                    subtitle = when {
                        !accepted -> getString(R.string.charge_power_terms)
                        value.enabled && !value.confirmed -> getString(R.string.charge_power_pending)
                        !value.available -> getString(R.string.charge_power_unavailable)
                        value.enabled -> getString(R.string.charge_power_value, value.savedMw / 1000)
                        else -> getString(R.string.charge_power_off)
                    }
                    contentDescription = "$label, $subtitle"
                    updateTile()
                }
                delay(2000)
            }
        }
    }

    override fun onClick() {
        super.onClick()
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) return
        val intent = Intent(this, ChargePowerActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
