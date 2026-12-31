package com.example.ui.screens.teledrive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.security.NetworkShield
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.ExplorerSort
import com.example.data.teledrive.ExplorerSource
import com.example.data.teledrive.LocalAppFilesScanner
import com.example.data.teledrive.TdAuthState
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TdLibStatusSnapshot
import com.example.data.teledrive.TeleDriveCachedFileEntity
import com.example.data.teledrive.TeleDriveFileOpener
import com.example.data.teledrive.TeleDriveFolderEntity
import com.example.data.teledrive.TeleDrivePaths
import com.example.data.teledrive.TeleDriveSearchMatcher
import com.example.data.teledrive.TeleDriveValidators
import com.example.data.teledrive.TeleDriveVirtualFolderEntity
import com.example.ui.theme.LocalChatColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun TeleDriveExplorerTab(
    tdStatus: TdLibStatusSnapshot,
    folders: List<TeleDriveFolderEntity>,
    virtualFolders: List<TeleDriveVirtualFolderEntity>,
    cachedRecentFiles: List<TeleDriveCachedFileEntity>,
    onSelectFolder: (TeleDriveFolderEntity) -> Unit,
    onGoToUploadTab: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extra = LocalChatColors.current
    val tdManager = remember { TdLibClientManager.shared }

    val selectableFolders = remember(folders) {
        folders.filter { it.chatId != TdLibClientManager.TELEGRAM_SERVICE_CHAT_ID }
            .sortedWith(
                compareByDescending<TeleDriveFolderEntity> { it.title == "Mensajes guardados" }
                    .thenBy { it.title.lowercase(Locale.ROOT) },
            )
    }

    var source by remember {
        mutableStateOf(
            if (tdStatus.authState == TdAuthState.READY) ExplorerSource.TELEDRIVE else ExplorerSource.APP_LOCAL,
        )
    }
    var showRecentCloud by remember { mutableStateOf(true) }
    var isGridView by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(ExplorerFileCategory.ALL) }
    var sortOrder by remember { mutableStateOf(ExplorerSort.DATE_DESC) }
    var showSortMenu by remember { mutableStateOf(false) }
    var currentFolderPath by remember(tdStatus.selectedFolderChatId, source, showRecentCloud) { mutableStateOf("") }

    var remoteItems by remember { mutableStateOf<List<ExplorerFileItem>>(emptyList()) }
    var localItems by remember { mutableStateOf<List<ExplorerFileItem>>(emptyList()) }
    var nextFromMessageId by remember { mutableStateOf(0L) }
    var hasMoreRemote by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var explorerFeedback by remember { mutableStateOf<String?>(null) }
    val downloadProgress = remember { mutableStateMapOf<Int, Int>() }
    var previewItem by remember { mutableStateOf<ExplorerFileItem?>(null) }

    val folderTitleById = remember(folders) { folders.associate { it.chatId to it.title } }
    val cachedItemsAsExplorer = remember(cachedRecentFiles, folderTitleById) {
        cachedRecentFiles.map { row ->
            val localOk = row.isDownloaded && row.localPath.isNotBlank() && File(row.localPath).exists()
            val cat = runCatching { ExplorerFileCategory.valueOf(row.category) }
                .getOrElse { ExplorerFileCategory.classify(row.fileName, row.mimeType) }
            ExplorerFileItem(
                id = row.id,
                source = ExplorerSource.TELEDRIVE,
                chatId = row.chatId,
                messageId = row.messageId,
                fileId = row.fileId,
                fileName = row.fileName,
                mimeType = row.mimeType,
                sizeBytes = row.sizeBytes,
                dateMs = if (row.dateMs > 0L) row.dateMs else row.cachedAtMs,
                caption = row.caption,
                folderPath = row.folderPath,
                category = cat,
                localPath = if (localOk) row.localPath else "",
                isDownloaded = localOk,
                thumbnailLocalPath = row.thumbnailLocalPath.takeIf { it.isNotBlank() && File(it).exists() }.orEmpty(),
                originLabel = folderTitleById[row.chatId].orEmpty().ifBlank { "TeleDrive" },
                isDangerousExtension = com.example.data.video.AdAndResourceBlocker.isDangerousExtension("https://local.invalid/${row.fileName}"),
            )
        }
    }

    fun loadLocal() {
        scope.launch {
            isLoading = true
            localItems = withContext(Dispatchers.IO) { LocalAppFilesScanner.scan(context) }
            isLoading = false
        }
    }

    fun loadRemote(chatId: Long, fromMsgId: Long = 0L, append: Boolean = false) {
        if (chatId == 0L || tdStatus.authState != TdAuthState.READY) return
        scope.launch {
            isLoading = true
            explorerFeedback = null
            tdManager.listChannelFiles(chatId, fromMessageId = fromMsgId, limit = 50, context = context)
                .onSuccess { (items, oldestId) ->
                    remoteItems = if (append) {
                        (remoteItems + items).distinctBy { it.id }
                    } else {
                        items
                    }
                    nextFromMessageId = oldestId
                    hasMoreRemote = oldestId != 0L && items.isNotEmpty()
                }
                .onFailure { err ->
                    explorerFeedback = NetworkShield.scrubSensitiveTokens(err.message.orEmpty())
                }
            isLoading = false
        }
    }

    fun syncAllRecent() {
        if (tdStatus.authState != TdAuthState.READY || selectableFolders.isEmpty()) return
        scope.launch {
            isLoading = true
            explorerFeedback = "Sincronizando recientes en la nube…"
            tdManager.syncRecentCloudFiles(context, selectableFolders) { status ->
                explorerFeedback = status
            }.onSuccess { count ->
                explorerFeedback = if (count > 0) {
                    "Índice actualizado: $count archivos recientes encontrados."
                } else {
                    "Sin archivos recientes nuevos en los canales revisados."
                }
            }.onFailure { err ->
                explorerFeedback = NetworkShield.scrubSensitiveTokens(err.message.orEmpty())
            }
            isLoading = false
        }
    }

    // Load data cleanly when source, mode, or selected channel changes.
    LaunchedEffect(source, showRecentCloud, tdStatus.selectedFolderChatId, tdStatus.authState) {
        if (source == ExplorerSource.APP_LOCAL) {
            loadLocal()
        } else if (tdStatus.authState == TdAuthState.READY) {
            if (showRecentCloud) {
                if (cachedRecentFiles.isEmpty() && selectableFolders.isNotEmpty()) {
                    syncAllRecent()
                }
            } else if (tdStatus.selectedFolderChatId != 0L) {
                loadRemote(tdStatus.selectedFolderChatId, 0L, append = false)
            }
        }
    }

    // Merge local Room folders with [TD:ruta] folders discovered in Telegram captions.
    val discoveredFolders = remember(remoteItems, virtualFolders, currentFolderPath, source, showRecentCloud) {
        if (source != ExplorerSource.TELEDRIVE || showRecentCloud) {
            emptyList()
        } else {
            val allPaths = linkedSetOf<String>()
            virtualFolders.forEach { allPaths += TeleDrivePaths.normalizePath(it.fullPath) }
            remoteItems.forEach { item ->
                if (item.folderPath.isNotBlank()) {
                    val segs = item.folderPath.split('/')
                    for (i in segs.indices) {
                        allPaths += segs.take(i + 1).joinToString("/")
                    }
                }
            }
            val cleanCurrent = TeleDrivePaths.normalizePath(currentFolderPath)
            allPaths.filter { p ->
                p.isNotEmpty() && p.substringBeforeLast('/', "") == cleanCurrent
            }.sorted()
        }
    }

    val activeItems = remember(
        source,
        showRecentCloud,
        remoteItems,
        cachedItemsAsExplorer,
        localItems,
        currentFolderPath,
        selectedCategory,
        searchQuery,
        sortOrder,
    ) {
        val base = when {
            source == ExplorerSource.APP_LOCAL -> localItems
            showRecentCloud || searchQuery.isNotBlank() -> {
                (remoteItems + cachedItemsAsExplorer).distinctBy {
                    "${it.chatId}_${it.fileName}_${it.sizeBytes}"
                }
            }
            else -> remoteItems
        }
        val cleanCurrent = TeleDrivePaths.normalizePath(currentFolderPath)
        val hasQuery = searchQuery.isNotBlank()
        val filtered = base.filter { item ->
            val folderOk = source == ExplorerSource.APP_LOCAL ||
                showRecentCloud ||
                hasQuery ||
                selectedCategory != ExplorerFileCategory.ALL ||
                cleanCurrent.isEmpty() ||
                TeleDrivePaths.normalizePath(item.folderPath) == cleanCurrent
            val catOk = selectedCategory == ExplorerFileCategory.ALL || item.category == selectedCategory
            val queryOk = TeleDriveSearchMatcher.matches(item, searchQuery)
            folderOk && catOk && queryOk
        }
        when (sortOrder) {
            ExplorerSort.DATE_DESC -> filtered.sortedByDescending { it.dateMs }
            ExplorerSort.NAME_ASC -> filtered.sortedBy { it.fileName.lowercase(Locale.ROOT) }
            ExplorerSort.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
        }
    }

    fun downloadAndMaybePreview(item: ExplorerFileItem, openAfter: Boolean) {
        if (item.source == ExplorerSource.APP_LOCAL || (item.isDownloaded && item.localPath.isNotBlank())) {
            if (openAfter) previewItem = item
            return
        }
        if (item.fileId == 0) {
            explorerFeedback = "Pulsa Actualizar en este canal para enlazar la descarga desde Telegram."
            return
        }
        if (downloadProgress.containsKey(item.fileId)) return
        downloadProgress[item.fileId] = 0
        scope.launch {
            tdManager.downloadFile(
                fileId = item.fileId,
                priority = 24,
                onProgress = { pct -> downloadProgress[item.fileId] = pct },
            ).onSuccess { localPath ->
                downloadProgress.remove(item.fileId)
                val updated = item.copy(
                    localPath = localPath,
                    isDownloaded = true,
                    thumbnailLocalPath = if (item.category == ExplorerFileCategory.PHOTO) localPath else item.thumbnailLocalPath,
                )
                remoteItems = remoteItems.map { if (it.id == item.id) updated else it }
                explorerFeedback = "Descargado: ${item.fileName}"
                if (openAfter) previewItem = updated
            }.onFailure { err ->
                downloadProgress.remove(item.fileId)
                explorerFeedback = NetworkShield.scrubSensitiveTokens(err.message.orEmpty())
            }
        }
    }

    // Source selector (TeleDrive vs App local)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        ExplorerSource.entries.forEachIndexed { idx, entry ->
            SegmentedButton(
                selected = source == entry,
                onClick = { source = entry },
                shape = SegmentedButtonDefaults.itemShape(index = idx, count = ExplorerSource.entries.size),
                modifier = Modifier.testTag("teledrive_source_${entry.name.lowercase(Locale.ROOT)}"),
            ) {
                Text(entry.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    // Channel selector strip when browsing TeleDrive
    if (source == ExplorerSource.TELEDRIVE) {
        if (tdStatus.authState != TdAuthState.READY) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, extra.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Conecta Telegram para ver tu nube", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Mientras tanto puedes explorar «App local» para ver tus imágenes IA, fotos y documentos guardados en el dispositivo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onGoToUploadTab, modifier = Modifier.testTag("teledrive_go_connect_button")) {
                        Text("Ir a conectar")
                    }
                }
            }
            return
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = showRecentCloud,
                onClick = {
                    showRecentCloud = true
                    currentFolderPath = ""
                },
                leadingIcon = { Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Recientes", maxLines = 1) },
                modifier = Modifier.testTag("explorer_channel_recientes"),
            )
            selectableFolders.forEach { folder ->
                FilterChip(
                    selected = !showRecentCloud && tdStatus.selectedFolderChatId == folder.chatId,
                    onClick = {
                        showRecentCloud = false
                        onSelectFolder(folder)
                        currentFolderPath = ""
                    },
                    label = { Text(folder.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.testTag("explorer_channel_${folder.chatId}"),
                )
            }
        }
    }

    // Search + toolbar (Grid/List, Sort, Refresh) inspired by MaterialFiles + TeleDrive local index
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it.take(64) },
            placeholder = { Text("Nombre o .ext (.jpg, .mp4, .exe)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }, modifier = Modifier.testTag("explorer_search_clear")) {
                        Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda", modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.weight(1f).testTag("explorer_search_input"),
        )
        Box {
            IconButton(onClick = { showSortMenu = true }, modifier = Modifier.testTag("explorer_sort_button")) {
                Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Ordenar")
            }
            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                ExplorerSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            sortOrder = option
                            showSortMenu = false
                        },
                    )
                }
            }
        }
        IconButton(
            onClick = { isGridView = !isGridView },
            modifier = Modifier.testTag("explorer_view_toggle"),
        ) {
            Icon(
                if (isGridView) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                contentDescription = if (isGridView) "Vista de lista" else "Vista de cuadrícula",
            )
        }
        IconButton(
            onClick = {
                if (source == ExplorerSource.APP_LOCAL) loadLocal()
                else if (showRecentCloud) syncAllRecent()
                else loadRemote(tdStatus.selectedFolderChatId, 0L, append = false)
            },
            modifier = Modifier.testTag("explorer_refresh_button"),
        ) {
            Icon(Icons.Outlined.Refresh, contentDescription = "Actualizar")
        }
    }

    // Quick extension filter chips (.jpg, .png, .mp4, .txt, .exe, .zip, etc.)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TeleDriveSearchMatcher.quickExtensions.forEach { ext ->
            val active = searchQuery.trim().lowercase(Locale.ROOT).split(Regex("[\\s,;]+")).contains(ext)
            FilterChip(
                selected = active,
                onClick = {
                    searchQuery = if (active) {
                        searchQuery.trim().split(Regex("[\\s,;]+"))
                            .filterNot { it.equals(ext, ignoreCase = true) }
                            .joinToString(" ")
                    } else {
                        ext
                    }
                },
                label = { Text(ext, maxLines = 1) },
                modifier = Modifier.testTag("explorer_ext_${ext.removePrefix(".")}"),
            )
        }
    }

    // Category filter chips
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(
            ExplorerFileCategory.ALL,
            ExplorerFileCategory.PHOTO,
            ExplorerFileCategory.VIDEO,
            ExplorerFileCategory.AUDIO,
            ExplorerFileCategory.ARCHIVE,
            ExplorerFileCategory.DOCUMENT,
        ).forEach { cat ->
            FilterChip(
                selected = selectedCategory == cat,
                onClick = { selectedCategory = cat },
                label = { Text(cat.label, maxLines = 1) },
                modifier = Modifier.testTag("explorer_cat_${cat.name.lowercase(Locale.ROOT)}"),
            )
        }
    }

    // Interactive Breadcrumb bar (MaterialFiles signature)
    if (source == ExplorerSource.TELEDRIVE && !showRecentCloud && tdStatus.selectedFolderChatId != 0L) {
        val segs = remember(currentFolderPath) {
            if (currentFolderPath.isBlank()) emptyList() else currentFolderPath.split('/')
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = segs.isEmpty(),
                onClick = { currentFolderPath = "" },
                leadingIcon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(tdStatus.selectedFolderTitle.ifBlank { "Canal" }, maxLines = 1) },
            )
            segs.forEachIndexed { idx, seg ->
                val target = segs.take(idx + 1).joinToString("/")
                FilterChip(
                    selected = idx == segs.lastIndex,
                    onClick = { currentFolderPath = target },
                    label = { Text(seg, maxLines = 1) },
                )
            }
        }
    }

    if (isLoading) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    if (!explorerFeedback.isNullOrBlank()) {
        Text(explorerFeedback!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }

    // Child subfolders in TeleDrive
    if (source == ExplorerSource.TELEDRIVE && !showRecentCloud && searchQuery.isBlank() && selectedCategory == ExplorerFileCategory.ALL && discoveredFolders.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            discoveredFolders.forEach { folderPath ->
                val displayName = folderPath.substringAfterLast('/')
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth().testTag("explorer_folder_$displayName"),
                    onClick = { currentFolderPath = folderPath },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    // Empty state
    if (!isLoading && activeItems.isEmpty() && discoveredFolders.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extra.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                )
                Text("No hay archivos aquí todavía", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (source == ExplorerSource.TELEDRIVE) {
                        "Sube un archivo desde la pestaña «Subir» o pulsa Actualizar para leer este canal."
                    } else {
                        "Las fotos, imágenes IA, documentos y descargas de TeleDrive aparecerán aquí."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    } else if (activeItems.isNotEmpty()) {
        if (isGridView) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cols = if (maxWidth >= 520.dp) 3 else 2
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    activeItems.chunked(cols).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            rowItems.forEach { item ->
                                ExplorerGridTile(
                                    item = item,
                                    progressPct = downloadProgress[item.fileId],
                                    onTap = { downloadAndMaybePreview(item, openAfter = true) },
                                    onInfo = { previewItem = item },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                activeItems.forEach { item ->
                    ExplorerListRow(
                        item = item,
                        progressPct = downloadProgress[item.fileId],
                        onTap = { downloadAndMaybePreview(item, openAfter = true) },
                        onShare = {
                            if (item.isDownloaded && item.localPath.isNotBlank()) {
                                TeleDriveFileOpener.share(context, item).onFailure {
                                    explorerFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty())
                                }
                            } else {
                                downloadAndMaybePreview(item, openAfter = false)
                            }
                        },
                        onInfo = { previewItem = item },
                    )
                }
            }
        }
    }

    // Safe manual pagination (never auto-loops Telegram requests!)
    if (source == ExplorerSource.TELEDRIVE && !showRecentCloud && hasMoreRemote && tdStatus.selectedFolderChatId != 0L) {
        OutlinedButton(
            onClick = { loadRemote(tdStatus.selectedFolderChatId, nextFromMessageId, append = true) },
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth().testTag("explorer_load_more_button"),
        ) {
            Text("Cargar más archivos")
        }
    }

    previewItem?.let { item ->
        TeleDrivePreviewDialog(
            item = item,
            onDismiss = { previewItem = null },
            onOpenExternal = {
                TeleDriveFileOpener.openExternal(context, item).onFailure {
                    explorerFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty())
                }
            },
            onShare = {
                TeleDriveFileOpener.share(context, item).onFailure {
                    explorerFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty())
                }
            },
        )
    }
}

@Composable
private fun ExplorerGridTile(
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
private fun ExplorerListRow(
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

private fun categoryIcon(cat: ExplorerFileCategory): ImageVector = when (cat) {
    ExplorerFileCategory.PHOTO -> Icons.Outlined.Image
    ExplorerFileCategory.VIDEO -> Icons.Outlined.VideoFile
    ExplorerFileCategory.AUDIO -> Icons.Outlined.AudioFile
    ExplorerFileCategory.ARCHIVE -> Icons.Outlined.FolderZip
    ExplorerFileCategory.DOCUMENT -> Icons.Outlined.Description
    else -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

@Composable
private fun categoryTint(cat: ExplorerFileCategory): Color = when (cat) {
    ExplorerFileCategory.PHOTO -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    ExplorerFileCategory.VIDEO -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
    ExplorerFileCategory.AUDIO -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    ExplorerFileCategory.ARCHIVE -> MaterialTheme.colorScheme.surfaceVariant
    ExplorerFileCategory.DOCUMENT -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
}
