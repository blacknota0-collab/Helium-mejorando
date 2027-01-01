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
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.ExplorerSource
import com.example.data.teledrive.TeleDriveValidators
import com.example.ui.theme.LocalChatColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ExplorerGridTile(
    item: ExplorerFileItem,
    progressPct: Int?,
    onTap: () -> Unit,
    onInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalChatColors.current
    val thumbPath = item.thumbnailLocalPath.ifBlank {
        if (item.category == ExplorerFileCategory.PHOTO && item.isDownloaded) item.localPath else ""
    }
    val hasImageThumb = thumbPath.isNotBlank() && File(thumbPath).exists()

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extra.border),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onTap)
            .testTag("explorer_grid_${item.id}"),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.15f)
                    .background(categoryTint(item.category)),
                contentAlignment = Alignment.Center,
            ) {
                if (hasImageThumb) {
                    AsyncImage(
                        model = File(thumbPath),
                        contentDescription = item.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (item.category == ExplorerFileCategory.VIDEO) {
                        Icon(
                            Icons.Outlined.PlayCircleOutline,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                } else {
                    Icon(
                        categoryIcon(item.category),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                }

                if (progressPct != null) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            progress = { progressPct / 100f },
                            color = Color.White,
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp,
                        )
                    }
                } else if (item.isDownloaded && item.source == ExplorerSource.TELEDRIVE) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = "Guardado en dispositivo",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(18.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        item.fileName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        TeleDriveValidators.formatBytes(item.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = onInfo) {
                    Icon(Icons.Outlined.Info, contentDescription = "Propiedades", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
internal fun ExplorerListRow(
    item: ExplorerFileItem,
    progressPct: Int?,
    onTap: () -> Unit,
    onShare: () -> Unit,
    onInfo: () -> Unit,
) {
    val extra = LocalChatColors.current
    val thumbPath = item.thumbnailLocalPath.ifBlank {
        if (item.category == ExplorerFileCategory.PHOTO && item.isDownloaded) item.localPath else ""
    }
    val hasThumb = thumbPath.isNotBlank() && File(thumbPath).exists()
    val dateShort = remember(item.dateMs) {
        if (item.dateMs > 0L) SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(item.dateMs)) else ""
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extra.border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onTap)
            .testTag("explorer_row_${item.id}"),
    ) {
        Column {
            Row(
                modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(categoryTint(item.category)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (hasThumb) {
                        AsyncImage(
                            model = File(thumbPath),
                            contentDescription = item.fileName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            categoryIcon(item.category),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        item.fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildString {
                        append(TeleDriveValidators.formatBytes(item.sizeBytes))
                        if (dateShort.isNotEmpty()) append(" · $dateShort")
                        if (item.originLabel.isNotBlank() && item.source == ExplorerSource.APP_LOCAL) {
                            append(" · ${item.originLabel}")
                        } else if (item.folderPath.isNotBlank()) {
                            append(" · ${item.folderPath}")
                        }
                    }
                    Text(
                        meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(
                        if (item.isDownloaded) Icons.Outlined.Share else Icons.Outlined.CloudDownload,
                        contentDescription = if (item.isDownloaded) "Compartir" else "Descargar",
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onInfo) {
                    Icon(Icons.Outlined.Info, contentDescription = "Propiedades", modifier = Modifier.size(20.dp))
                }
            }
            if (progressPct != null) {
                LinearProgressIndicator(
                    progress = { progressPct / 100f },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                )
            }
        }
    }
}

internal fun categoryIcon(cat: ExplorerFileCategory): ImageVector = when (cat) {
    ExplorerFileCategory.PHOTO -> Icons.Outlined.Image
    ExplorerFileCategory.VIDEO -> Icons.Outlined.VideoFile
    ExplorerFileCategory.AUDIO -> Icons.Outlined.AudioFile
    ExplorerFileCategory.ARCHIVE -> Icons.Outlined.FolderZip
    ExplorerFileCategory.DOCUMENT -> Icons.Outlined.Description
    ExplorerFileCategory.CODE -> Icons.Outlined.Code
    else -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

@Composable
internal fun categoryTint(cat: ExplorerFileCategory): Color = when (cat) {
    ExplorerFileCategory.PHOTO -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    ExplorerFileCategory.VIDEO -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
    ExplorerFileCategory.AUDIO -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    ExplorerFileCategory.ARCHIVE -> MaterialTheme.colorScheme.surfaceVariant
    ExplorerFileCategory.DOCUMENT -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    ExplorerFileCategory.CODE -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
}
