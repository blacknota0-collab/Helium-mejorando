package com.example.ui.screens.files

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.getValue
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.files.ManagedEntry
import java.io.File
import java.util.Locale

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
internal fun fmIconAndTint(entry: ManagedEntry): Pair<ImageVector, androidx.compose.ui.graphics.Color> {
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

internal val thumbCache = object : android.util.LruCache<String, android.graphics.Bitmap>(4 * 1024 * 1024) {
    override fun sizeOf(key: String, value: android.graphics.Bitmap) = value.byteCount
}

internal fun loadSmallThumbnail(file: File): android.graphics.Bitmap? {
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
