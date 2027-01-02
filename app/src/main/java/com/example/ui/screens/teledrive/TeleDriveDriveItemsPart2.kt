package com.example.ui.screens.teledrive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.teledrive.ExplorerFileCategory

@Composable
internal fun DriveItemOverflowMenu(
    expanded: Boolean,
    isDownloaded: Boolean,
    isStarred: Boolean,
    inTrash: Boolean,
    onDismiss: () -> Unit,
    onPreview: () -> Unit,
    onToggleStar: () -> Unit,
    onMove: () -> Unit,
    onShare: () -> Unit,
    onProperties: () -> Unit,
    onTrashOrRestore: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(if (isDownloaded) "Vista previa / Abrir" else "Descargar y abrir") },
            leadingIcon = { Icon(if (isDownloaded) Icons.Outlined.Visibility else Icons.Outlined.CloudDownload, contentDescription = null) },
            onClick = { onDismiss(); onPreview() },
        )
        DropdownMenuItem(
            text = { Text(if (isStarred) "Quitar de destacados" else "Destacar") },
            leadingIcon = { Icon(if (isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline, contentDescription = null) },
            onClick = { onDismiss(); onToggleStar() },
        )
        if (!inTrash) {
            DropdownMenuItem(
                text = { Text("Mover a carpeta…") },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = null) },
                onClick = { onDismiss(); onMove() },
            )
        }
        DropdownMenuItem(
            text = { Text(if (isDownloaded) "Compartir" else "Descargar") },
            leadingIcon = { Icon(if (isDownloaded) Icons.Outlined.Share else Icons.Outlined.CloudDownload, contentDescription = null) },
            onClick = { onDismiss(); onShare() },
        )
        DropdownMenuItem(
            text = { Text("Propiedades") },
            leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
            onClick = { onDismiss(); onProperties() },
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(if (inTrash) "Restaurar de papelera" else "Mover a papelera", color = if (inTrash) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) },
            leadingIcon = {
                Icon(
                    imageVector = if (inTrash) Icons.Outlined.RestoreFromTrash else Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = if (inTrash) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            },
            onClick = { onDismiss(); onTrashOrRestore() },
        )
    }
}

@Composable
internal fun MoveToFolderDialog(
    fileName: String,
    availablePaths: List<String>,
    currentPath: String,
    onDismiss: () -> Unit,
    onSelectPath: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mover «$fileName»") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onSelectPath("") }, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Raíz (Mi Unidad)" + if (currentPath.isBlank()) " · actual" else "")
                    }
                }
                availablePaths.forEach { path ->
                    TextButton(onClick = { onSelectPath(path) }, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(path + if (currentPath == path) " · actual" else "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (availablePaths.isEmpty()) {
                    OutlinedButton(onClick = { onCreateFolder("Documentos") }, modifier = Modifier.fillMaxWidth()) {
                        Text("Crear carpeta «Documentos»")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

internal fun driveIcon(category: ExplorerFileCategory): ImageVector = when (category) {
    ExplorerFileCategory.PHOTO -> Icons.Outlined.Image
    ExplorerFileCategory.VIDEO -> Icons.Outlined.VideoFile
    ExplorerFileCategory.AUDIO -> Icons.Outlined.AudioFile
    ExplorerFileCategory.ARCHIVE -> Icons.Outlined.FolderZip
    ExplorerFileCategory.DOCUMENT -> Icons.Outlined.Description
    ExplorerFileCategory.CODE -> Icons.Outlined.Code
    else -> Icons.AutoMirrored.Outlined.InsertDriveFile
}
