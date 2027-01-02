package com.example.ui.screens.teledrive


import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.TeleDriveDrivePrefs
import com.example.data.teledrive.TeleDriveValidators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal const val MAX_TEXT_PREVIEW_BYTES = 256 * 1024

internal const val MAX_CSV_ROWS = 120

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
internal fun CodeTextPreviewDialog(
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
internal fun CsvTablePreviewDialog(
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
internal fun PreviewHeaderBar(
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
