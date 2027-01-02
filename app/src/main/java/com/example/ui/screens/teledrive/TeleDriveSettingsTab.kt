package com.example.ui.screens.teledrive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.security.AppSecurityGuard
import com.example.data.teledrive.TeleDriveBucket
import com.example.data.teledrive.TeleDriveValidators
import com.example.data.teledrive.TeleDriveVaultSnapshot
import com.example.data.util.DeviceCapabilityHelper
import com.example.ui.theme.LocalChatColors

@Composable
internal fun TeleDriveSettingsTab(
    vault: TeleDriveVaultSnapshot,
    biometricAvailable: Boolean,
    feedback: String?,
    onSaveTelegramCredentials: (Int, String) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleScreenShield: (Boolean) -> Unit,
    onRotateDbKey: () -> Unit,
    onClearAllSecrets: () -> Unit,
) {
    val context = LocalContext.current
    val extra = LocalChatColors.current
    val secReport = remember(context) { AppSecurityGuard.inspectEnvironment(context) }
    val hwProfile = remember(context) { DeviceCapabilityHelper.inspect(context) }
    var apiIdInput by remember { mutableStateOf("") }
    var apiHashInput by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Telegram API credentials card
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Credenciales personales de Telegram",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    if (vault.hasTelegramApiId && vault.hasTelegramApiHash) {
                        "Guardadas cifradas en Keystore: api_id ${vault.apiIdMasked} · api_hash ${vault.apiHashMasked}"
                    } else {
                        "Obtén tu api_id y api_hash en my.telegram.org. Nunca se suben a GitHub ni se guardan en texto plano."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = apiIdInput,
                    onValueChange = {
                        apiIdInput = it.filter(Char::isDigit).take(10)
                        validationError = null
                    },
                    label = { Text("api_id (número)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("teledrive_api_id_input"),
                )
                OutlinedTextField(
                    value = apiHashInput,
                    onValueChange = {
                        apiHashInput = it.trim().take(32)
                        validationError = null
                    },
                    label = { Text("api_hash (32 caracteres hex)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().testTag("teledrive_api_hash_input"),
                )
                if (validationError != null) {
                    Text(
                        validationError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (!feedback.isNullOrBlank()) {
                    Text(
                        feedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Button(
                    onClick = {
                        val parsedId = TeleDriveValidators.parseApiId(apiIdInput)
                        if (parsedId == null) {
                            validationError = "Ingresa un api_id numérico válido."
                            return@Button
                        }
                        if (!TeleDriveValidators.isValidApiHash(apiHashInput)) {
                            validationError = "El api_hash debe tener exactamente 32 caracteres hexadecimales."
                            return@Button
                        }
                        onSaveTelegramCredentials(parsedId, apiHashInput)
                        apiIdInput = ""
                        apiHashInput = ""
                    },
                    modifier = Modifier.fillMaxWidth().testTag("teledrive_save_tg_creds_button"),
                ) {
                    Text("Guardar cifrado en bóveda")
                }
            }
        }

        // Security & TDLib DB key card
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                "Bloqueo biométrico",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                if (biometricAvailable) {
                                    "Pide huella o PIN al abrir TeleDrive"
                                } else {
                                    "Configura un bloqueo de pantalla en tu móvil para activarlo"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = vault.biometricLockEnabled,
                        enabled = biometricAvailable || vault.biometricLockEnabled,
                        onCheckedChange = onToggleBiometric,
                        modifier = Modifier.testTag("teledrive_biometric_switch"),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Screenshot, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                "Blindaje de pantalla (anti-capturas)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "Bloquea capturas y vista previa en Recientes dentro de TeleDrive",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = vault.screenShieldEnabled,
                        onCheckedChange = onToggleScreenShield,
                        modifier = Modifier.testTag("teledrive_screen_shield_switch"),
                    )
                }

                val wifiOnly = androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(com.example.data.teledrive.TeleDriveDrivePrefs.isWifiOnly(context))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Subir solo con Wi-Fi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "La cola no gasta datos móviles",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = wifiOnly.value,
                        onCheckedChange = {
                            wifiOnly.value = it
                            com.example.data.teledrive.TeleDriveDrivePrefs.setWifiOnly(context, it)
                        },
                    )
                }

                Text(
                    if (vault.hasTdLibDbKey) {
                        "Clave de cifrado local TDLib (AES-256, 32 bytes): lista (••••${vault.tdLibDbKeyFingerprint})"
                    } else {
                        "Clave de cifrado local TDLib: se genera automáticamente al guardar credenciales."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onRotateDbKey,
                    modifier = Modifier.fillMaxWidth().testTag("teledrive_rotate_db_key_button"),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Generar nueva clave BD TDLib")
                }
            }
        }

        // Native Android & device security posture card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extra.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Memory, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Hardware nativo y verificación",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    hwProfile.summaryLine,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "RAM libre: ${hwProfile.availableRamMb} MB · Caché visual máx.: ${hwProfile.coilMemoryBudgetMb} MB · Estado térmico: ${hwProfile.thermalStatusLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (secReport.hasStrongBoxHardware) {
                        "Bóveda: chip StrongBox (Knox Vault) activo"
                    } else {
                        "Bóveda: Android Keystore protegido por TEE"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Firma APK (SHA-256): ${secReport.signingCertSha256Short}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Anti-ban limits overview card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extra.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Límites activos anti-baneo (Telegram)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                for (bucket in TeleDriveBucket.entries) {
                    Text(
                        "• ${bucket.label}: máx. ${bucket.maxPerMinute}/min · pausa mín. ${bucket.minSpacingMs} ms · ${bucket.maxConcurrent} simultáneas",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "Ante FLOOD_WAIT_X: espera automática X×1.25 + variación aleatoria (2–8 s). Con 3 avisos en 10 min, pausa global preventiva.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        OutlinedButton(
            onClick = { confirmClear = true },
            modifier = Modifier.fillMaxWidth().testTag("teledrive_wipe_vault_button"),
        ) {
            Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Borrar todas las claves de la bóveda")
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("¿Vaciar bóveda cifrada?") },
            text = {
                Text("Se eliminarán del dispositivo tu api_id, api_hash, clave local TDLib y todas las claves de proveedores IA. Tendrás que ingresarlas de nuevo.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClearAllSecrets()
                    },
                    modifier = Modifier.testTag("teledrive_confirm_wipe_button"),
                ) {
                    Text("Borrar todo")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancelar") }
            },
        )
    }
}
