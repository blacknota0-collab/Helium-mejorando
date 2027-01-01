package com.example.ui.screens.files

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

enum class DriveQuickFilter(val label: String) {
    RECENT("Recientes"),
    STARRED("Destacados"),
    OFFLINE("Sin conexión"),
    DOCUMENTS("Documentos"),
    PHOTOS("Fotos"),
    VIDEOS("Videos"),
    ARCHIVES("Archivos"),
}

data class DriveQuickFolderItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
)

@Composable
fun DriveSearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    isGrid: Boolean,
    placeholder: String = "Buscar en Drive",
    onOpenDrawer: () -> Unit,
    onOpenSort: () -> Unit,
    onToggleGrid: () -> Unit,
    sortMenuContent: @Composable () -> Unit = {},
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("drive_search_top_bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onOpenDrawer,
                modifier = Modifier.testTag("drive_menu_button"),
            ) {
                Icon(Icons.Outlined.Menu, contentDescription = "Abrir menú de almacenamiento")
            }

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("drive_search_input"),
                )
            }

            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda")
                }
            }

            Box {
                IconButton(
                    onClick = onOpenSort,
                    modifier = Modifier.testTag("drive_sort_button"),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Ordenar")
                }
                sortMenuContent()
            }

            IconButton(
                onClick = onToggleGrid,
                modifier = Modifier.testTag("drive_toggle_grid_button"),
            ) {
                Icon(
                    imageVector = if (isGrid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                    contentDescription = if (isGrid) "Vista de lista" else "Vista de cuadrícula",
                )
            }
        }
    }
}

@Composable
fun DriveFilterChipsRow(
    selectedFilter: DriveQuickFilter?,
    onSelectFilter: (DriveQuickFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DriveQuickFilter.entries.forEach { filter ->
            val icon = when (filter) {
                DriveQuickFilter.RECENT -> Icons.Outlined.Schedule
                DriveQuickFilter.STARRED -> Icons.Outlined.StarOutline
                DriveQuickFilter.OFFLINE -> Icons.Outlined.CloudOff
                DriveQuickFilter.DOCUMENTS -> Icons.Outlined.Description
                DriveQuickFilter.PHOTOS -> Icons.Outlined.Image
                DriveQuickFilter.VIDEOS -> Icons.Outlined.VideoLibrary
                DriveQuickFilter.ARCHIVES -> Icons.Outlined.FolderZip
            }
            FilterChip(
                selected = selectedFilter == filter,
                onClick = { onSelectFilter(filter) },
                leadingIcon = {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = { Text(filter.label, maxLines = 1) },
                modifier = Modifier.testTag("drive_chip_${filter.name.lowercase()}"),
            )
        }
    }
}

@Composable
fun DriveQuickFoldersStrip(
    folders: List<DriveQuickFolderItem>,
    onFolderClick: (DriveQuickFolderItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (folders.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Carpetas ancladas",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            folders.forEach { folder ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .widthIn(min = 132.dp, max = 192.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onFolderClick(folder) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = folder.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (folder.subtitle.isNotBlank()) {
                                Text(
                                    text = folder.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveCreateBottomSheet(
    onDismiss: () -> Unit,
    onCreateFolder: () -> Unit,
    onUploadFile: () -> Unit,
    onScanOcr: () -> Unit,
    onOpenTeleDrive: (() -> Unit)? = null,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "Crear nuevo",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            SheetActionRow(
                icon = Icons.Outlined.CreateNewFolder,
                label = "Nueva carpeta",
                onClick = { onDismiss(); onCreateFolder() },
            )
            SheetActionRow(
                icon = Icons.Outlined.UploadFile,
                label = "Subir archivo",
                onClick = { onDismiss(); onUploadFile() },
            )
            SheetActionRow(
                icon = Icons.Outlined.DocumentScanner,
                label = "Escanear con OCR",
                onClick = { onDismiss(); onScanOcr() },
            )
            if (onOpenTeleDrive != null) {
                SheetActionRow(
                    icon = Icons.Outlined.CloudUpload,
                    label = "Abrir TeleDrive (nube)",
                    onClick = { onDismiss(); onOpenTeleDrive() },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveItemActionSheet(
    title: String,
    subtitle: String,
    isStarred: Boolean,
    isEncrypted: Boolean,
    canModifyLocal: Boolean,
    canAnalyzeWithAi: Boolean = false,
    onDismiss: () -> Unit,
    onToggleStar: () -> Unit,
    onMove: () -> Unit,
    onRename: () -> Unit,
    onToggleEncrypt: () -> Unit,
    onCompressZip: () -> Unit,
    onShare: () -> Unit,
    onMoveToTrash: () -> Unit,
    onAnalyzeWithAi: (() -> Unit)? = null,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            if (canAnalyzeWithAi && onAnalyzeWithAi != null) {
                SheetActionRow(
                    icon = Icons.Outlined.Description,
                    label = "Analizar en Chat Local",
                    onClick = { onDismiss(); onAnalyzeWithAi() },
                )
            }
            SheetActionRow(
                icon = if (isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                label = if (isStarred) "Quitar de destacados" else "Destacar",
                onClick = { onDismiss(); onToggleStar() },
            )
            if (canModifyLocal) {
                SheetActionRow(
                    icon = Icons.AutoMirrored.Outlined.DriveFileMove,
                    label = "Mover",
                    onClick = { onDismiss(); onMove() },
                )
                SheetActionRow(
                    icon = Icons.Outlined.DriveFileRenameOutline,
                    label = "Renombrar",
                    onClick = { onDismiss(); onRename() },
                )
                SheetActionRow(
                    icon = if (isEncrypted) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                    label = if (isEncrypted) "Descifrar AES-GCM" else "Cifrar AES-GCM",
                    onClick = { onDismiss(); onToggleEncrypt() },
                )
                SheetActionRow(
                    icon = Icons.Outlined.FolderZip,
                    label = "Comprimir ZIP",
                    onClick = { onDismiss(); onCompressZip() },
                )
            }
            SheetActionRow(
                icon = Icons.Outlined.Share,
                label = "Compartir",
                onClick = { onDismiss(); onShare() },
            )
            if (canModifyLocal) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                SheetActionRow(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "Mover a la papelera",
                    destructive = true,
                    onClick = { onDismiss(); onMoveToTrash() },
                )
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    ListItem(
        leadingContent = {
            Icon(imageVector = icon, contentDescription = null, tint = tint)
        },
        headlineContent = {
            Text(text = label, color = tint, style = MaterialTheme.typography.bodyLarge)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    )
}
