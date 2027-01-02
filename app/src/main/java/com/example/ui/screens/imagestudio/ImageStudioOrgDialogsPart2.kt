package com.example.ui.screens.imagestudio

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.image.ImageGalleryTools
import com.example.data.image.ImageStudioState
import com.example.ui.theme.LocalChatColors

@Composable
fun VaultPinDialog(
    isSetup: Boolean,
    canUseDeviceLock: Boolean,
    onDismiss: () -> Unit,
    onConfirmPin: (pin: String, useDeviceLock: Boolean) -> Unit,
    onRequestDeviceUnlock: () -> Unit,
) {
    val extra = LocalChatColors.current
    var pin by remember { mutableStateOf("") }
    var allowDeviceLock by remember { mutableStateOf(canUseDeviceLock) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = extra.accent)
                Text(if (isSetup) "Configurar bóveda" else "Desbloquear bóveda")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (isSetup) "Crea un PIN (mín. 4 dígitos) para ocultar imágenes sensibles fuera de la galería principal."
                    else "Introduce tu PIN para ver las imágenes privadas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.all(Char::isDigit)) pin = it.take(8) },
                    label = { Text("PIN numérico") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (isSetup && canUseDeviceLock) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowDeviceLock, onCheckedChange = { allowDeviceLock = it })
                        Text("Permitir huella / bloqueo del teléfono", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!isSetup && canUseDeviceLock) {
                    OutlinedButton(
                        onClick = {
                            onRequestDeviceUnlock()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Usar huella / bloqueo")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = pin.length >= 4,
                onClick = {
                    onConfirmPin(pin, allowDeviceLock)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
            ) { Text(if (isSetup) "Guardar PIN" else "Entrar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun StoryboardDialog(
    onDismiss: () -> Unit,
    onLaunch: (story: String, styleSuffix: String, keepSameSeed: Boolean) -> Unit,
) {
    val extra = LocalChatColors.current
    var story by remember { mutableStateOf("") }
    var style by remember { mutableStateOf("cinematic illustration, consistent lighting, masterpiece") }
    var keepSeed by remember { mutableStateOf(true) }
    val previewScenes = remember(story, style) { ImageGalleryTools.splitStoryIntoScenes(story, style) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Historias → Storyboard") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Pega un texto corto; cada frase se convertirá en una escena en cola y al final se creará una hoja resumen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )
                OutlinedTextField(
                    value = story,
                    onValueChange = { story = it },
                    label = { Text("Historia (máx. 6 escenas)") },
                    placeholder = { Text("Ej: A traveler arrives at a misty harbor. Lanterns glow along the wooden pier. A ship sails into the moonlit fog.") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = style,
                    onValueChange = { style = it },
                    label = { Text("Estilo común") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = keepSeed, onCheckedChange = { keepSeed = it })
                    Text("Misma semilla para consistencia visual", style = MaterialTheme.typography.bodySmall)
                }
                if (previewScenes.isNotEmpty()) {
                    Text(
                        "${previewScenes.size} ${if (previewScenes.size == 1) "escena detectada" else "escenas detectadas"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = extra.accent,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = previewScenes.isNotEmpty(),
                onClick = {
                    onLaunch(story, style, keepSeed)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
            ) { Text("Crear (${previewScenes.size})") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun StudyCardDialog(
    onDismiss: () -> Unit,
    onApply: (topic: String, detail: String) -> Unit,
) {
    val extra = LocalChatColors.current
    var topic by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ficha visual de estudio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Crea un prompt limpio de ilustración educativa para estudiar temas de forma visual.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it.take(120) },
                    label = { Text("Tema (EN/ES)") },
                    placeholder = { Text("Ej: mitochondria cell structure") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = detail,
                    onValueChange = { detail = it.take(120) },
                    label = { Text("Detalle clave (opcional)") },
                    placeholder = { Text("Ej: inner membrane folds, ATP energy") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = topic.isNotBlank(),
                onClick = {
                    onApply(topic, detail)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
            ) { Text("Usar prompt") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun GalleryToolsDialog(
    studio: ImageStudioState,
    onDismiss: () -> Unit,
    onToggleStripMetadata: (Boolean) -> Unit,
    onCompressToWebP: () -> Unit,
) {
    val extra = LocalChatColors.current
    val pngCount = remember(studio.gallery) { studio.gallery.count { it.file.extension.equals("png", true) } }
    val totalMb = remember(studio.gallery) { studio.gallery.sumOf { it.file.length() } / (1024f * 1024f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Herramientas de galería") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extra.accentSoft,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Espacio actual: ${"%.1f".format(totalMb)} MB · $pngCount PNG convertibles a WebP.",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = extra.accent,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Quitar metadatos al compartir", style = MaterialTheme.typography.bodyMedium)
                        Text("Oculta prompt, semilla y ajustes al enviar PNGs fuera de la app.", style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
                    }
                    Switch(checked = studio.stripMetadataOnShare, onCheckedChange = onToggleStripMetadata)
                }
                Button(
                    enabled = pngCount > 0,
                    onClick = {
                        onCompressToWebP()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Compress, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Comprimir PNG → WebP ($pngCount)")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
