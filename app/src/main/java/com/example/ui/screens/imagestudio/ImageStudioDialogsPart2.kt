package com.example.ui.screens.imagestudio

import android.graphics.Bitmap
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.image.ImagePreset
import com.example.data.image.ImagePromptTools
import com.example.data.image.ImageStudioState
import com.example.data.image.SavedSeedEntry
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import java.io.File
import kotlin.math.roundToInt

@Composable
fun SavedSeedsDialog(
    studio: ImageStudioState,
    onDismiss: () -> Unit,
    onSaveSeed: (name: String, seed: Long, modelName: String, promptSnippet: String, previewPath: String?) -> Unit,
    onApplySeed: (SavedSeedEntry) -> Unit,
    onDeleteSeed: (SavedSeedEntry) -> Unit,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    val currentSeed = studio.seedText.toLongOrNull() ?: studio.latestResult?.seed?.takeIf { it >= 0 }
    // Memoizado: antes se hacía `firstOrNull` O(n) en cada recomposición.
    val activeModelName = remember(studio.models, studio.selectedModelId, studio.latestResult) {
        studio.models.firstOrNull { it.id == studio.selectedModelId }?.name
            ?: studio.latestResult?.modelName
            ?: "SD 1.5"
    }
    var seedName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Semillas y personajes") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (currentSeed != null) {
                    OutlinedTextField(
                        value = seedName,
                        onValueChange = { seedName = it.take(40) },
                        label = { Text("Etiqueta para semilla $currentSeed") },
                        placeholder = { Text("Ej: Personaje A · retrato") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("save_seed_name_input"),
                    )
                    Button(
                        onClick = {
                            onSaveSeed(
                                seedName,
                                currentSeed,
                                activeModelName,
                                studio.prompt.ifBlank { studio.latestResult?.prompt.orEmpty() },
                                studio.latestResult?.takeIf { it.seed == currentSeed }?.file?.absolutePath,
                            )
                            seedName = ""
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth().testTag("save_seed_confirm_button"),
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Guardar semilla $currentSeed")
                    }
                } else {
                    Text(
                        "Genera una imagen o escribe un número de semilla para guardarla.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.mutedText,
                    )
                }

                if (studio.savedSeeds.isEmpty()) {
                    Text(
                        "Todavía no hay semillas guardadas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.mutedText,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(studio.savedSeeds, key = { it.id }) { entry ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, extra.border, RoundedCornerShape(12.dp))
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onApplySeed(entry)
                                        onDismiss()
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    // Memoizamos el File y el ImageRequest por entry.
                                    // Antes: `File(it)` en cada recomposición + ImageRequest interno
                                    // de Coil por cada AsyncImage sin request memoizado.
                                    val thumbFile = remember(entry.previewFilePath) {
                                        entry.previewFilePath?.let { File(it) }?.takeIf { it.exists() }
                                    }
                                    if (thumbFile != null) {
                                        val thumbReq = remember(thumbFile.absolutePath, thumbFile.lastModified()) {
                                            ImageRequest.Builder(context)
                                                .data(thumbFile)
                                                .size(SEED_THUMB_DECODE_PX)
                                                .bitmapConfig(Bitmap.Config.RGB_565)
                                                .memoryCacheKey("seed_${entry.id}_${thumbFile.lastModified()}")
                                                .crossfade(true)
                                                .build()
                                        }
                                        AsyncImage(
                                            model = thumbReq,
                                            contentDescription = entry.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                                        )
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            entry.name,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "${entry.seed} · ${entry.modelName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extra.accent,
                                        )
                                        if (entry.promptSnippet.isNotBlank()) {
                                            Text(
                                                entry.promptSnippet,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = extra.mutedText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteSeed(entry) }) {
                                        Icon(
                                            Icons.Outlined.Delete,
                                            contentDescription = "Borrar semilla",
                                            tint = StatusError,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        },
    )
}

@Composable
fun PromptBlenderDialog(
    currentPrompt: String,
    presets: List<ImagePreset>,
    onDismiss: () -> Unit,
    onApplyBlend: (promptA: String, promptB: String, weightA: Float) -> Unit,
) {
    val extra = LocalChatColors.current
    var promptA by remember { mutableStateOf(currentPrompt) }
    var promptB by remember { mutableStateOf(presets.firstOrNull()?.prompt.orEmpty()) }
    var weightA by remember { mutableFloatStateOf(0.5f) }
    val preview = remember(promptA, promptB, weightA) {
        ImagePromptTools.blendPrompts(promptA, promptB, weightA)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mezclador de prompts") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = promptA,
                    onValueChange = { promptA = it },
                    label = { Text("Prompt A (${(weightA * 100).roundToInt()}%)") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = promptB,
                    onValueChange = { promptB = it },
                    label = { Text("Prompt B (${((1f - weightA) * 100).roundToInt()}%)") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Slider(
                    value = weightA,
                    onValueChange = { weightA = it },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = extra.accent, activeTrackColor = extra.accent),
                )
                if (preview.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = extra.accentSoft,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            preview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = preview.isNotBlank(),
                onClick = {
                    onApplyBlend(promptA, promptB, weightA)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
            ) { Text("Aplicar mezcla") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
