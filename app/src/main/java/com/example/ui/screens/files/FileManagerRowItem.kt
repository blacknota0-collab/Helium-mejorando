package com.example.ui.screens.files

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.getValue
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.files.ManagedEntry
import com.example.data.teledrive.TeleDriveValidators
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FmListRow(
    entry: ManagedEntry,
    selected: Boolean,
    isBookmarked: Boolean,
    isVirtualRoot: Boolean,
    menuExpanded: Boolean,
    onToggleMenu: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    menuContent: @Composable () -> Unit,
) {
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val dateFmt = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }
    val subtitle = remember(entry) {
        buildString {
            if (entry.isDirectory) {
                append(if (entry.childCount == 1) "1 elemento" else "${entry.childCount} elementos")
            } else {
                append(TeleDriveValidators.formatBytes(entry.sizeBytes))
            }
            if (entry.dateMs > 0L) {
                append(" · ")
                append(dateFmt.format(Date(entry.dateMs)))
            }
            if (entry.isCloud && !entry.isDownloaded) {
                append(" · Nube")
            } else if (entry.isEncrypted) {
                append(" · Cifrado")
            } else if (isVirtualRoot && entry.originLabel.isNotBlank()) {
                // Keep virtual root rows super clean like Material Files
            } else if (entry.originLabel.isNotBlank() && entry.isCloud) {
                append(" · ${entry.originLabel}")
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
            .testTag("fm_row_${entry.name.lowercase(Locale.ROOT)}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FmEntryIcon(entry = entry, selected = selected, modifier = Modifier.size(40.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (entry.isDirectory) FontWeight.Medium else FontWeight.Normal,
                    color = if (entry.isHidden) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (entry.isEncrypted) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "Cifrado",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (entry.isCloud && !entry.isDownloaded) {
                    Icon(
                        imageVector = Icons.Outlined.Cloud,
                        contentDescription = "En la nube",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Text(
                text = if (isBookmarked) "★ $subtitle" else subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Every folder AND file has its own 3-dot overflow menu (48dp touch target).
        Box {
            IconButton(
                onClick = { onToggleMenu(true) },
                modifier = Modifier.testTag("fm_more_${entry.name.lowercase(Locale.ROOT)}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Opciones de ${entry.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            menuContent()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FmGridCard(
    entry: ManagedEntry,
    selected: Boolean,
    menuExpanded: Boolean,
    onToggleMenu: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    menuContent: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.15f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                FmEntryIcon(entry = entry, selected = selected, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (entry.isDirectory) "${entry.childCount} elem." else TeleDriveValidators.formatBytes(entry.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Box {
                    IconButton(onClick = { onToggleMenu(true) }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Opciones de ${entry.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    menuContent()
                }
            }
        }
    }
}

@Composable
fun FmEntryIcon(
    entry: ManagedEntry,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    if (selected) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = "Seleccionado",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
        return
    }

    val thumbFile = remember(entry.thumbnailPath) {
        entry.thumbnailPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
    }
    if (!entry.isDirectory && thumbFile != null) {
        AsyncImage(
            model = thumbFile,
            contentDescription = entry.name,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(8.dp)),
        )
        return
    }

    // Miniatura del sistema para fotos y videos locales, decodificada a tamaño reducido
    val systemThumb by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, entry.path) {
        value = if (entry.isDirectory) null else withContext(Dispatchers.IO) { loadSmallThumbnail(File(entry.path)) }
    }
    systemThumb?.let { bitmap ->
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = entry.name,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(8.dp)),
        )
        return
    }

    val (icon, tint) = fmIconAndTint(entry)
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(if (entry.isDirectory) 28.dp else 24.dp),
        )
    }
}

@Composable
private fun fmIconAndTint(entry: ManagedEntry): Pair<ImageVector, androidx.compose.ui.graphics.Color> {
    if (entry.isDirectory) {
        return Icons.Outlined.Folder to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val ext = entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val mime = entry.mimeType.lowercase(Locale.ROOT)
    return when {
        entry.isEncrypted -> Icons.Outlined.Lock to MaterialTheme.colorScheme.primary
        mime.startsWith("image/") -> Icons.Outlined.Image to MaterialTheme.colorScheme.primary
        mime.startsWith("video/") -> Icons.Outlined.VideoFile to MaterialTheme.colorScheme.tertiary
        mime.startsWith("audio/") -> Icons.Outlined.AudioFile to MaterialTheme.colorScheme.secondary
        ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") ->
            Icons.Outlined.FolderZip to MaterialTheme.colorScheme.secondary
        ext in setOf("pdf", "txt", "md", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "json", "xml", "epub") ->
            Icons.Outlined.Description to MaterialTheme.colorScheme.primary
        else -> Icons.AutoMirrored.Outlined.InsertDriveFile to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

private val thumbCache = object : android.util.LruCache<String, android.graphics.Bitmap>(4 * 1024 * 1024) {
    override fun sizeOf(key: String, value: android.graphics.Bitmap) = value.byteCount
}

private fun loadSmallThumbnail(file: File): android.graphics.Bitmap? {
    val key = "${file.path}:${file.lastModified()}"
    thumbCache.get(key)?.let { return it }
    val size = android.util.Size(160, 160)
    return runCatching {
        when (file.extension.lowercase()) {
            "jpg", "jpeg", "png", "webp", "heic", "gif" -> android.media.ThumbnailUtils.createImageThumbnail(file, size, null)
            "mp4", "mkv", "webm", "mov", "3gp" -> android.media.ThumbnailUtils.createVideoThumbnail(file, size, null)
            else -> null
        }
    }.getOrNull()?.also { thumbCache.put(key, it) }
}
