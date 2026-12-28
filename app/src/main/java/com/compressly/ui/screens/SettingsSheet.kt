package com.compressly.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.compressly.R
import com.compressly.core.Feel
import com.compressly.core.Format
import com.compressly.ui.studio.knobColors
import com.compressly.ui.theme.Brand
import kotlin.math.roundToInt

private const val STEPS = 10

/** How strong the phone vibrates. Every step of the slider can be felt while the finger is still on it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf((Feel.level(context) * STEPS).roundToInt()) }
    val label = stringResource(R.string.vibration)
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.Lilac, contentColor = Brand.Ink) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineMedium)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(
                    if (step == 0) stringResource(R.string.vibration_off) else Format.percent(step / STEPS.toFloat()),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            @Suppress("DEPRECATION")
            Slider(
                value = step.toFloat(),
                onValueChange = {
                    val now = it.roundToInt()
                    if (now != step) {
                        step = now
                        Feel.setLevel(context, now / STEPS.toFloat())
                        Feel.SAMPLE.play(context)
                    }
                },
                valueRange = 0f..STEPS.toFloat(),
                steps = STEPS - 1,
                colors = knobColors(),
                modifier = Modifier.semantics { contentDescription = label },
            )
            Text(stringResource(R.string.vibration_note), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
