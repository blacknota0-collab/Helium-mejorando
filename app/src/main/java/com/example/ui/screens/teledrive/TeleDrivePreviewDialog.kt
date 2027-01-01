package com.example.ui.screens.teledrive

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.TeleDriveDrivePrefs
import com.example.data.teledrive.TeleDriveValidators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_TEXT_PREVIEW_BYTES = 256 * 1024
private const val MAX_CSV_ROWS = 120

@Composable
fun TeleDrivePreviewDialog(
    item: ExplorerFileItem,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
) {
    val fileReady = item.localPath.isNotBlank() && File(item.localPath).exists()
    when {
        fileReady && item.category == ExplorerFileCategory.PHOTO -> {
            PhotoFullPreviewDialog(item = item, onDismiss = onDismiss, onOpenExternal = onOpenExternal, onShare = onShare)
        }
        fileReady && item.category == ExplorerFileCategory.VIDEO -> {
            VideoFullPreviewDialog(item = item, onDismiss = onDismiss, onOpenExternal = onOpenExternal, onShare = onShare)
        }
        fileReady && TeleDriveDrivePrefs.isCsvFile(item.fileName, item.mimeType) -> {
            CsvTablePreviewDialog(item = item, onDismiss = onDismiss, onOpenExternal = onOpenExternal, onShare = onShare)
        }
        fileReady && TeleDriveDrivePrefs.isCodeOrTextFile(item.fileName, item.mimeType) -> {
            CodeTextPreviewDialog(item = item, onDismiss = onDismiss, onOpenExternal = onOpenExternal, onShare = onShare)
        }
        else -> {
            FilePropertiesDialog(
                item = item,
                fileReady = fileReady,
                onDismiss = onDismiss,
                onOpenExternal = onOpenExternal,
                onShare = onShare,
            )
        }
    }
}

@Composable
private fun CodeTextPreviewDialog(
    item: ExplorerFileItem,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
) {
    var lines by remember(item.localPath) { mutableStateOf<List<String>>(emptyList()) }
    var truncated by remember(item.localPath) { mutableStateOf(false) }

    LaunchedEffect(item.localPath) {
        withContext(Dispatchers.IO) {
            runCatching {
                val f = File(item.localPath)
                truncated = f.length() > MAX_TEXT_PREVIEW_BYTES
                val raw = f.inputStream().use { ins ->
                    val buf = ByteArray(MAX_TEXT_PREVIEW_BYTES)
                    val read = ins.read(buf)
                    if (read <= 0) "" else String(buf, 0, read, Charsets.UTF_8)
                }
                lines = raw.split('\n').take(2000)
            }.onFailure {
                lines = listOf("No se pudo leer la vista previa del archivo.")
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                PreviewHeaderBar(
                    title = item.fileName,
                    subtitle = "${TeleDriveValidators.formatBytes(item.sizeBytes)} · ${lines.size} líneas" +
                        if (truncated) " (vista parcial)" else "",
                    onDismiss = onDismiss,
                    onShare = onShare,
                    onOpenExternal = onOpenExternal,
                )
                HorizontalDivider()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 8.dp),
                ) {
                    itemsIndexed(lines) { index, line ->
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = (index + 1).toString().padStart(4, ' '),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.width(42.dp),
                            )
                            Text(
                                text = line.ifEmpty { " " },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CsvTablePreviewDialog(
    item: ExplorerFileItem,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
) {
    var rows by remember(item.localPath) { mutableStateOf<List<List<String>>>(emptyList()) }
    LaunchedEffect(item.localPath) {
        withContext(Dispatchers.IO) {
            runCatching {
                File(item.localPath).bufferedReader(Charsets.UTF_8).useLines { seq ->
                    rows = seq.take(MAX_CSV_ROWS).map { TeleDriveDrivePrefs.parseCsvLine(it) }.toList()
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                PreviewHeaderBar(
                    title = item.fileName,
                    subtitle = "${TeleDriveValidators.formatBytes(item.sizeBytes)} · Tabla CSV (${rows.size} filas)",
                    onDismiss = onDismiss,
                    onShare = onShare,
                    onOpenExternal = onOpenExternal,
                )
                HorizontalDivider()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    itemsIndexed(rows) { rIdx, cols ->
                        Row(
                            modifier = Modifier
                                .background(
                                    when {
                                        rIdx == 0 -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        rIdx % 2 == 0 -> MaterialTheme.colorScheme.surfaceContainerLow
                                        else -> MaterialTheme.colorScheme.surface
                                    },
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            cols.forEach { cell ->
                                Text(
                                    text = cell.ifEmpty { "—" },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (rIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(128.dp),
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewHeaderBar(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onDismiss) {
            Icon(Icons.Outlined.Close, contentDescription = "Cerrar vista previa")
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        IconButton(onClick = onShare) {
            Icon(Icons.Outlined.Share, contentDescription = "Compartir")
        }
        IconButton(onClick = onOpenExternal) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Abrir con…")
        }
    }
}

@Composable
private fun PhotoFullPreviewDialog(
    item: ExplorerFileItem,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(
                model = File(item.localPath),
                contentDescription = item.fileName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            offset = if (newScale > 1f) offset + pan else Offset.Zero
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("teledrive_preview_close")) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cerrar vista previa", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        item.fileName,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        TeleDriveValidators.formatBytes(item.sizeBytes),
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                IconButton(onClick = onShare, modifier = Modifier.testTag("teledrive_preview_share")) {
                    Icon(Icons.Outlined.Share, contentDescription = "Compartir", tint = Color.White)
                }
                IconButton(onClick = onOpenExternal, modifier = Modifier.testTag("teledrive_preview_open")) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Abrir con…", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun VideoFullPreviewDialog(
    item: ExplorerFileItem,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
) {
    val context = LocalContext.current
    val player = remember(item.localPath) {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(item.localPath))))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true } },
                modifier = Modifier.fillMaxSize(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("teledrive_video_close")) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cerrar reproductor", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        item.fileName,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        TeleDriveValidators.formatBytes(item.sizeBytes),
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Outlined.Share, contentDescription = "Compartir video", tint = Color.White)
                }
                IconButton(onClick = onOpenExternal) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Abrir en reproductor externo", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun FilePropertiesDialog(
    item: ExplorerFileItem,
    fileReady: Boolean,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
) {
    val dateLabel = remember(item.dateMs) {
        if (item.dateMs > 0L) SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(item.dateMs)) else "—"
    }
    val icon = when (item.category) {
        ExplorerFileCategory.AUDIO -> Icons.Outlined.AudioFile
        ExplorerFileCategory.ARCHIVE -> Icons.Outlined.FolderZip
        ExplorerFileCategory.DOCUMENT -> Icons.Outlined.Description
        ExplorerFileCategory.CODE -> Icons.Outlined.Code
        else -> Icons.AutoMirrored.Outlined.InsertDriveFile
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(8.dp).size(22.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(item.fileName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PropertyRow("Tamaño", TeleDriveValidators.formatBytes(item.sizeBytes))
                PropertyRow("Tipo", item.mimeType)
                PropertyRow("Categoría", item.category.label)
                PropertyRow("Fecha", dateLabel)
                if (item.folderPath.isNotBlank()) PropertyRow("Carpeta", item.folderPath)
                if (item.originLabel.isNotBlank()) PropertyRow("Origen", item.originLabel)
                if (item.caption.isNotBlank()) PropertyRow("Nota", item.caption)
                if (item.isDangerousExtension) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Archivo ejecutable/instalable: revísalo antes de abrirlo.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                if (fileReady) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Compartir")
                        }
                        if (!item.isDangerousExtension) {
                            Button(onClick = onOpenExternal, modifier = Modifier.weight(1f)) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Abrir")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(72.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    }
}
