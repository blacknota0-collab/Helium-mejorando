package com.example.ui.screens.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shortcut
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.files.FileManagerEngine
import com.example.data.files.FmSortField
import com.example.data.files.ManagedEntry
import com.example.data.teledrive.TeleDriveValidators
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FileItemOverflowMenu(
    expanded: Boolean,
    entry: ManagedEntry,
    isBookmarked: Boolean,
    isVirtualRoot: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onDownloadCloud: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onRename: () -> Unit,
    onToggleEncrypt: () -> Unit,
    onCompressZip: () -> Unit,
    onExtractZip: () -> Unit,
    onSaveToGallery: () -> Unit,
    onSaveToDownloads: () -> Unit,
    onUploadToTeleDrive: () -> Unit,
    onShare: () -> Unit,
    onCopyPath: () -> Unit,
    onToggleBookmark: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit,
) {
    val isLocalFile = !entry.isDirectory && !entry.isCloud && entry.safUri == null
    val isLocalWritable = !entry.isCloud && entry.safUri == null && !isVirtualRoot
    val isMedia = entry.mimeType.startsWith("image/", true) || entry.mimeType.startsWith("video/", true)
    val isZip = !entry.isDirectory && entry.name.endsWith(".zip", ignoreCase = true)

    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (entry.isCloud && !entry.isDownloaded) {
            DropdownMenuItem(
                text = { Text("Descargar ahora") },
                leadingIcon = { Icon(Icons.Outlined.CloudDownload, contentDescription = null) },
                onClick = { onDismiss(); onDownloadCloud() },
            )
        } else {
            DropdownMenuItem(
                text = { Text(if (entry.isDirectory) "Abrir" else "Abrir con") },
                leadingIcon = { Icon(Icons.Outlined.OpenInNew, contentDescription = null) },
                onClick = { onDismiss(); onOpen() },
            )
        }

        if (isLocalWritable) {
            DropdownMenuItem(
                text = { Text("Cortar") },
                leadingIcon = { Icon(Icons.Outlined.ContentCut, contentDescription = null) },
                onClick = { onDismiss(); onCut() },
            )
            DropdownMenuItem(
                text = { Text("Copiar") },
                leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                onClick = { onDismiss(); onCopy() },
            )
            DropdownMenuItem(
                text = { Text("Renombrar") },
                leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null) },
                onClick = { onDismiss(); onRename() },
            )
        }

        if (isLocalFile) {
            DropdownMenuItem(
                text = { Text(if (entry.isEncrypted) "Descifrar" else "Cifrar") },
                leadingIcon = {
                    Icon(
                        imageVector = if (entry.isEncrypted) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                        contentDescription = null,
                    )
                },
                onClick = { onDismiss(); onToggleEncrypt() },
            )
        }

        if (isLocalWritable) {
            DropdownMenuItem(
                text = { Text("Comprimir") },
                leadingIcon = { Icon(Icons.Outlined.FolderZip, contentDescription = null) },
                onClick = { onDismiss(); onCompressZip() },
            )
        }

        if (isZip && isLocalFile) {
            DropdownMenuItem(
                text = { Text("Extraer ZIP aquí") },
                leadingIcon = { Icon(Icons.Outlined.Unarchive, contentDescription = null) },
                onClick = { onDismiss(); onExtractZip() },
            )
        }

        if (!entry.isDirectory && entry.isDownloaded && entry.path.isNotBlank()) {
            if (isMedia) {
                DropdownMenuItem(
                    text = { Text("Guardar en la galería") },
                    leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                    onClick = { onDismiss(); onSaveToGallery() },
                )
            }
            DropdownMenuItem(
                text = { Text("Guardar en Descargas") },
                leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                onClick = { onDismiss(); onSaveToDownloads() },
            )
            DropdownMenuItem(
                text = { Text("Compartir") },
                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                onClick = { onDismiss(); onShare() },
            )
        }

        if (isLocalFile && !entry.isEncrypted) {
            DropdownMenuItem(
                text = { Text("Subir a TeleDrive") },
                leadingIcon = { Icon(Icons.Outlined.CloudUpload, contentDescription = null) },
                onClick = { onDismiss(); onUploadToTeleDrive() },
            )
        }

        DropdownMenuItem(
            text = { Text("Copiar ruta") },
            leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
            onClick = { onDismiss(); onCopyPath() },
        )

        DropdownMenuItem(
            text = { Text(if (isBookmarked) "Quitar de favoritos" else "Añadir a favoritos") },
            leadingIcon = {
                Icon(
                    imageVector = if (isBookmarked) Icons.Outlined.BookmarkRemove else Icons.Outlined.BookmarkAdd,
                    contentDescription = null,
                )
            },
            onClick = { onDismiss(); onToggleBookmark() },
        )

        DropdownMenuItem(
            text = { Text("Propiedades") },
            leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
            onClick = { onDismiss(); onProperties() },
        )

        if (!entry.isCloud && !isVirtualRoot) {
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = { onDismiss(); onDelete() },
            )
        }
    }
}

@Composable
fun FmTopOverflowMenu(
    expanded: Boolean,
    canGoUp: Boolean,
    showHidden: Boolean,
    isCurrentBookmarked: Boolean,
    onDismiss: () -> Unit,
    onGoUp: () -> Unit,
    onGoTo: () -> Unit,
    onRefresh: () -> Unit,
    onSelectAll: () -> Unit,
    onToggleShowHidden: () -> Unit,
    onShareCurrent: () -> Unit,
    onToggleBookmarkCurrent: () -> Unit,
    onCreateShortcut: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Subir") },
            enabled = canGoUp,
            leadingIcon = { Icon(Icons.Outlined.ArrowUpward, contentDescription = null) },
            onClick = { onDismiss(); onGoUp() },
        )
        DropdownMenuItem(
            text = { Text("Ir a…") },
            leadingIcon = { Icon(Icons.Outlined.Navigation, contentDescription = null) },
            onClick = { onDismiss(); onGoTo() },
        )
        DropdownMenuItem(
            text = { Text("Actualizar") },
            leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
            onClick = { onDismiss(); onRefresh() },
        )
        DropdownMenuItem(
            text = { Text("Seleccionar todo") },
            leadingIcon = { Icon(Icons.Outlined.SelectAll, contentDescription = null) },
            onClick = { onDismiss(); onSelectAll() },
        )
        DropdownMenuItem(
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Mostrar archivos ocultos")
                    Checkbox(checked = showHidden, onCheckedChange = null)
                }
            },
            leadingIcon = { Icon(Icons.Outlined.Visibility, contentDescription = null) },
            onClick = { onDismiss(); onToggleShowHidden() },
        )
        DropdownMenuItem(
            text = { Text("Compartir") },
            leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
            onClick = { onDismiss(); onShareCurrent() },
        )
        DropdownMenuItem(
            text = { Text(if (isCurrentBookmarked) "Quitar de favoritos" else "Añadir a favoritos") },
            leadingIcon = {
                Icon(
                    imageVector = if (isCurrentBookmarked) Icons.Outlined.BookmarkRemove else Icons.Outlined.BookmarkAdd,
                    contentDescription = null,
                )
            },
            onClick = { onDismiss(); onToggleBookmarkCurrent() },
        )
        DropdownMenuItem(
            text = { Text("Crear acceso directo") },
            leadingIcon = { Icon(Icons.Outlined.Shortcut, contentDescription = null) },
            onClick = { onDismiss(); onCreateShortcut() },
        )
    }
}

@Composable
fun FmSortMenu(
    expanded: Boolean,
    sortField: FmSortField,
    sortAscending: Boolean,
    isGrid: Boolean,
    onDismiss: () -> Unit,
    onPickSort: (FmSortField) -> Unit,
    onToggleAscending: () -> Unit,
    onToggleGrid: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        FmSortField.entries.forEach { field ->
            DropdownMenuItem(
                text = { Text(field.label) },
                leadingIcon = {
                    RadioButton(selected = field == sortField, onClick = null)
                },
                onClick = {
                    if (field == sortField) onToggleAscending() else onPickSort(field)
                    onDismiss()
                },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(if (sortAscending) "Orden: Ascendente ↑" else "Orden: Descendente ↓") },
            onClick = { onToggleAscending(); onDismiss() },
        )
        DropdownMenuItem(
            text = { Text(if (isGrid) "Vista de lista" else "Vista de cuadrícula") },
            leadingIcon = {
                Icon(
                    imageVector = if (isGrid) Icons.Outlined.ViewList else Icons.Outlined.GridView,
                    contentDescription = null,
                )
            },
            onClick = { onToggleGrid(); onDismiss() },
        )
    }
}

@Composable
fun FmTextInputDialog(
    title: String,
    label: String,
    initialValue: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                enabled = text.trim().isNotEmpty(),
                onClick = { onConfirm(text.trim()) },
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
fun FmDeleteConfirmDialog(
    count: Int,
    sampleName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "¿Eliminar «$sampleName»?" else "¿Eliminar $count elementos?") },
        text = {
            Text(
                text = "Esta acción elimina los elementos seleccionados de forma permanente.",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                onClick = onConfirm,
            ) {
                Text("Eliminar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
fun FmPropertiesDialog(
    entry: ManagedEntry,
    onDismiss: () -> Unit,
) {
    var sha256 by remember(entry.path) { mutableStateOf<String?>(null) }
    LaunchedEffect(entry.path) {
        if (!entry.isDirectory && !entry.isCloud && entry.safUri == null && entry.path.isNotBlank()) {
            sha256 = FileManagerEngine.computeSha256(File(entry.path))
        }
    }
    val fmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Propiedades") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PropRow("Nombre", entry.name)
                PropRow("Tipo", if (entry.isDirectory) "Carpeta" else entry.mimeType)
                PropRow(
                    "Tamaño",
                    if (entry.isDirectory) "${entry.childCount} elemento(s)" else TeleDriveValidators.formatBytes(entry.sizeBytes),
                )
                if (entry.dateMs > 0L) {
                    PropRow("Modificado", fmt.format(Date(entry.dateMs)))
                }
                if (entry.originLabel.isNotBlank()) {
                    PropRow("Origen", entry.originLabel)
                }
                if (entry.isEncrypted) {
                    PropRow("Seguridad", "Cifrado AES-256-GCM (Keystore)")
                }
                if (!entry.isDirectory && entry.isCloud) {
                    PropRow("Estado", if (entry.isDownloaded) "Descargado localmente" else "Solo en la nube")
                }
                PropRow("Ruta", entry.path.ifBlank { "TeleDrive" })
                if (sha256 != null) {
                    PropRow("SHA-256", sha256.orEmpty())
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        },
    )
}

@Composable
private fun PropRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
        )
    }
}
