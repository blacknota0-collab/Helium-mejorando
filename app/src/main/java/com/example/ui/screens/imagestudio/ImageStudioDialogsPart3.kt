package com.example.ui.screens.imagestudio

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.image.LocalImageModel
import com.example.data.image.ModelProfileMeta
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusSuccess
import java.io.File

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
