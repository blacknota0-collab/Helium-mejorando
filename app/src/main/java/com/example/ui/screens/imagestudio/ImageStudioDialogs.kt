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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.image.ImagePreset
import com.example.data.image.ImagePromptTools
import com.example.data.image.ImageStudioState
import com.example.data.image.LocalImageModel
import com.example.data.image.ModelProfileMeta
import com.example.data.image.SavedSeedEntry
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import java.io.File
import kotlin.math.roundToInt

// Regex precompilada para validar CFG. Antes se compilaba en cada keystroke.
private val CFG_INPUT_REGEX = Regex("^\\d*\\.?\\d*$")

// Tamaño de decodificación para thumbnails de semilla (44dp → 120px es suficiente para xxhdpi).
private const val SEED_THUMB_DECODE_PX = 120
// Tamaño de decodificación para preview de modelo en el diálogo (160dp max → 400px).
private const val MODEL_PREVIEW_DECODE_PX = 400

@Composable
fun PresetsDialog(
    studio: ImageStudioState,
    onDismiss: () -> Unit,
    onSavePreset: (name: String, includeSeed: Boolean) -> Unit,
    onApplyPreset: (ImagePreset) -> Unit,
    onDeletePreset: (ImagePreset) -> Unit,
) {
    val extra = LocalChatColors.current
    var newName by remember { mutableStateOf("") }
    var includeSeed by remember {
        mutableStateOf(studio.seedLocked || studio.seedText.isNotBlank())
    }
    val candidateSeed = studio.seedText.toLongOrNull() ?: studio.latestResult?.seed?.takeIf { it >= 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recetas / Presets") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(40) },
                    label = { Text("Nombre de la receta") },
                    placeholder = { Text("Ej: Retrato natural") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("preset_name_input"),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { if (candidateSeed != null) includeSeed = !includeSeed },
                ) {
                    Checkbox(
                        checked = includeSeed && candidateSeed != null,
                        onCheckedChange = { includeSeed = it },
                        enabled = candidateSeed != null,
                    )
                    Text(
                        text = if (candidateSeed != null) "Guardar semilla ($candidateSeed)"
                        else "Sin semilla actual (guarda como aleatoria)",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (candidateSeed != null) MaterialTheme.colorScheme.onSurface else extra.mutedText,
                    )
                }
                Button(
                    onClick = {
                        onSavePreset(newName, includeSeed && candidateSeed != null)
                        newName = ""
                    },
                    enabled = studio.prompt.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().testTag("save_preset_confirm_button"),
                ) {
                    Icon(Icons.Outlined.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Guardar configuración actual")
                }

                if (studio.presets.isEmpty()) {
                    Text(
                        "Aún no tienes recetas guardadas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.mutedText,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(studio.presets, key = { it.id }) { preset ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, extra.border, RoundedCornerShape(12.dp))
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onApplyPreset(preset)
                                        onDismiss()
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            preset.name,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            buildString {
                                                append("${preset.steps} pasos · CFG ${"%.1f".format(preset.cfg)}")
                                                if (preset.seed != null) append(" · 🔒 ${preset.seed}")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extra.accent,
                                        )
                                        Text(
                                            preset.prompt,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extra.mutedText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(onClick = { onDeletePreset(preset) }) {
                                        Icon(
                                            Icons.Outlined.Delete,
                                            contentDescription = "Eliminar receta",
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

@Composable
fun ModelProfileDialog(
    model: LocalImageModel,
    profile: ModelProfileMeta?,
    onDismiss: () -> Unit,
    onSave: (notes: String, recSteps: Int?, recCfg: Float?, applyNow: Boolean) -> Unit,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    var notes by remember(model.id) { mutableStateOf(profile?.notes.orEmpty()) }
    var stepsText by remember(model.id) { mutableStateOf(profile?.recommendedSteps?.toString().orEmpty()) }
    var cfgText by remember(model.id) { mutableStateOf(profile?.recommendedCfg?.toString().orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(model.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Memoizamos el File y el ImageRequest por previewPath.
                val previewFile = remember(profile?.previewFilePath) {
                    profile?.previewFilePath?.let { File(it) }?.takeIf { it.exists() }
                }
                if (previewFile != null) {
                    val previewReq = remember(previewFile.absolutePath, previewFile.lastModified()) {
                        ImageRequest.Builder(context)
                            .data(previewFile)
                            .size(MODEL_PREVIEW_DECODE_PX)
                            .bitmapConfig(Bitmap.Config.RGB_565)
                            .memoryCacheKey("model_profile_${model.id}_${previewFile.lastModified()}")
                            .crossfade(true)
                            .build()
                    }
                    AsyncImage(
                        model = previewReq,
                        contentDescription = model.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp).clip(RoundedCornerShape(12.dp)),
                    )
                }

                // Capabilities & Benchmark summary
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (model.hasImg2Img) StatusSuccess.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (model.hasImg2Img) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(16.dp))
                            }
                            Text(
                                text = if (model.hasImg2Img) {
                                    "Admite vae_encoder (Img2Img / Inpainting listo)"
                                } else {
                                    "Sin vae_encoder (solo Texto → Imagen)"
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (model.hasImg2Img) StatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "Motor: ${model.backend.badgeLabel} · Tamaño: ${model.sizeBytes / 1_048_576} MB",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.mutedText,
                        )
                        Text(
                            text = if (model.patchResolutions.isNotEmpty()) {
                                "Patches de resolución: ${model.patchResolutions.joinToString(", ")}"
                            } else {
                                "Resolución nativa: 512×512 (sin archivos .patch)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.mutedText,
                        )
                        if (profile?.avgSecPerStep != null) {
                            Text(
                                "Velocidad medida: ${"%.2f".format(profile.avgSecPerStep)} s/paso " +
                                    "(${profile.sampleCount} ${if (profile.sampleCount == 1) "prueba" else "pruebas"})",
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.accent,
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(300) },
                    label = { Text("Notas (ej: bueno para retratos, realismo)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = stepsText,
                        onValueChange = { if (it.all(Char::isDigit)) stepsText = it.take(2) },
                        label = { Text("Pasos rec.") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = cfgText,
                        // Regex precompilada a nivel de archivo. Antes se compilaba
                        // en cada keystroke.
                        onValueChange = { txt -> if (CFG_INPUT_REGEX.matches(txt)) cfgText = txt.take(4) },
                        label = { Text("CFG rec.") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        notes,
                        stepsText.toIntOrNull()?.coerceIn(4, 40),
                        cfgText.toFloatOrNull()?.coerceIn(1f, 15f),
                        true,
                    )
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
            ) { Text("Guardar y aplicar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        },
    )
}