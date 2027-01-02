package com.example.ui.screens.imagestudio


import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.image.ImageStudioState
import com.example.data.image.LocalImageModel
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import kotlin.math.roundToInt

// Tamaño de decodificación del preview grande (720px es suficiente para la card).
internal const val LATEST_RESULT_DECODE_PX = 720

/**
 * Extracted from ImageStudioGenerateTab.kt to keep UI files compact and modular:
 * collapsible runtime/model cards, parameter controls, queue card, live progress, and latest result.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenerationParametersCard(
    studio: ImageStudioState,
    selectedModel: LocalImageModel?,
    onUpdateState: ((ImageStudioState) -> ImageStudioState) -> Unit,
    onLockSeed: () -> Unit,
    onRandomSeed: () -> Unit,
    onStepSeed: (Long) -> Unit,
    onOpenSavedSeeds: () -> Unit,
) {
    val extra = LocalChatColors.current
    val availableResolutions = remember(selectedModel) {
        val base = mutableListOf(512 to 512)
        selectedModel?.patchResolutions.orEmpty().forEach { label ->
            val m = Regex("(\\d{3,4})[x×](\\d{3,4})").find(label)
            if (m != null) {
                val pair = m.groupValues[1].toInt() to m.groupValues[2].toInt()
                if (pair !in base) base += pair
            }
        }
        base
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border.copy(alpha = 0.65f), RoundedCornerShape(18.dp)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Resolución", style = MaterialTheme.typography.labelLarge)
                Text(
                    "${studio.width}×${studio.height}",
                    style = MaterialTheme.typography.labelMedium,
                    color = extra.accent,
                )
            }
            if (availableResolutions.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    availableResolutions.forEach { (w, h) ->
                        key("${w}x$h") {
                            FilterChip(
                                selected = studio.width == w && studio.height == h,
                                onClick = { onUpdateState { it.copy(width = w, height = h) } },
                                label = { Text("${w}×${h}") },
                            )
                        }
                    }
                }
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Pasos", style = MaterialTheme.typography.labelLarge)
                    Text("${studio.steps}", style = MaterialTheme.typography.labelLarge, color = extra.accent)
                }
                Slider(
                    value = studio.steps.toFloat(),
                    onValueChange = { v ->
                        onUpdateState { it.copy(steps = v.roundToInt().coerceIn(4, 40)) }
                    },
                    valueRange = 4f..40f,
                    colors = SliderDefaults.colors(thumbColor = extra.accent, activeTrackColor = extra.accent),
                    modifier = Modifier.testTag("image_steps_slider"),
                )
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("CFG (fidelidad)", style = MaterialTheme.typography.labelLarge)
                    Text("%.1f".format(studio.cfg), style = MaterialTheme.typography.labelLarge, color = extra.accent)
                }
                Slider(
                    value = studio.cfg,
                    onValueChange = { v ->
                        val snapped = (v * 2f).roundToInt() / 2f
                        onUpdateState { it.copy(cfg = snapped.coerceIn(1f, 15f)) }
                    },
                    valueRange = 1f..15f,
                    colors = SliderDefaults.colors(thumbColor = extra.accent, activeTrackColor = extra.accent),
                    modifier = Modifier.testTag("image_cfg_slider"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Semilla", style = MaterialTheme.typography.labelLarge)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (studio.seedLocked && studio.seedText.isNotBlank()) extra.accentSoft else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = if (studio.seedLocked && studio.seedText.isNotBlank()) "Fijada: ${studio.seedText}"
                        else "Aleatoria",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (studio.seedLocked && studio.seedText.isNotBlank()) extra.accent else extra.mutedText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedTextField(
                    value = studio.seedText,
                    onValueChange = { txt ->
                        if (txt.all { it.isDigit() }) {
                            onUpdateState { it.copy(seedText = txt.take(12), seedLocked = txt.isNotBlank()) }
                        }
                    },
                    label = { Text("Número (vacío = aleatoria)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f).testTag("image_seed_input"),
                )
                IconButton(
                    onClick = onLockSeed,
                    modifier = Modifier.testTag("image_lock_seed_button"),
                ) {
                    Icon(
                        if (studio.seedLocked && studio.seedText.isNotBlank()) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                        contentDescription = "Fijar última semilla",
                        tint = if (studio.seedLocked && studio.seedText.isNotBlank()) extra.accent else MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(
                    onClick = onRandomSeed,
                    modifier = Modifier.testTag("image_random_seed_button"),
                ) {
                    Icon(Icons.Outlined.Casino, contentDescription = "Semilla aleatoria", tint = extra.accent)
                }
                IconButton(
                    onClick = onOpenSavedSeeds,
                    modifier = Modifier.testTag("image_save_seed_button"),
                ) {
                    Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Guardar semilla", tint = extra.accent)
                }
            }
            if (studio.seedText.isNotBlank() || studio.latestResult != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AssistChip(onClick = { onStepSeed(-1L) }, label = { Text("Semilla −1") })
                    AssistChip(onClick = { onStepSeed(1L) }, label = { Text("Semilla +1") })
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Cantidad (lote)", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 4, 8).forEach { count ->
                        key(count) {
                            FilterChip(
                                selected = studio.batchCount == count,
                                onClick = { onUpdateState { it.copy(batchCount = count) } },
                                label = { Text("$count") },
                                modifier = Modifier.testTag("image_batch_count_$count"),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Pausa térmica automática", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Estado equipo: ${studio.thermalSnapshot.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (studio.thermalSnapshot.shouldPause) StatusError else extra.mutedText,
                    )
                }
                Switch(
                    checked = studio.autoThermalGuard,
                    onCheckedChange = { checked ->
                        onUpdateState { it.copy(autoThermalGuard = checked) }
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.image_studio_live_preview), style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = studio.showLivePreview,
                    onCheckedChange = { checked ->
                        onUpdateState { it.copy(showLivePreview = checked) }
                    },
                )
            }
        }
    }
}
