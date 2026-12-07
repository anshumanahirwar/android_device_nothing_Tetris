/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.tetris.battery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.settingslib.spa.framework.theme.SettingsShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import org.lineageos.settings.tetris.R
import org.lineageos.settings.tetris.ui.PartsPreferenceGroup
import org.lineageos.settings.tetris.ui.PartsSwitchPreference
import org.lineageos.settings.tetris.ui.rememberPartsResumed
import org.lineageos.settings.tetris.ui.rememberSliderHaptics

@Composable
internal fun ChargePowerControls() {
    val resumed = rememberPartsResumed()
    val scope = rememberCoroutineScope()
    val tick = rememberSliderHaptics()
    var state by remember { mutableStateOf(ChargePowerState()) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }
    var watts by remember(state.selectedMw) { mutableStateOf(state.selectedMw / 1000f) }

    LaunchedEffect(resumed) {
        if (!resumed) return@LaunchedEffect
        while (isActive) {
            if (!busy) {
                val readRevision = revision
                val next = withContext(Dispatchers.IO) { ChargePowerSession.manager.readState() }
                if (!busy && readRevision == revision) state = next
            }
            delay(2000)
        }
    }

    fun apply(enabled: Boolean) {
        if (busy || !resumed) return
        busy = true
        failed = false
        revision++
        val selected = watts.roundToInt() * 1000
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    ChargePowerSession.manager.apply(enabled, selected)
                }
                state = result.state
                watts = result.state.selectedMw / 1000f
                failed = !result.successful
            } finally { busy = false }
        }
    }

    val summary = when {
        busy || state.enabled && !state.confirmed -> stringResource(R.string.charge_power_pending)
        !state.available -> stringResource(R.string.charge_power_unavailable)
        state.enabled -> stringResource(R.string.charge_power_value, state.savedMw / 1000)
        else -> stringResource(R.string.charge_power_off)
    }
    PartsPreferenceGroup {
        PartsSwitchPreference(
            title = stringResource(R.string.charge_power_enable), summary = summary,
            checked = state.enabled, enabled = !busy && (state.available || state.enabled),
            onCheckedChange = ::apply,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = SettingsShape.CornerExtraSmall2,
            color = MaterialTheme.colorScheme.surfaceBright,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.charge_power_value, watts.roundToInt()),
                    style = MaterialTheme.typography.titleMedium)
                Slider(value = watts,
                    onValueChange = { value ->
                        val next = value.roundToInt().coerceIn(5, 33).toFloat()
                        if (next != watts) tick()
                        watts = next
                    },
                    onValueChangeFinished = { apply(true) },
                    valueRange = 5f..33f, steps = 27,
                    enabled = state.enabled && state.available && !busy,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.charge_power_range_start))
                    Text(stringResource(R.string.charge_power_range_end))
                }
                if (failed) Text(stringResource(R.string.charge_power_error), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.charge_power_about), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
