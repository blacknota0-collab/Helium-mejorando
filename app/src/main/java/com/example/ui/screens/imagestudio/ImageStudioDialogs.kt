package com.example.ui.screens.imagestudio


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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.image.ImagePreset
import com.example.data.image.ImageStudioState
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError

// Regex precompilada para validar CFG. Antes se compilaba en cada keystroke.
internal val CFG_INPUT_REGEX = Regex("^\\d*\\.?\\d*$")

// Tamaño de decodificación para thumbnails de semilla (44dp → 120px es suficiente para xxhdpi).
internal const val SEED_THUMB_DECODE_PX = 120

// Tamaño de decodificación para preview de modelo en el diálogo (160dp max → 400px).
internal const val MODEL_PREVIEW_DECODE_PX = 400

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
