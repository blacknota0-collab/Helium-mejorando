package com.example.ui.screens.teledrive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.cloud.CloudAiProvider
import com.example.data.ai.cloud.ProviderCooldownState
import com.example.data.teledrive.TeleDriveVaultSnapshot
import com.example.ui.theme.LocalChatColors

@Composable
internal fun TeleDriveCloudAiTab(
    vault: TeleDriveVaultSnapshot,
    cooldowns: Map<CloudAiProvider, ProviderCooldownState>,
    testingProvider: CloudAiProvider?,
    testFeedback: String?,
    routerRunning: Boolean,
    routerAnswer: String?,
    routerEngineLabel: String?,
    routerAttempts: List<String>,
    hasLocalModel: Boolean,
    onSaveKey: (CloudAiProvider, String, String) -> Unit,
    onRemoveKey: (CloudAiProvider) -> Unit,
    onToggleEnabled: (CloudAiProvider, Boolean) -> Unit,
    onPingProvider: (CloudAiProvider) -> Unit,
    onClearCooldown: (CloudAiProvider) -> Unit,
    onRunFallbackPrompt: (String) -> Unit,
) {
    val extra = LocalChatColors.current
    var editingProvider by remember { mutableStateOf<CloudAiProvider?>(null) }
    var quickPrompt by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Hybrid Fallback Router live tester
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extra.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Enrutador híbrido con respaldo automático",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (hasLocalModel) {
                        "Orden: proveedores activos con clave → si hay límite 429 o sin red, salta solo al siguiente y luego a tu IA local."
                    } else {
                        "Orden: proveedores activos con clave → si hay límite 429 o sin red, salta automáticamente al siguiente."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = quickPrompt,
                    onValueChange = { quickPrompt = it },
                    label = { Text("Probar consulta en la cadena") },
                    placeholder = { Text("Ej. Resume qué es un límite 429 en 1 frase") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("teledrive_router_prompt_input"),
                )
                Button(
                    onClick = { onRunFallbackPrompt(quickPrompt) },
                    enabled = !routerRunning && quickPrompt.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("teledrive_router_send_button"),
                ) {
                    if (routerRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Consultando cadena…")
                    } else {
                        Icon(Icons.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Probar respaldo automático")
                    }
                }
                if (!routerAnswer.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "Respondido por: ${routerEngineLabel.orEmpty()}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(routerAnswer, style = MaterialTheme.typography.bodyMedium)
                            if (routerAttempts.isNotEmpty()) {
                                Text(
                                    "Saltos previos: ${routerAttempts.joinToString(" · ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (!testFeedback.isNullOrBlank()) {
                    Text(
                        testFeedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Provider cards (8 official pinned endpoints)
        for (provider in vault.providerOrder) {
            val hasKey = provider in vault.configuredProviders
            val isEnabled = vault.providerEnabled[provider] ?: true
            val model = vault.providerModels[provider] ?: provider.defaultModel
            val preview = vault.providerKeyPreviews[provider].orEmpty()
            val cd = cooldowns[provider]
            val cooldownSec = cd?.blockedRemainingSec ?: 0L

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extra.border),
                modifier = Modifier.fillMaxWidth().testTag("teledrive_provider_${provider.id}"),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                provider.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                provider.note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { onToggleEnabled(provider, it) },
                            modifier = Modifier.testTag("teledrive_toggle_${provider.id}"),
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (cooldownSec > 0L) {
                                Icons.Outlined.Schedule
                            } else if (hasKey) {
                                Icons.Outlined.CheckCircle
                            } else {
                                Icons.Outlined.Key
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (cooldownSec > 0L) {
                                MaterialTheme.colorScheme.error
                            } else if (hasKey) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            text = when {
                                cooldownSec > 0L -> "Pausa ${cooldownSec}s · $model"
                                hasKey -> "Clave $preview · $model"
                                else -> "Sin clave · $model"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (cooldownSec > 0L) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (!cd?.lastError.isNullOrBlank()) {
                        Text(
                            cd!!.lastError,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = { editingProvider = provider },
                            modifier = Modifier.testTag("teledrive_edit_${provider.id}"),
                        ) {
                            Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (hasKey) "Editar" else "Añadir clave")
                        }
                        if (hasKey) {
                            OutlinedButton(
                                onClick = { onPingProvider(provider) },
                                enabled = testingProvider == null,
                                modifier = Modifier.testTag("teledrive_ping_${provider.id}"),
                            ) {
                                if (testingProvider == provider) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Outlined.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("Probar")
                            }
                            if (cooldownSec > 0L) {
                                IconButton(
                                    onClick = { onClearCooldown(provider) },
                                    modifier = Modifier.testTag("teledrive_reset_cd_${provider.id}"),
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = "Quitar pausa")
                                }
                            }
                            IconButton(
                                onClick = { onRemoveKey(provider) },
                                modifier = Modifier.testTag("teledrive_delete_${provider.id}"),
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar clave")
                            }
                        }
                    }
                }
            }
        }
    }

    editingProvider?.let { target ->
        ProviderKeyDialog(
            provider = target,
            currentModel = vault.providerModels[target] ?: target.defaultModel,
            onDismiss = { editingProvider = null },
            onSave = { newKey, newModel ->
                onSaveKey(target, newKey, newModel)
                editingProvider = null
            },
        )
    }
}

@Composable
private fun ProviderKeyDialog(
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
