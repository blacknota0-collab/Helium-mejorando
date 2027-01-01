package com.example.ui.screens.media

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.files.FileManagerEngine
import com.example.data.files.ManagedEntry
import com.example.data.security.NetworkShield
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.ExplorerSource
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TeleDriveDatabase
import com.example.data.teledrive.TeleDriveFileDedup
import com.example.data.teledrive.TeleDriveFileOpener
import com.example.data.teledrive.TeleDriveSearchMatcher
import com.example.data.teledrive.TeleDriveValidators
import com.example.ui.screens.teledrive.TeleDrivePreviewDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class GalleryFilter(val label: String) {
    ALL("Todo"),
    PHOTOS("Fotos"),
    VIDEOS("Videos"),
    TELEDRIVE("TeleDrive"),
    LOCAL("App local"),
    AI("IA"),
    CHAT("Chat"),
}

private data class GalleryMediaItem(
    val explorer: ExplorerFileItem,
    val localEntry: ManagedEntry? = null,
) {
    val id: String get() = explorer.id
    val isVideo: Boolean get() = explorer.category == ExplorerFileCategory.VIDEO
    val isCloud: Boolean get() = explorer.source == ExplorerSource.TELEDRIVE
    val isReadyLocally: Boolean
        get() = explorer.localPath.isNotBlank() && File(explorer.localPath).exists()
}

/**
 * Minimalist unified Gallery for images and videos from both local app storage and
 * deduplicated TeleDrive cloud cache, styled like Material Files with 3-dot menus,
 * zero-permission MediaStore saving, and zoomable photo / ExoPlayer video previews.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaGalleryScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { TeleDriveDatabase.getInstance(context.applicationContext).teleDriveDao() }
    val cloudRecent by dao.observeAllRecentCachedFiles(250).collectAsState(initial = emptyList())
    val cloudFolders by dao.observeFolders().collectAsState(initial = emptyList())
    val folderNames = remember(cloudFolders) { cloudFolders.associate { it.chatId to it.title } }

    var activeFilter by remember { mutableStateOf(GalleryFilter.ALL) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isGridView by remember { mutableStateOf(true) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var localItems by remember { mutableStateOf<List<GalleryMediaItem>>(emptyList()) }

    var downloadingId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableIntStateOf(0) }
    var previewItem by remember { mutableStateOf<ExplorerFileItem?>(null) }
    var propertiesItem by remember { mutableStateOf<GalleryMediaItem?>(null) }
    var pendingDelete by remember { mutableStateOf<GalleryMediaItem?>(null) }
    var openMenuId by remember { mutableStateOf<String?>(null) }

    BackHandler {
        when {
            previewItem != null -> previewItem = null
            searchOpen && searchQuery.isNotEmpty() -> searchQuery = ""
            searchOpen -> searchOpen = false
            else -> onBack()
        }
    }

    LaunchedEffect(refreshTick) {
        localItems = withContext(Dispatchers.IO) {
            FileManagerEngine.collectAllLocalFiles(context.applicationContext, showHidden = false)
                .mapNotNull { entry ->
                    val cat = ExplorerFileCategory.classify(entry.name, entry.mimeType)
                    if (cat != ExplorerFileCategory.PHOTO && cat != ExplorerFileCategory.VIDEO) return@mapNotNull null
                    GalleryMediaItem(
                        explorer = ExplorerFileItem(
                            id = "loc_${entry.id}",
                            source = ExplorerSource.APP_LOCAL,
                            fileName = entry.name,
                            mimeType = entry.mimeType,
                            sizeBytes = entry.sizeBytes,
                            dateMs = entry.dateMs,
                            folderPath = entry.parentPath,
                            category = cat,
                            localPath = entry.path,
                            isDownloaded = true,
                            thumbnailLocalPath = entry.thumbnailPath.ifBlank { entry.path },
                            originLabel = entry.originLabel.ifBlank { "App local" },
                        ),
                        localEntry = entry,
                    )
                }
        }
    }

    val cloudItems = remember(cloudRecent, folderNames) {
        val raw = cloudRecent.mapNotNull { row ->
            val cat = ExplorerFileCategory.classify(row.fileName, row.mimeType)
            if (cat != ExplorerFileCategory.PHOTO && cat != ExplorerFileCategory.VIDEO) return@mapNotNull null
            val ready = row.localPath.isNotBlank() && File(row.localPath).exists()
            ExplorerFileItem(
                id = row.id,
                source = ExplorerSource.TELEDRIVE,
                chatId = row.chatId,
                messageId = row.messageId,
                fileId = row.fileId,
                fileName = row.fileName,
                mimeType = row.mimeType,
                sizeBytes = row.sizeBytes,
                dateMs = row.dateMs,
                caption = row.caption,
                folderPath = row.folderPath,
                category = cat,
                localPath = row.localPath,
                isDownloaded = ready || row.isDownloaded,
                thumbnailLocalPath = row.thumbnailLocalPath,
                originLabel = folderNames[row.chatId] ?: "TeleDrive",
            )
        }
        TeleDriveFileDedup.deduplicate(raw).map { GalleryMediaItem(explorer = it) }
    }

    val visibleItems = remember(localItems, cloudItems, activeFilter, searchQuery) {
        (cloudItems + localItems)
            .filter { item ->
                val exp = item.explorer
                val matchesFilter = when (activeFilter) {
                    GalleryFilter.ALL -> true
                    GalleryFilter.PHOTOS -> exp.category == ExplorerFileCategory.PHOTO
                    GalleryFilter.VIDEOS -> exp.category == ExplorerFileCategory.VIDEO
                    GalleryFilter.TELEDRIVE -> item.isCloud
                    GalleryFilter.LOCAL -> !item.isCloud
                    GalleryFilter.AI -> {
                        val hint = "${exp.originLabel} ${exp.folderPath} ${exp.fileName}".lowercase(Locale.ROOT)
                        hint.contains("ia") || hint.contains("studio") || hint.contains("imagen") || hint.contains("gen")
                    }
                    GalleryFilter.CHAT -> {
                        val hint = "${exp.originLabel} ${exp.folderPath}".lowercase(Locale.ROOT)
                        hint.contains("chat") || hint.contains("media") || hint.contains("adjunt")
                    }
                }
                matchesFilter && TeleDriveSearchMatcher.matches(exp, searchQuery)
            }
            .sortedByDescending { it.explorer.dateMs }
    }

    fun downloadIfNeeded(item: GalleryMediaItem, onReady: (ExplorerFileItem) -> Unit) {
        if (item.isReadyLocally) {
            onReady(item.explorer)
            return
        }
        if (item.explorer.fileId == 0) {
            Toast.makeText(context, "Este archivo aún no está disponible para descargar.", Toast.LENGTH_SHORT).show()
            return
        }
        if (downloadingId != null) {
            Toast.makeText(context, "Espera a que termine la descarga actual.", Toast.LENGTH_SHORT).show()
            return
        }
        downloadingId = item.id
        downloadProgress = 0
        scope.launch {
            val res = TdLibClientManager.shared.downloadFile(
                fileId = item.explorer.fileId,
                onProgress = { pct -> downloadProgress = pct },
            )
            downloadingId = null
            res.onSuccess { localPath ->
                withContext(Dispatchers.IO) {
                    dao.markCachedFileDownloaded(item.explorer.id, localPath)
                }
                val readyItem = item.explorer.copy(localPath = localPath, isDownloaded = true)
                onReady(readyItem)
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    NetworkShield.scrubSensitiveTokens(err.message ?: "No se pudo descargar."),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun asManagedEntry(exp: ExplorerFileItem): ManagedEntry = ManagedEntry(
        id = exp.id,
        name = exp.fileName,
        path = exp.localPath,
        parentPath = exp.folderPath,
        isDirectory = false,
        sizeBytes = exp.sizeBytes,
        dateMs = exp.dateMs,
        mimeType = exp.mimeType,
        isCloud = exp.source == ExplorerSource.TELEDRIVE,
        isDownloaded = exp.isDownloaded,
        originLabel = exp.originLabel,
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Galería", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${visibleItems.size} elementos · Fotos y videos",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("gallery_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { searchOpen = !searchOpen; if (!searchOpen) searchQuery = "" },
                        modifier = Modifier.testTag("gallery_search_toggle"),
                    ) {
                        Icon(
                            if (searchOpen) Icons.Outlined.Close else Icons.Outlined.Search,
                            contentDescription = "Buscar fotos o videos",
                        )
                    }
                    IconButton(
                        onClick = { isGridView = !isGridView },
                        modifier = Modifier.testTag("gallery_layout_toggle"),
                    ) {
                        Icon(
                            if (isGridView) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                            contentDescription = if (isGridView) "Vista de lista" else "Vista de cuadrícula",
                        )
                    }
                    IconButton(
                        onClick = { refreshTick++ },
                        modifier = Modifier.testTag("gallery_refresh_button"),
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Actualizar galería")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it.take(64) },
                    placeholder = { Text("Buscar por nombre o extensión (.jpg, .mp4…)") },
                    singleLine = true,
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("gallery_search_input"),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GalleryFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { activeFilter = filter },
                        label = { Text(filter.label, maxLines = 1) },
                        modifier = Modifier.testTag("gallery_chip_${filter.name.lowercase(Locale.ROOT)}"),
                    )
                }
            }

            if (downloadingId != null) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(
                        text = "Descargando de TeleDrive… $downloadProgress%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { downloadProgress.coerceIn(0, 100) / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (visibleItems.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(
                            Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        )
                        Text(
                            text = "No hay fotos ni videos aquí",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Las fotos y videos de la app y de TeleDrive aparecerán reunidos y sin duplicados.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else if (isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 118.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(visibleItems, key = { it.id }) { item ->
                        GalleryGridCard(
                            item = item,
                            menuExpanded = openMenuId == item.id,
                            onOpen = { downloadIfNeeded(item) { previewItem = it } },
                            onToggleMenu = { openMenuId = if (openMenuId == item.id) null else item.id },
                            onDismissMenu = { openMenuId = null },
                            menuContent = {
                                GalleryItemMenu(
                                    item = item,
                                    onDismiss = { openMenuId = null },
                                    onOpen = { downloadIfNeeded(item) { previewItem = it } },
                                    onDownload = {
                                        downloadIfNeeded(item) {
                                            Toast.makeText(context, "Descargado: ${it.fileName}", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onSaveToGallery = {
                                        downloadIfNeeded(item) { ready ->
                                            scope.launch {
                                                FileManagerEngine.saveToGallery(context.applicationContext, asManagedEntry(ready))
                                                    .onSuccess { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                                                    .onFailure { err -> Toast.makeText(context, err.message ?: "Error al guardar.", Toast.LENGTH_SHORT).show() }
                                            }
                                        }
                                    },
                                    onSaveToDownloads = {
                                        downloadIfNeeded(item) { ready ->
                                            scope.launch {
                                                FileManagerEngine.saveToDownloads(context.applicationContext, asManagedEntry(ready))
                                                    .onSuccess { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                                                    .onFailure { err -> Toast.makeText(context, err.message ?: "Error al guardar.", Toast.LENGTH_SHORT).show() }
                                            }
                                        }
                                    },
                                    onShare = {
                                        downloadIfNeeded(item) { ready ->
                                            TeleDriveFileOpener.share(context, ready)
                                                .onFailure { err -> Toast.makeText(context, err.message ?: "No se pudo compartir.", Toast.LENGTH_SHORT).show() }
                                        }
                                    },
                                    onOpenExternal = {
                                        downloadIfNeeded(item) { ready ->
                                            TeleDriveFileOpener.openExternal(context, ready)
                                                .onFailure { err -> Toast.makeText(context, err.message ?: "No hay app compatible.", Toast.LENGTH_SHORT).show() }
                                        }
                                    },
                                    onProperties = { propertiesItem = item },
                                    onDelete = { pendingDelete = item },
                                )
                            },
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(visibleItems, key = { it.id }) { item ->
                        GalleryListRow(
                            item = item,
                            menuExpanded = openMenuId == item.id,
                            onOpen = { downloadIfNeeded(item) { previewItem = it } },
                            onToggleMenu = { openMenuId = if (openMenuId == item.id) null else item.id },
                            onDismissMenu = { openMenuId = null },
                            menuContent = {
                                GalleryItemMenu(
                                    item = item,
                                    onDismiss = { openMenuId = null },
                                    onOpen = { downloadIfNeeded(item) { previewItem = it } },
                                    onDownload = {
                                        downloadIfNeeded(item) {
                                            Toast.makeText(context, "Descargado: ${it.fileName}", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onSaveToGallery = {
                                        downloadIfNeeded(item) { ready ->
                                            scope.launch {
                                                FileManagerEngine.saveToGallery(context.applicationContext, asManagedEntry(ready))
                                                    .onSuccess { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                                                    .onFailure { err -> Toast.makeText(context, err.message ?: "Error al guardar.", Toast.LENGTH_SHORT).show() }
                                            }
                                        }
                                    },
                                    onSaveToDownloads = {
                                        downloadIfNeeded(item) { ready ->
                                            scope.launch {
                                                FileManagerEngine.saveToDownloads(context.applicationContext, asManagedEntry(ready))
                                                    .onSuccess { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                                                    .onFailure { err -> Toast.makeText(context, err.message ?: "Error al guardar.", Toast.LENGTH_SHORT).show() }
                                            }
                                        }
                                    },
                                    onShare = {
                                        downloadIfNeeded(item) { ready ->
                                            TeleDriveFileOpener.share(context, ready)
                                                .onFailure { err -> Toast.makeText(context, err.message ?: "No se pudo compartir.", Toast.LENGTH_SHORT).show() }
                                        }
                                    },
                                    onOpenExternal = {
                                        downloadIfNeeded(item) { ready ->
                                            TeleDriveFileOpener.openExternal(context, ready)
                                                .onFailure { err -> Toast.makeText(context, err.message ?: "No hay app compatible.", Toast.LENGTH_SHORT).show() }
                                        }
                                    },
                                    onProperties = { propertiesItem = item },
                                    onDelete = { pendingDelete = item },
                                )
                            },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    }
                }
            }
        }
    }

    previewItem?.let { item ->
        TeleDrivePreviewDialog(
            item = item,
            onDismiss = { previewItem = null },
            onOpenExternal = {
                TeleDriveFileOpener.openExternal(context, item)
                    .onFailure { Toast.makeText(context, it.message ?: "Sin app compatible.", Toast.LENGTH_SHORT).show() }
            },
            onShare = {
                TeleDriveFileOpener.share(context, item)
                    .onFailure { Toast.makeText(context, it.message ?: "No se pudo compartir.", Toast.LENGTH_SHORT).show() }
            },
        )
    }

    propertiesItem?.let { item ->
        val exp = item.explorer
        val dateStr = remember(exp.dateMs) {
            if (exp.dateMs > 0L) SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(exp.dateMs)) else "—"
        }
        AlertDialog(
            onDismissRequest = { propertiesItem = null },
            title = { Text(exp.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tipo: ${exp.category.label} (${exp.mimeType})", style = MaterialTheme.typography.bodySmall)
                    Text("Tamaño: ${TeleDriveValidators.formatBytes(exp.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                    Text("Origen: ${exp.originLabel.ifBlank { exp.source.label }}", style = MaterialTheme.typography.bodySmall)
                    Text("Fecha: $dateStr", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Estado: ${if (item.isReadyLocally) "Disponible sin conexión" else "En la nube (TeleDrive)"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { propertiesItem = null }) { Text("Cerrar") }
            },
        )
    }

    pendingDelete?.let { target ->
        val entry = target.localEntry
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Eliminar archivo local") },
            text = { Text("¿Eliminar «${target.explorer.fileName}» de la memoria local de la app? No se borra de Telegram.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        if (entry != null) {
                            scope.launch {
                                FileManagerEngine.deleteEntries(context.applicationContext, listOf(entry))
                                    .onSuccess {
                                        Toast.makeText(context, "Archivo eliminado.", Toast.LENGTH_SHORT).show()
                                        refreshTick++
                                    }
                                    .onFailure {
                                        Toast.makeText(context, it.message ?: "No se pudo eliminar.", Toast.LENGTH_SHORT).show()
                                    }
                            }
                        }
                    },
                ) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun GalleryGridCard(
    item: GalleryMediaItem,
    menuExpanded: Boolean,
    onOpen: () -> Unit,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    menuContent: @Composable () -> Unit,
) {
    val thumbPath = item.explorer.thumbnailLocalPath.ifBlank {
        if (item.isReadyLocally && !item.isVideo) item.explorer.localPath else ""
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.92f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (thumbPath.isNotBlank() && File(thumbPath).exists()) {
                AsyncImage(
                    model = File(thumbPath),
                    contentDescription = item.explorer.fileName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (item.isVideo) Icons.Outlined.Videocam else Icons.Outlined.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }

            if (item.isVideo) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.58f),
                    modifier = Modifier.align(Alignment.Center).size(40.dp),
                ) {
                    Icon(
                        Icons.Outlined.PlayArrow,
                        contentDescription = "Reproducir video",
                        tint = Color.White,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }

            // Bottom gradient + clean filename + source indicator
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                        ),
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        when {
                            item.isCloud && item.isReadyLocally -> Icons.Outlined.CloudDone
                            item.isCloud -> Icons.Outlined.Cloud
                            else -> Icons.Outlined.Image
                        },
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = item.explorer.fileName,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 3-dot overflow button preserving 48.dp touch target
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = onToggleMenu) {
                    Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = "Opciones de ${item.explorer.fileName}",
                            tint = Color.White,
                            modifier = Modifier.padding(4.dp).size(18.dp),
                        )
                    }
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = onDismissMenu) {
                    menuContent()
                }
            }
        }
    }
}

@Composable
private fun GalleryListRow(
    item: GalleryMediaItem,
    menuExpanded: Boolean,
    onOpen: () -> Unit,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    menuContent: @Composable () -> Unit,
) {
    val thumbPath = item.explorer.thumbnailLocalPath.ifBlank {
        if (item.isReadyLocally && !item.isVideo) item.explorer.localPath else ""
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbPath.isNotBlank() && File(thumbPath).exists()) {
                AsyncImage(
                    model = File(thumbPath),
                    contentDescription = item.explorer.fileName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    if (item.isVideo) Icons.Outlined.Videocam else Icons.Outlined.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.explorer.fileName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${TeleDriveValidators.formatBytes(item.explorer.sizeBytes)} · ${item.explorer.originLabel.ifBlank { item.explorer.source.label }}" +
                    if (item.isCloud && !item.isReadyLocally) " · Nube" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            IconButton(onClick = onToggleMenu) {
                Icon(
                    Icons.Outlined.MoreVert,
                    contentDescription = "Opciones de ${item.explorer.fileName}",
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = onDismissMenu) {
                menuContent()
            }
        }
    }
}

@Composable
private fun GalleryItemMenu(
    item: GalleryMediaItem,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onSaveToGallery: () -> Unit,
    onSaveToDownloads: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(if (item.isVideo) "Reproducir" else "Ver foto") },
        leadingIcon = { Icon(if (item.isVideo) Icons.Outlined.PlayArrow else Icons.Outlined.Image, contentDescription = null) },
        onClick = { onDismiss(); onOpen() },
    )
    if (item.isCloud && !item.isReadyLocally) {
        DropdownMenuItem(
            text = { Text("Descargar de TeleDrive") },
            leadingIcon = { Icon(Icons.Outlined.CloudDownload, contentDescription = null) },
            onClick = { onDismiss(); onDownload() },
        )
    }
    DropdownMenuItem(
        text = { Text("Guardar en la galería") },
        leadingIcon = { Icon(Icons.Outlined.SaveAlt, contentDescription = null) },
        onClick = { onDismiss(); onSaveToGallery() },
    )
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
    DropdownMenuItem(
        text = { Text("Abrir con…") },
        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
        onClick = { onDismiss(); onOpenExternal() },
    )
    DropdownMenuItem(
        text = { Text("Propiedades") },
        leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
        onClick = { onDismiss(); onProperties() },
    )
    if (item.localEntry != null && !item.localEntry.readOnly) {
        DropdownMenuItem(
            text = { Text("Eliminar local", color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); onDelete() },
        )
    }
}
