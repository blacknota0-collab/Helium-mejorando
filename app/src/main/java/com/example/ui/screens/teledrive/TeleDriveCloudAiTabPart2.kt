package com.example.ui.screens.teledrive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.cloud.CloudAiProvider

@Composable
internal fun ProviderKeyDialog(
    provider: CloudAiProvider,
    currentModel: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var apiKeyInput by remember { mutableStateOf("") }
    var modelInput by remember { mutableStateOf(currentModel) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(provider.displayName) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Se guarda cifrada en Android Keystore (AES-256-GCM) y nunca sale de tu dispositivo salvo hacia ${provider.allowedHost}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = {
                        apiKeyInput = it
                        errorText = null
                    },
                    label = { Text("Clave API (solo si deseas guardarla/cambiarla)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("teledrive_key_dialog_input"),
                )
                OutlinedTextField(
                    value = modelInput,
                    onValueChange = {
                        modelInput = it
                        errorText = null
                    },
                    label = { Text("Modelo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("teledrive_model_dialog_input"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Sugeridos:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    provider.suggestedModels.forEach { suggested ->
                        FilterChip(
                            selected = modelInput.trim() == suggested,
                            onClick = { modelInput = suggested },
                            label = { Text(suggested, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
                if (errorText != null) {
                    Text(
                        errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(2.dp))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val keyClean = apiKeyInput.trim()
                    val modelClean = modelInput.trim()
                    if (modelClean.isEmpty() || modelClean.any { it.isWhitespace() }) {
                        errorText = "El nombre del modelo no es válido."
                        return@TextButton
                    }
                    if (keyClean.isNotEmpty() && (keyClean.length < 10 || keyClean.any { it.isWhitespace() })) {
                        errorText = "La clave API no parece válida."
                        return@TextButton
                    }
                    onSave(keyClean, modelClean)
                },
                modifier = Modifier.testTag("teledrive_key_dialog_save"),
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
