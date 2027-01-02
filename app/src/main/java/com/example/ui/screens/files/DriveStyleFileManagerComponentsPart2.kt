package com.example.ui.screens.files

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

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
                    label = "Cuenta y cola en la nube",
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
internal fun SheetActionRow(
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
