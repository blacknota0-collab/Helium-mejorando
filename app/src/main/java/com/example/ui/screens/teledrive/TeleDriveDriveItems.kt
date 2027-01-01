package com.example.ui.screens.teledrive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.TeleDriveValidators
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun DriveFileGridCard(
    item: ExplorerFileItem,
    isStarred: Boolean,
    inTrash: Boolean,
    progressPct: Int?,
    onTap: () -> Unit,
    onToggleStar: () -> Unit,
    onMove: () -> Unit,
    onShare: () -> Unit,
    onProperties: () -> Unit,
    onTrashOrRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val thumb = item.thumbnailLocalPath.ifBlank {
        if (item.category == ExplorerFileCategory.PHOTO && item.isDownloaded) item.localPath else ""
    }
    val hasThumb = thumb.isNotBlank() && File(thumb).exists()

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onTap),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.15f)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                if (hasThumb) {
                    AsyncImage(
                        model = File(thumb),
                        contentDescription = item.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (item.category == ExplorerFileCategory.VIDEO) {
                        Icon(Icons.Outlined.PlayCircleOutline, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                } else {
                    Icon(driveIcon(item.category), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                }
                if (progressPct != null) {
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(progress = { progressPct / 100f }, color = Color.White, modifier = Modifier.size(30.dp), strokeWidth = 3.dp)
                    }
                } else if (item.isDownloaded) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = "Guardado localmente",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp),
                    )
                }
                if (isStarred) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = "Destacado",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(18.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.fileName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(TeleDriveValidators.formatBytes(item.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Opciones de ${item.fileName}", modifier = Modifier.size(18.dp))
                    }
                    DriveItemOverflowMenu(
                        expanded = menuOpen,
                        isDownloaded = item.isDownloaded,
                        isStarred = isStarred,
                        inTrash = inTrash,
                        onDismiss = { menuOpen = false },
                        onPreview = onTap,
                        onToggleStar = onToggleStar,
                        onMove = onMove,
                        onShare = onShare,
                        onProperties = onProperties,
                        onTrashOrRestore = onTrashOrRestore,
                    )
                }
            }
        }
    }
}

@Composable
internal fun DriveFileListRow(
    item: ExplorerFileItem,
    isStarred: Boolean,
    inTrash: Boolean,
    progressPct: Int?,
    onTap: () -> Unit,
    onToggleStar: () -> Unit,
    onMove: () -> Unit,
    onShare: () -> Unit,
    onProperties: () -> Unit,
    onTrashOrRestore: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val dateShort = remember(item.dateMs) {
        if (item.dateMs > 0L) SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(item.dateMs)) else ""
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onTap),
    ) {
        Column {
            Row(
                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center,
                ) {
                    val thumb = item.thumbnailLocalPath.ifBlank {
                        if (item.category == ExplorerFileCategory.PHOTO && item.isDownloaded) item.localPath else ""
                    }
                    if (thumb.isNotBlank() && File(thumb).exists()) {
                        AsyncImage(model = File(thumb), contentDescription = item.fileName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(driveIcon(item.category), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(item.fileName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (isStarred) {
                            Icon(Icons.Filled.Star, contentDescription = "Destacado", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(14.dp))
                        }
                    }
                    Text(
                        buildString {
                            append(TeleDriveValidators.formatBytes(item.sizeBytes))
                            if (dateShort.isNotEmpty()) append(" · $dateShort")
                            if (item.folderPath.isNotBlank()) append(" · ${item.folderPath}")
                            else if (item.originLabel.isNotBlank()) append(" · ${item.originLabel}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Opciones de ${item.fileName}")
                    }
                    DriveItemOverflowMenu(
                        expanded = menuOpen,
                        isDownloaded = item.isDownloaded,
                        isStarred = isStarred,
                        inTrash = inTrash,
                        onDismiss = { menuOpen = false },
                        onPreview = onTap,
                        onToggleStar = onToggleStar,
                        onMove = onMove,
                        onShare = onShare,
                        onProperties = onProperties,
                        onTrashOrRestore = onTrashOrRestore,
                    )
                }
            }
            if (progressPct != null) {
                LinearProgressIndicator(progress = { progressPct / 100f }, modifier = Modifier.fillMaxWidth().height(3.dp))
            }
        }
    }
}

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
