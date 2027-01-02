package com.example.ui.screens.imagestudio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.image.ImageStudioState
import com.example.data.image.LocalImageModel
import com.example.data.image.ModelProfileMeta
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusSuccess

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
