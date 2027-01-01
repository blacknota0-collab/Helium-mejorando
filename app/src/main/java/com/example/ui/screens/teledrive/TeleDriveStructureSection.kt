package com.example.ui.screens.teledrive

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.teledrive.TdLibStatusSnapshot
import com.example.data.teledrive.TeleDrivePaths
import com.example.data.teledrive.TeleDriveVirtualFolderEntity
import com.example.ui.theme.LocalChatColors

@Composable
internal fun TeleDriveStructureSection(
    tdStatus: TdLibStatusSnapshot,
    virtualFolders: List<TeleDriveVirtualFolderEntity>,
    isProvisioning: Boolean,
    structureFeedback: String?,
    onSelectVirtualPath: (String) -> Unit,
    onCreateChannel: (String) -> Unit,
    onCreateVirtualFolder: (String) -> Unit,
    onDeleteVirtualFolder: (TeleDriveVirtualFolderEntity) -> Unit,
    onCreateStarterStructure: () -> Unit,
) {
    val extra = LocalChatColors.current
    var showChannelDialog by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var showStarterDialog by remember { mutableStateOf(false) }
    var channelNameInput by remember { mutableStateOf("") }
    var folderNameInput by remember { mutableStateOf("") }

    val activePath = TeleDrivePaths.normalizePath(tdStatus.selectedVirtualFolderPath)
    val pathSegments = remember(activePath) {
        if (activePath.isEmpty()) emptyList() else activePath.split('/')
    }
    val childFolders = remember(virtualFolders, activePath) {
        virtualFolders.filter { folder ->
            val parentPath = folder.fullPath.substringBeforeLast('/', missingDelimiterValue = "")
            parentPath == activePath
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extra.border),
        modifier = Modifier.fillMaxWidth().testTag("teledrive_structure_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Canales, carpetas y subcarpetas",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { showChannelDialog = true },
                    enabled = !isProvisioning,
                    modifier = Modifier.weight(1f).testTag("teledrive_new_channel_button"),
                ) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Canal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = { showFolderDialog = true },
                    enabled = !isProvisioning && tdStatus.selectedFolderChatId != 0L,
                    modifier = Modifier.weight(1f).testTag("teledrive_new_folder_button"),
                ) {
                    Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (activePath.isEmpty()) "Carpeta" else "Subcarpeta",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            OutlinedButton(
                onClick = { showStarterDialog = true },
                enabled = !isProvisioning,
                modifier = Modifier.fillMaxWidth().testTag("teledrive_starter_structure_button"),
            ) {
                if (isProvisioning) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Outlined.AutoAwesomeMosaic, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (isProvisioning) "Creando estructura segura…" else "Crear estructura base (4 canales)",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (tdStatus.selectedFolderChatId != 0L) {
                // Breadcrumb path bar
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = activePath.isEmpty(),
                        onClick = { onSelectVirtualPath("") },
                        label = {
                            Text(
                                tdStatus.selectedFolderTitle.ifBlank { "Raíz" },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier.testTag("teledrive_breadcrumb_root"),
                    )
                    pathSegments.forEachIndexed { index, seg ->
                        val pathUpTo = pathSegments.take(index + 1).joinToString("/")
                        FilterChip(
                            selected = index == pathSegments.lastIndex,
                            onClick = { onSelectVirtualPath(pathUpTo) },
                            label = { Text(seg, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("teledrive_breadcrumb_$index"),
                        )
                    }
                }

                if (childFolders.isEmpty()) {
                    Text(
                        if (activePath.isEmpty()) {
                            "Sin carpetas aún en este canal. Pulsa «Carpeta» para organizar tus archivos sin enviar solicitudes extra a Telegram."
                        } else {
                            "Subiendo aquí: $activePath. Pulsa «Subcarpeta» para anidar otro nivel."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        childFolders.forEach { folder ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onSelectVirtualPath(folder.fullPath) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Outlined.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        folder.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    IconButton(
                                        onClick = { onDeleteVirtualFolder(folder) },
                                        modifier = Modifier.testTag("teledrive_delete_vfolder_${folder.id}"),
                                    ) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = "Eliminar carpeta ${folder.name}",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!structureFeedback.isNullOrBlank()) {
                Text(
                    structureFeedback,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    if (showChannelDialog) {
        AlertDialog(
            onDismissRequest = { showChannelDialog = false },
            title = { Text("Crear canal privado") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Se creará un canal privado real en tu cuenta de Telegram (sin usuario público). Solo tú podrás verlo.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = channelNameInput,
                        onValueChange = { channelNameInput = it.take(64) },
                        label = { Text("Nombre del canal") },
                        placeholder = { Text("TD · Documentos") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("teledrive_channel_name_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = channelNameInput
                        channelNameInput = ""
                        showChannelDialog = false
                        onCreateChannel(name)
                    },
                    enabled = TeleDrivePaths.sanitizeChannelTitle(channelNameInput).length >= 2,
                    modifier = Modifier.testTag("teledrive_confirm_channel_button"),
                ) {
                    Text("Crear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showChannelDialog = false }) { Text("Cancelar") }
            },
        )
    }

    if (showFolderDialog) {
        val levelLabel = if (activePath.isEmpty()) "carpeta" else "subcarpeta dentro de «$activePath»"
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            title = { Text(if (activePath.isEmpty()) "Nueva carpeta" else "Nueva subcarpeta") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Se crea al instante en el dispositivo (0 solicitudes a Telegram). Al subir archivos se etiquetan con [TD:ruta] para encontrarlos fácil.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = folderNameInput,
                        onValueChange = { folderNameInput = it.take(48) },
                        label = { Text("Nombre de la $levelLabel") },
                        placeholder = { Text(if (activePath.isEmpty()) "Facturas" else "2026") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("teledrive_folder_name_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = folderNameInput
                        folderNameInput = ""
                        showFolderDialog = false
                        onCreateVirtualFolder(name)
                    },
                    enabled = TeleDrivePaths.sanitizeSegment(folderNameInput).isNotEmpty(),
                    modifier = Modifier.testTag("teledrive_confirm_folder_button"),
                ) {
                    Text("Crear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFolderDialog = false }) { Text("Cancelar") }
            },
        )
    }

    if (showStarterDialog) {
        AlertDialog(
            onDismissRequest = { showStarterDialog = false },
            title = { Text("Crear estructura base") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Se crearán estos canales privados (si aún no existen) con una pausa de 6.5 s entre cada uno para evitar límites de Telegram, más sus subcarpetas locales:",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TeleDrivePaths.starterPresets.forEach { preset ->
                        Text(
                            "• ${preset.title} (${preset.subfolders.joinToString(", ")})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showStarterDialog = false
                        onCreateStarterStructure()
                    },
                    modifier = Modifier.testTag("teledrive_confirm_starter_button"),
                ) {
                    Text("Crear ahora")
                }
            },
            dismissButton = {
                TextButton(onClick = { showStarterDialog = false }) { Text("Cancelar") }
            },
        )
    }
}
