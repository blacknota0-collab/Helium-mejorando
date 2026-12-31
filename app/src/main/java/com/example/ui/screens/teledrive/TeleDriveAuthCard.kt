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
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.data.teledrive.TdAuthState
import com.example.data.teledrive.TdLibStatusSnapshot
import com.example.data.teledrive.TeleDriveFolderEntity
import com.example.ui.theme.LocalChatColors

@Composable
internal fun TeleDriveAuthCard(
    tdStatus: TdLibStatusSnapshot,
    folders: List<TeleDriveFolderEntity>,
    hasCredentials: Boolean,
    dbKeyFingerprint: String,
    actionFeedback: String?,
    onStartTdLib: () -> Unit,
    onSubmitPhone: (String) -> Unit,
    onSubmitCode: (String) -> Unit,
    onSubmitPassword: (String) -> Unit,
    onRefreshFolders: () -> Unit,
    onSelectFolder: (TeleDriveFolderEntity) -> Unit,
    onStartUploadQueue: () -> Unit,
    onLogOut: () -> Unit,
) {
    val extra = LocalChatColors.current
    var phoneInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extra.border),
        modifier = Modifier.fillMaxWidth().testTag("teledrive_auth_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Security,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Sesión Telegram · ${tdStatus.authState.label}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            val helperText = tdStatus.statusMessage.ifBlank {
                when (tdStatus.authState) {
                    TdAuthState.NO_BINARY ->
                        "En esta vista previa aún no se empaqueta tdlib-arm64.aar. Al compilar en GitHub Actions, tu workflow lo descarga y verifica con SHA-256 automáticamente."
                    TdAuthState.NEEDS_CREDENTIALS ->
                        "Ve a la pestaña Ajustes y guarda tu api_id y api_hash personales."
                    TdAuthState.IDLE ->
                        "Motor TDLib detectado. Pulsa Conectar para abrir tu sesión cifrada."
                    else -> ""
                }
            }
            if (helperText.isNotBlank()) {
                Text(
                    helperText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (dbKeyFingerprint.isNotBlank()) {
                Text(
                    "Bóveda Keystore activa · clave BD cifrada (••••$dbKeyFingerprint)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            when (tdStatus.authState) {
                TdAuthState.IDLE, TdAuthState.ERROR, TdAuthState.NEEDS_CREDENTIALS -> {
                    Button(
                        onClick = onStartTdLib,
                        enabled = hasCredentials,
                        modifier = Modifier.fillMaxWidth().testTag("teledrive_connect_button"),
                    ) {
                        Icon(Icons.Outlined.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Conectar Telegram")
                    }
                }

                TdAuthState.WAIT_PHONE -> {
                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = it.filter { ch -> ch.isDigit() || ch == '+' }.take(18) },
                        label = { Text("Número con código de país") },
                        placeholder = { Text("+34600111222") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("teledrive_phone_input"),
                    )
                    Button(
                        onClick = {
                            onSubmitPhone(phoneInput)
                            phoneInput = ""
                        },
                        enabled = phoneInput.startsWith("+") && phoneInput.length >= 8,
                        modifier = Modifier.fillMaxWidth().testTag("teledrive_send_phone_button"),
                    ) {
                        Text("Enviar código")
                    }
                }

                TdAuthState.WAIT_CODE -> {
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it.filter(Char::isDigit).take(8) },
                        label = { Text("Código recibido en Telegram") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("teledrive_code_input"),
                    )
                    Button(
                        onClick = {
                            onSubmitCode(codeInput)
                            codeInput = ""
                        },
                        enabled = codeInput.length >= 4,
                        modifier = Modifier.fillMaxWidth().testTag("teledrive_send_code_button"),
                    ) {
                        Text("Verificar código")
                    }
                }

                TdAuthState.WAIT_PASSWORD -> {
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Contraseña en 2 pasos (2FA)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("teledrive_2fa_input"),
                    )
                    Button(
                        onClick = {
                            val pw = passwordInput
                            passwordInput = ""
                            onSubmitPassword(pw)
                        },
                        enabled = passwordInput.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().testTag("teledrive_send_2fa_button"),
                    ) {
                        Text("Confirmar clave 2FA")
                    }
                }

                TdAuthState.READY -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onRefreshFolders,
                            modifier = Modifier.weight(1f).testTag("teledrive_load_folders_button"),
                        ) {
                            Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cargar canales")
                        }
                        OutlinedButton(
                            onClick = onLogOut,
                            modifier = Modifier.testTag("teledrive_logout_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = "Cerrar sesión", modifier = Modifier.size(16.dp))
                        }
                    }

                    val selectableFolders = folders
                        .filter { it.chatId != 777000L }
                        .sortedWith(
                            compareByDescending<TeleDriveFolderEntity> { it.title == "Mensajes guardados" }
                                .thenBy { it.title.lowercase() },
                        )
                    if (selectableFolders.isNotEmpty()) {
                        Text(
                            "Elige tu canal privado destino:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            selectableFolders.take(30).forEach { folder ->
                                FilterChip(
                                    selected = tdStatus.selectedFolderChatId == folder.chatId,
                                    onClick = { onSelectFolder(folder) },
                                    label = { Text(folder.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("teledrive_folder_${folder.chatId}"),
                                )
                            }
                        }
                    } else {
                        Text(
                            "Pulsa «Cargar canales» para listar «Mensajes guardados» y tus canales privados.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Button(
                        onClick = onStartUploadQueue,
                        enabled = tdStatus.selectedFolderChatId != 0L,
                        modifier = Modifier.fillMaxWidth().testTag("teledrive_start_upload_button"),
                    ) {
                        Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (tdStatus.selectedFolderTitle.isNotBlank()) {
                                val pathSuffix = tdStatus.selectedVirtualFolderPath
                                    .takeIf { it.isNotBlank() }?.let { " / $it" }.orEmpty()
                                "Subir cola a ${tdStatus.selectedFolderTitle}$pathSuffix"
                            } else {
                                "Selecciona un canal destino"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                else -> Unit
            }

            if (!actionFeedback.isNullOrBlank() && actionFeedback != helperText) {
                Text(
                    actionFeedback,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
