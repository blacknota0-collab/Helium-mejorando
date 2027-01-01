package com.example.ui.screens.imagestudio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageStudioState
import com.example.data.image.LocalImageModel
import com.example.data.image.ModelProfileMeta
import com.example.data.image.QueuedImageJob
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import kotlin.math.roundToInt

// Tamaño de decodificación del preview grande (720px es suficiente para la card).
private const val LATEST_RESULT_DECODE_PX = 720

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

@Composable
internal fun RuntimeStatusCard(
    studio: ImageStudioState,
    onOpenLocalDream: () -> Unit,
) {
    val extra = LocalChatColors.current
    val ready = studio.runtime.isBinaryPresent
    var expanded by remember(ready) { mutableStateOf(!ready) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (ready) StatusSuccess.copy(alpha = 0.10f) else extra.accentSoft,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { expanded = !expanded },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    if (ready) Icons.Outlined.CheckCircle else Icons.Outlined.Info,
                    contentDescription = null,
                    tint = if (ready) StatusSuccess else extra.accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (ready) {
                        "Motor listo (${studio.runtime.qnnLibsCount} libs QNN)"
                    } else {
                        "Motor QNN listo para compilar en GitHub Actions"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (ready) StatusSuccess else extra.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Ocultar detalles" else "Mostrar detalles",
                    tint = extra.mutedText,
                    modifier = Modifier.size(18.dp),
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (ready) {
                            "Se libera Gemma automáticamente al generar para dejar libre la RAM del NPU."
                        } else {
                            "En la vista previa faltan los .so nativos; el APK de GitHub Actions los empaqueta solos. Mientras tanto puedes abrir Local Dream."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!ready) {
                        OutlinedButton(
                            onClick = onOpenLocalDream,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.image_studio_open_local_dream))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ModelPickerCard(
    studio: ImageStudioState,
    onSelectModel: (LocalImageModel) -> Unit,
    onInspectModel: (LocalImageModel) -> Unit,
    onImportZip: () -> Unit,
    onRequestDelete: (LocalImageModel) -> Unit,
) {
    val extra = LocalChatColors.current
    val selectedModel = remember(studio.models, studio.selectedModelId) {
        studio.models.firstOrNull { it.id == studio.selectedModelId }
    }
    var expanded by remember(selectedModel?.id) { mutableStateOf(selectedModel == null) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border.copy(alpha = 0.65f), RoundedCornerShape(18.dp)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = selectedModel?.name ?: "Modelos locales (${studio.models.size})",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val current = selectedModel
                    Text(
                        text = if (current != null && !expanded) {
                            "${current.backend.badgeLabel} · ${current.sizeBytes / 1_048_576} MB · Toca para cambiar"
                        } else {
                            "Toca ⓘ para ver vae_encoder, notas y velocidad"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Contraer modelos" else "Expandir modelos",
                    tint = extra.mutedText,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onImportZip,
                        enabled = !studio.isImportingModel && !studio.isGenerating,
                        modifier = Modifier.fillMaxWidth().testTag("image_import_zip_button"),
                    ) {
                        Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.image_studio_import_zip))
                    }

                    if (studio.models.isEmpty()) {
                        Text(
                            "No hay modelos importados todavía. Toca «Importar .zip» y selecciona uno de tu carpeta «Generación de imágenes».",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.mutedText,
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            studio.models.forEach { model ->
                                key(model.id) {
                                    val selected = model.id == studio.selectedModelId
                                    val profile: ModelProfileMeta? = studio.modelProfiles[model.id]
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (selected) extra.accentSoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier
                                            .border(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) extra.accent else extra.border,
                                                shape = RoundedCornerShape(14.dp),
                                            )
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                onSelectModel(model)
                                                expanded = false
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    model.name,
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                    color = if (selected) extra.accent else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    "${model.backend.badgeLabel} · ${model.sizeBytes / 1_048_576} MB" +
                                                        (profile?.avgSecPerStep?.let { " · ${"%.2f".format(it)}s/p" } ?: ""),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = extra.mutedText,
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    if (model.hasImg2Img) {
                                                        Icon(
                                                            Icons.Outlined.CheckCircle,
                                                            contentDescription = null,
                                                            tint = StatusSuccess,
                                                            modifier = Modifier.size(12.dp),
                                                        )
                                                        Text("vae_encoder · Img2Img", style = MaterialTheme.typography.labelSmall, color = StatusSuccess)
                                                    } else {
                                                        Text("Solo Texto→Imagen", style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
                                                    }
                                                    if (model.patchResolutions.isNotEmpty()) {
                                                        Text("· +${model.patchResolutions.size} patch", style = MaterialTheme.typography.labelSmall, color = extra.accent)
                                                    }
                                                }
                                            }
                                            IconButton(onClick = { onInspectModel(model) }) {
                                                Icon(Icons.Outlined.Info, contentDescription = "Ficha de ${model.name}", tint = extra.accent, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { onRequestDelete(model) }) {
                                                Icon(Icons.Outlined.Delete, contentDescription = "Eliminar ${model.name}", tint = extra.mutedText, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LiveProgressCard(studio: ImageStudioState) {
    val extra = LocalChatColors.current
    // BitmapFactory.Options con RGB_565: ~50% menos RAM que ARGB_8888.
    // Antes se decodificaba con ARGB_8888 (4 bytes/píxel). Un preview 512×512
    // pasaba de 1 MB a 0.5 MB. Con 20-40 pasos de difusión, esto ahorra ~10-20 MB
    // de allocations secuenciales por generación.
    val previewBitmap = remember(studio.livePreviewBytes) {
        studio.livePreviewBytes?.let { bytes ->
            runCatching {
                BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.RGB_565
                    },
                )
            }.getOrNull()
        }
    }
    // Keep a 2-slot ring buffer so superseded SSE preview bitmaps are recycled cleanly without draw races
    val previewBuffer = remember { ArrayDeque<Bitmap>() }
    DisposableEffect(previewBitmap) {
        if (previewBitmap != null && !previewBitmap.isRecycled) {
            previewBuffer.addLast(previewBitmap)
            while (previewBuffer.size > 2) {
                val old = previewBuffer.removeFirst()
                if (old !== previewBitmap && !old.isRecycled) old.recycle()
            }
        }
        onDispose { }
    }
    DisposableEffect(Unit) {
        onDispose {
            previewBuffer.forEach { if (!it.isRecycled) it.recycle() }
            previewBuffer.clear()
        }
    }

    val startElapsedMs = remember(studio.isGenerating, studio.batchCurrentIndex, studio.progressTotalSteps) {
        SystemClock.elapsedRealtime()
    }
    val etaLabel = remember(studio.progressStep, studio.progressTotalSteps, startElapsedMs) {
        if (studio.progressStep <= 0 || studio.progressTotalSteps <= 0) {
            null
        } else {
            val elapsedSec = ((SystemClock.elapsedRealtime() - startElapsedMs) / 1000f).coerceAtLeast(0.1f)
            val secPerStep = elapsedSec / studio.progressStep
            val remainingSteps = (studio.progressTotalSteps - studio.progressStep).coerceAtLeast(0)
            val remainingSec = (remainingSteps * secPerStep).roundToInt()
            if (remainingSteps > 0 && elapsedSec >= 1.0f) {
                "~${remainingSec}s rest. · ${"%.1f".format(secPerStep)}s/paso"
            } else {
                "${elapsedSec.roundToInt()}s"
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border, RoundedCornerShape(18.dp)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val total = studio.progressTotalSteps.coerceAtLeast(1)
            val progress = if (studio.progressTotalSteps > 0) {
                (studio.progressStep.toFloat() / total).coerceIn(0f, 1f)
            } else 0f
            val batchPrefix = if (studio.batchTotalCount > 1 && studio.batchCurrentIndex > 0) {
                "Lote ${studio.batchCurrentIndex}/${studio.batchTotalCount} · "
            } else ""
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (studio.progressTotalSteps > 0) {
                        "${batchPrefix}Paso ${studio.progressStep} / ${studio.progressTotalSteps}"
                    } else {
                        studio.statusText.ifBlank { "Preparando motor local…" }
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = extra.accent,
                    modifier = Modifier.weight(1f),
                )
                if (etaLabel != null) {
                    Text(
                        text = etaLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.mutedText,
                    )
                }
            }
            if (studio.progressTotalSteps > 0) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = extra.accent,
                    trackColor = extra.accentSoft,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
            } else {
                LinearProgressIndicator(
                    color = extra.accent,
                    trackColor = extra.accentSoft,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
            }
            previewBitmap?.takeIf { !it.isRecycled }?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Vista previa de generación",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)),
                )
            }
        }
    }
}

@Composable
internal fun LatestResultCard(
    record: GeneratedImageRecord,
    onOpenFull: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onReuseSeed: () -> Unit,
    onSendToChat: () -> Unit,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    // ImageRequest memoizado: antes se construía en cada recomposición del card.
    // RGB_565 + size(720) reduce ~50% la RAM del bitmap decodificado.
    val imageRequest = remember(record.file.absolutePath, record.file.lastModified()) {
        ImageRequest.Builder(context)
            .data(record.file)
            .size(LATEST_RESULT_DECODE_PX)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .memoryCacheKey("latest_${record.id}_${record.file.lastModified()}")
            .crossfade(true)
            .build()
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border, RoundedCornerShape(20.dp)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = record.prompt,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenFull),
            )
            Text(
                "${record.modelName} · ${record.steps} pasos · CFG ${"%.1f".format(record.cfg)} · " +
                    "semilla ${record.seed} · ${"%.1f".format(record.durationMs / 1000f)} s",
                style = MaterialTheme.typography.labelSmall,
                color = extra.mutedText,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = onSave) {
                    Icon(Icons.Outlined.Download, contentDescription = "Guardar en galería")
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Outlined.Share, contentDescription = "Compartir imagen")
                }
                IconButton(onClick = onReuseSeed) {
                    Icon(Icons.Outlined.Lock, contentDescription = "Fijar semilla")
                }
                IconButton(onClick = onSendToChat) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Enviar al chat", tint = extra.accent)
                }
            }
        }
    }
}

@Composable
internal fun PendingQueueCard(
    queue: List<QueuedImageJob>,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    val extra = LocalChatColors.current
    // Memoizamos el take(5): antes se creaba una lista nueva en cada recomposición.
    val previewJobs = remember(queue) { queue.take(5) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border, RoundedCornerShape(16.dp)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Cola pendiente (${queue.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
                AssistChip(onClick = onClear, label = { Text("Vaciar") })
            }
            previewJobs.forEach { job ->
                key(job.id) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                job.label.ifBlank { job.modelName },
                                style = MaterialTheme.typography.labelMedium,
                                color = extra.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                job.prompt,
                                style = MaterialTheme.typography.labelSmall,
                                color = extra.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onRemove(job.id) }) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = "Quitar de la cola",
                                modifier = Modifier.size(18.dp),
                                tint = extra.mutedText,
                            )
                        }
                    }
                }
            }
            if (queue.size > 5) {
                Text("… y ${queue.size - 5} tareas más", style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
            }
        }
    }
}
