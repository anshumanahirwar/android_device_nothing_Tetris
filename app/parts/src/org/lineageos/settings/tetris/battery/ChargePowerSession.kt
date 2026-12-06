/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.tetris.battery

import android.os.SystemClock
import android.os.SystemProperties
import java.io.File

internal object ChargePowerSession {
    const val REQUEST = "persist.sys.tetrisparts.charge_power"
    private const val LEVEL = "persist.sys.tetrisparts.charge_power_level"
    val manager = ChargePowerManager(object : ChargePowerPort {
        override fun savedMw() = SystemProperties.getInt(REQUEST, 0)
        override fun selectedMw() = SystemProperties.getInt(LEVEL, 15000)
        override fun readStatus() = File("/sys/devices/platform/charger/charge_power_status").readText()
        override fun saveMw(mw: Int) = SystemProperties.set(REQUEST, mw.toString())
        override fun selectMw(mw: Int) = SystemProperties.set(LEVEL, mw.toString())
        override fun now() = SystemClock.elapsedRealtime()
        override fun pause() = Thread.sleep(100)
    })
}
