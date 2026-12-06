/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.tetris.battery

import android.os.Bundle
import android.os.UserHandle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.lineageos.settings.tetris.R
import org.lineageos.settings.tetris.consent.TermsActivity
import org.lineageos.settings.tetris.consent.TermsConsent
import org.lineageos.settings.tetris.ui.TetrisPartsTheme

/** A floating Activity lets SystemUI supply the QS tile's native launch transition. */
class ChargePowerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!allowed()) return
        setContent {
            TetrisPartsTheme {
                Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().heightIn(max = 600.dp)
                        .verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.charge_power_title),
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.padding(horizontal = 24.dp))
                        ChargePowerControls()
                        TextButton(onClick = ::finish,
                            modifier = Modifier.align(Alignment.End).padding(end = 16.dp)) {
                            Text(stringResource(android.R.string.ok))
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isFinishing) allowed()
    }

    private fun allowed(): Boolean {
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) { finish(); return false }
        if (TermsConsent.synchronize(this)) return true
        startActivity(TermsActivity.intent(this, mandatory = false))
        finish()
        return false
    }
}
