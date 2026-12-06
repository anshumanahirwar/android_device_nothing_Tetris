/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.tetris.battery

import org.lineageos.settings.tetris.consent.PartsControlGate

internal data class ChargePowerStatus(
    val limitMw: Int, val ready: Boolean, val voltageMv: Int, val inputUa: Int, val error: Int,
) {
    companion object {
        fun parse(raw: String): ChargePowerStatus? {
            if (raw.length > 256 || raw.trim().contains('\n')) return null
            val fields = mutableMapOf<String, Int>()
            for (field in raw.trim().split(Regex("[ \\t]+"))) {
                val pair = field.split('=')
                if (pair.size != 2) return null
                val number = pair[1].toIntOrNull() ?: return null
                if (fields.put(pair[0], number) != null) return null
            }
            if (fields.keys != setOf("version", "limit_mw", "ready", "vbus_mv", "input_ua", "error") ||
                fields["version"] != 1) return null
            val limit = fields.getValue("limit_mw")
            val ready = fields.getValue("ready")
            val voltage = fields.getValue("vbus_mv")
            val current = fields.getValue("input_ua")
            val error = fields.getValue("error")
            if (!validPower(limit) || ready !in 0..1 || voltage !in -4095..21000 ||
                current !in 0..9000000 || error !in -4095..0) return null
            return ChargePowerStatus(limit, ready == 1, voltage, current, error)
        }
    }
}

internal fun validPower(mw: Int) = mw == 0 || (mw in 5000..33000 && mw % 1000 == 0)

internal data class ChargePowerState(
    val savedMw: Int = 0,
    val selectedMw: Int = 15000,
    val status: ChargePowerStatus? = null,
) {
    val enabled: Boolean get() = savedMw > 0
    val available: Boolean get() = status?.ready == true
    val confirmed: Boolean get() = status?.let { it.ready && it.error == 0 && it.limitMw == savedMw } == true
}

internal interface ChargePowerPort {
    fun savedMw(): Int
    fun selectedMw(): Int
    fun readStatus(): String
    fun saveMw(mw: Int)
    fun selectMw(mw: Int)
    fun now(): Long
    fun pause()
}

internal data class ChargePowerResult(val state: ChargePowerState, val successful: Boolean)

/** Init restores the saved vote at boot; the driver enforces it while Parts is closed. */
internal class ChargePowerManager(private val port: ChargePowerPort) {
    @Synchronized fun readState(): ChargePowerState {
        val saved = runCatching { port.savedMw().takeIf(::validPower) }.getOrNull() ?: 0
        val selected = runCatching { port.selectedMw().takeIf { validPower(it) && it > 0 } }.getOrNull() ?: 15000
        val status = runCatching { ChargePowerStatus.parse(port.readStatus()) }.getOrNull()
        return ChargePowerState(saved, selected, status)
    }

    @Synchronized fun apply(enabled: Boolean, selectedMw: Int): ChargePowerResult {
        if (selectedMw == 0 || !validPower(selectedMw)) return ChargePowerResult(readState(), false)
        return PartsControlGate.runIfAllowed {
            val before = readState()
            if (enabled && !before.available) return@runIfAllowed ChargePowerResult(before, false)
            val target = if (enabled) selectedMw else 0
            try {
                port.selectMw(selectedMw)
                port.saveMw(target)
                val after = await(target)
                if (after != null) return@runIfAllowed ChargePowerResult(after, true)
            } catch (_: Exception) { }
            // Restore the saved vote as well as the live request after failed acknowledgement.
            runCatching { port.selectMw(before.selectedMw); port.saveMw(before.savedMw) }
            ChargePowerResult(readState(), false)
        } ?: ChargePowerResult(readState(), false)
    }

    @Synchronized fun disableForConsent(): Boolean = runCatching {
        port.saveMw(0)
        await(0) != null
    }.getOrDefault(false)

    private fun await(target: Int): ChargePowerState? {
        val deadline = port.now() + 8000
        do {
            val state = readState()
            // Clearing a preference remains possible on a kernel without the feature.
            if (port.savedMw() == target && (state.status == null && target == 0 ||
                    state.status?.let { it.limitMw == target && (it.error == 0 || target == 0 && !it.ready) } == true)) return state
            port.pause()
        } while (port.now() < deadline)
        return null
    }
}
