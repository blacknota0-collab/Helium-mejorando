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
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import com.example.data.teledrive.TdAuthState
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TdLibStatusSnapshot
import com.example.data.teledrive.TeleDriveCachedFileEntity
import com.example.data.teledrive.TeleDriveDrivePrefs
import com.example.data.teledrive.TeleDriveFileOpener
import com.example.data.teledrive.TeleDriveFolderEntity
import com.example.data.teledrive.TeleDrivePaths
import com.example.data.teledrive.TeleDriveSearchMatcher
import com.example.data.teledrive.TeleDriveSection
import com.example.data.teledrive.TeleDriveValidators
import com.example.data.teledrive.TeleDriveVirtualFolderEntity
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun TeleDriveDriveView(
    section: TeleDriveSection,
    searchQuery: String,
    tdStatus: TdLibStatusSnapshot,
    folders: List<TeleDriveFolderEntity>,
    virtualFolders: List<TeleDriveVirtualFolderEntity>,
    cachedRecentFiles: List<TeleDriveCachedFileEntity>,
    starredIds: Set<String>,
    trashedIds: Set<String>,
    movedPaths: Map<String, String>,
    isGridView: Boolean,
    onToggleGrid: () -> Unit,
    onToggleStar: (String) -> Unit,
    onMoveToTrash: (String) -> Unit,
    onRestoreFromTrash: (String) -> Unit,
    onEmptyTrash: () -> Unit,
    onMoveToFolder: (String, String) -> Unit,
    onSelectFolder: (TeleDriveFolderEntity) -> Unit,
    onGoToConnect: () -> Unit,
    onCreateVirtualFolder: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tdManager = remember { TdLibClientManager.shared }

    var selectedCategory by remember { mutableStateOf(ExplorerFileCategory.ALL) }
    var sortOrder by remember { mutableStateOf(ExplorerSort.DATE_DESC) }
    var showSortMenu by remember { mutableStateOf(false) }
    var currentFolderPath by remember(tdStatus.selectedFolderChatId, section) { mutableStateOf("") }
    var remoteItems by remember { mutableStateOf<List<ExplorerFileItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val downloadProgress = remember { mutableStateMapOf<Int, Int>() }
    var previewItem by remember { mutableStateOf<ExplorerFileItem?>(null) }
    var moveTarget by remember { mutableStateOf<ExplorerFileItem?>(null) }

    val selectableFolders = remember(folders) {
        folders.filter { it.chatId != TdLibClientManager.TELEGRAM_SERVICE_CHAT_ID }
            .sortedWith(
                compareByDescending<TeleDriveFolderEntity> { it.title == "Mensajes guardados" }
                    .thenBy { it.title.lowercase(Locale.ROOT) },
            )
    }
    val folderTitleById = remember(folders) { folders.associate { it.chatId to it.title } }

    val cachedAsExplorer = remember(cachedRecentFiles, folderTitleById, movedPaths) {
        cachedRecentFiles.map { row ->
            val localOk = row.isDownloaded && row.localPath.isNotBlank() && File(row.localPath).exists()
            val cat = runCatching { ExplorerFileCategory.valueOf(row.category) }
                .getOrElse { ExplorerFileCategory.classify(row.fileName, row.mimeType) }
            val effectiveFolder = movedPaths[row.id] ?: row.folderPath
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
                folderPath = effectiveFolder,
                category = cat,
                localPath = if (localOk) row.localPath else "",
                isDownloaded = localOk,
                thumbnailLocalPath = row.thumbnailLocalPath.takeIf { it.isNotBlank() && File(it).exists() }.orEmpty(),
                originLabel = folderTitleById[row.chatId].orEmpty().ifBlank { "TeleDrive" },
                isDangerousExtension = com.example.data.video.AdAndResourceBlocker.isDangerousExtension("https://local.invalid/${row.fileName}"),
            )
        }
    }

    fun loadChannel(chatId: Long) {
        if (chatId == 0L || tdStatus.authState != TdAuthState.READY) return
        scope.launch {
            isLoading = true
            feedback = null
            tdManager.listChannelFiles(chatId, fromMessageId = 0L, limit = 50, context = context)
                .onSuccess { (items, _) -> remoteItems = items }
                .onFailure { feedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) }
            isLoading = false
        }
    }

    fun syncRecent() {
        if (tdStatus.authState != TdAuthState.READY || selectableFolders.isEmpty()) return
        scope.launch {
            isLoading = true
            feedback = "Sincronizando nube…"
            tdManager.syncRecentCloudFiles(context, selectableFolders) { status -> feedback = status }
                .onSuccess { count ->
                    feedback = if (count > 0) "Índice actualizado ($count archivos)." else "Todo al día."
                }
                .onFailure { feedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) }
            isLoading = false
        }
    }

    LaunchedEffect(section, tdStatus.selectedFolderChatId, tdStatus.authState) {
        if (tdStatus.authState == TdAuthState.READY) {
            if (section == TeleDriveSection.RECENT && cachedRecentFiles.isEmpty() && selectableFolders.isNotEmpty()) {
                syncRecent()
            } else if (section == TeleDriveSection.DRIVE && tdStatus.selectedFolderChatId != 0L) {
                loadChannel(tdStatus.selectedFolderChatId)
            }
        }
    }

    val allMerged = remember(remoteItems, cachedAsExplorer, movedPaths) {
        val combined = remoteItems.map { it.copy(folderPath = movedPaths[it.id] ?: it.folderPath) } + cachedAsExplorer
        com.example.data.teledrive.TeleDriveFileDedup.deduplicate(combined)
    }

    val allVirtualPaths = remember(virtualFolders, allMerged) {
        val paths = linkedSetOf<String>()
        virtualFolders.forEach { paths += TeleDrivePaths.normalizePath(it.fullPath) }
        allMerged.forEach { item ->
            if (item.folderPath.isNotBlank()) {
                val segs = item.folderPath.split('/')
                for (i in segs.indices) paths += segs.take(i + 1).joinToString("/")
            }
        }
        paths.filter { it.isNotEmpty() }.sorted()
    }

    val visibleSubfolders = remember(allVirtualPaths, currentFolderPath, section, searchQuery) {
        if (section != TeleDriveSection.DRIVE || searchQuery.isNotBlank()) {
            emptyList()
        } else {
            val clean = TeleDrivePaths.normalizePath(currentFolderPath)
            allVirtualPaths.filter { p -> p.substringBeforeLast('/', "") == clean }
        }
    }

    val visibleItems = remember(
        section,
        allMerged,
        starredIds,
        trashedIds,
        tdStatus.selectedFolderChatId,
        currentFolderPath,
        selectedCategory,
        searchQuery,
        sortOrder,
    ) {
        val scoped = when (section) {
            TeleDriveSection.TRASH -> allMerged.filter { it.id in trashedIds }
            TeleDriveSection.STARRED -> allMerged.filter { it.id in starredIds && it.id !in trashedIds }
            TeleDriveSection.RECENT -> allMerged.filter { it.id !in trashedIds }
            else -> allMerged.filter {
                it.id !in trashedIds &&
                    (tdStatus.selectedFolderChatId == 0L || it.chatId == tdStatus.selectedFolderChatId)
            }
        }
        val cleanCur = TeleDrivePaths.normalizePath(currentFolderPath)
        val filtered = scoped.filter { item ->
            val inFolder = section != TeleDriveSection.DRIVE ||
                searchQuery.isNotBlank() ||
                selectedCategory != ExplorerFileCategory.ALL ||
                cleanCur.isEmpty() ||
                TeleDrivePaths.normalizePath(item.folderPath) == cleanCur
            val catOk = selectedCategory == ExplorerFileCategory.ALL || item.category == selectedCategory
            val qOk = TeleDriveSearchMatcher.matches(item, searchQuery)
            inFolder && catOk && qOk
        }
        when (sortOrder) {
            ExplorerSort.DATE_DESC -> filtered.sortedByDescending { it.dateMs }
            ExplorerSort.NAME_ASC -> filtered.sortedBy { it.fileName.lowercase(Locale.ROOT) }
            ExplorerSort.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
        }
    }

    fun triggerDownload(item: ExplorerFileItem, openAfter: Boolean) {
        if (item.isDownloaded && item.localPath.isNotBlank()) {
            if (openAfter) previewItem = item
            return
        }
        if (item.fileId == 0) {
            feedback = "Pulsa Actualizar para vincular la descarga desde Telegram."
            return
        }
        if (downloadProgress.containsKey(item.fileId)) return
        downloadProgress[item.fileId] = 1
        scope.launch {
            tdManager.downloadFile(item.fileId, priority = 24, onProgress = { pct -> downloadProgress[item.fileId] = pct })
                .onSuccess { localPath ->
                    downloadProgress.remove(item.fileId)
                    val updated = item.copy(
                        localPath = localPath,
                        isDownloaded = true,
                        thumbnailLocalPath = if (item.category == ExplorerFileCategory.PHOTO) localPath else item.thumbnailLocalPath,
                    )
                    remoteItems = remoteItems.map { if (it.id == item.id) updated else it }
                    feedback = "Descargado: ${item.fileName}"
                    if (openAfter) previewItem = updated
                }
                .onFailure {
                    downloadProgress.remove(item.fileId)
                    feedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty())
                }
        }
    }

    // Disconnected hero banner matching senapati484/teledrive polish
    if (tdStatus.authState != TdAuthState.READY && allMerged.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Outlined.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    "Tu nube privada en Telegram",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Conecta tu cuenta para explorar canales, carpetas, destacados, vista previa de código/CSV y descargas seguras.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onGoToConnect, modifier = Modifier.testTag("teledrive_connect_hero_btn")) {
                    Text("Conectar cuenta")
                }
            }
        }
        return
    }

    // Channel pills in DRIVE mode
    if (section == TeleDriveSection.DRIVE && selectableFolders.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            selectableFolders.forEach { folder ->
                FilterChip(
                    selected = tdStatus.selectedFolderChatId == folder.chatId,
                    onClick = {
                        onSelectFolder(folder)
                        currentFolderPath = ""
                    },
                    label = { Text(folder.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }

    // Breadcrumb + action bar (Sort, List/Grid, Sync, Empty Trash)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val rootLabel = if (section == TeleDriveSection.DRIVE) {
                tdStatus.selectedFolderTitle.ifBlank { "Mi Unidad" }
            } else {
                section.label
            }
            Text(
                text = rootLabel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { currentFolderPath = "" },
            )
            if (section == TeleDriveSection.DRIVE && currentFolderPath.isNotBlank()) {
                val segs = currentFolderPath.split('/')
                segs.forEachIndexed { idx, seg ->
                    Text(" › ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val target = segs.take(idx + 1).joinToString("/")
                    Text(
                        text = seg,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (idx == segs.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.clickable { currentFolderPath = target },
                    )
                }
            }
        }

        if (section == TeleDriveSection.TRASH && visibleItems.isNotEmpty()) {
            IconButton(onClick = onEmptyTrash, modifier = Modifier.testTag("td_empty_trash_btn")) {
                Icon(Icons.Outlined.DeleteSweep, contentDescription = "Vaciar papelera", tint = MaterialTheme.colorScheme.error)
            }
        }

        Box {
            IconButton(onClick = { showSortMenu = true }) {
                Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Ordenar")
            }
            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                ExplorerSort.entries.forEach { opt ->
                    DropdownMenuItem(
                        text = { Text(opt.label) },
                        onClick = { sortOrder = opt; showSortMenu = false },
                    )
                }
            }
        }
        IconButton(onClick = onToggleGrid, modifier = Modifier.testTag("td_toggle_grid_btn")) {
            Icon(
                imageVector = if (isGridView) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                contentDescription = if (isGridView) "Vista lista" else "Vista cuadrícula",
            )
        }
        IconButton(
            onClick = {
                if (section == TeleDriveSection.DRIVE && tdStatus.selectedFolderChatId != 0L) {
                    loadChannel(tdStatus.selectedFolderChatId)
                } else {
                    syncRecent()
                }
            },
            modifier = Modifier.testTag("td_sync_btn"),
        ) {
            Icon(Icons.Outlined.Refresh, contentDescription = "Sincronizar")
        }
    }

    // Category filter pills
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ExplorerFileCategory.entries.forEach { cat ->
            FilterChip(
                selected = selectedCategory == cat,
                onClick = { selectedCategory = cat },
                label = { Text(cat.label, maxLines = 1) },
            )
        }
    }

    if (isLoading) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    if (!feedback.isNullOrBlank()) {
        Text(
            text = feedback!!,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }

    // Subfolders section (Google Drive / senapati484/teledrive style)
    if (visibleSubfolders.isNotEmpty()) {
        Text(
            text = "Carpetas",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            visibleSubfolders.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { fullPath ->
                        val name = fullPath.substringAfterLast('/')
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { currentFolderPath = fullPath },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    // Empty state
    if (visibleItems.isEmpty() && visibleSubfolders.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = when (section) {
                        TeleDriveSection.STARRED -> Icons.Outlined.StarOutline
                        TeleDriveSection.TRASH -> Icons.Outlined.DeleteOutline
                        else -> Icons.Outlined.Folder
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = when {
                        searchQuery.isNotBlank() -> "Sin resultados para «$searchQuery»"
                        section == TeleDriveSection.STARRED -> "No tienes archivos destacados aún."
                        section == TeleDriveSection.TRASH -> "La papelera está vacía."
                        else -> "No hay archivos en esta vista."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (section == TeleDriveSection.RECENT || section == TeleDriveSection.DRIVE) {
                    TextButton(onClick = { syncRecent() }) { Text("Sincronizar ahora") }
                }
            }
        }
    } else if (isGridView) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cols = if (maxWidth >= 560.dp) 3 else 2
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                visibleItems.chunked(cols).forEach { rowItems ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowItems.forEach { item ->
                            DriveFileGridCard(
                                item = item,
                                isStarred = item.id in starredIds,
                                inTrash = section == TeleDriveSection.TRASH,
                                progressPct = downloadProgress[item.fileId],
                                onTap = { triggerDownload(item, openAfter = true) },
                                onToggleStar = { onToggleStar(item.id) },
                                onMove = { moveTarget = item },
                                onShare = {
                                    if (item.isDownloaded && item.localPath.isNotBlank()) {
                                        TeleDriveFileOpener.share(context, item)
                                            .onFailure { feedback = it.message }
                                    } else {
                                        triggerDownload(item, openAfter = false)
                                    }
                                },
                                onProperties = { previewItem = item },
                                onTrashOrRestore = {
                                    if (section == TeleDriveSection.TRASH) onRestoreFromTrash(item.id)
                                    else onMoveToTrash(item.id)
                                },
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
            visibleItems.forEach { item ->
                DriveFileListRow(
                    item = item,
                    isStarred = item.id in starredIds,
                    inTrash = section == TeleDriveSection.TRASH,
                    progressPct = downloadProgress[item.fileId],
                    onTap = { triggerDownload(item, openAfter = true) },
                    onToggleStar = { onToggleStar(item.id) },
                    onMove = { moveTarget = item },
                    onShare = {
                        if (item.isDownloaded && item.localPath.isNotBlank()) {
                            TeleDriveFileOpener.share(context, item)
                                .onFailure { feedback = it.message }
                        } else {
                            triggerDownload(item, openAfter = false)
                        }
                    },
                    onProperties = { previewItem = item },
                    onTrashOrRestore = {
                        if (section == TeleDriveSection.TRASH) onRestoreFromTrash(item.id)
                        else onMoveToTrash(item.id)
                    },
                )
            }
        }
    }

    previewItem?.let { item ->
        TeleDrivePreviewDialog(
            item = item,
            onDismiss = { previewItem = null },
            onOpenExternal = {
                if (item.localPath.isNotBlank()) {
                    TeleDriveFileOpener.openExternal(context, item)
                        .onFailure { feedback = it.message }
                }
            },
            onShare = {
                if (item.localPath.isNotBlank()) {
                    TeleDriveFileOpener.share(context, item)
                        .onFailure { feedback = it.message }
                }
            },
        )
    }

    moveTarget?.let { item ->
        MoveToFolderDialog(
            fileName = item.fileName,
            availablePaths = allVirtualPaths,
            currentPath = item.folderPath,
            onDismiss = { moveTarget = null },
            onSelectPath = { dest ->
                onMoveToFolder(item.id, dest)
                moveTarget = null
                feedback = if (dest.isBlank()) "Movido a raíz." else "Movido a $dest."
            },
            onCreateFolder = { name ->
                onCreateVirtualFolder(name)
            },
        )
    }
}

@Composable
private fun DriveFileGridCard(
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
private fun DriveFileListRow(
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
private fun DriveItemOverflowMenu(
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
private fun MoveToFolderDialog(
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

private fun driveIcon(category: ExplorerFileCategory): ImageVector = when (category) {
    ExplorerFileCategory.PHOTO -> Icons.Outlined.Image
    ExplorerFileCategory.VIDEO -> Icons.Outlined.VideoFile
    ExplorerFileCategory.AUDIO -> Icons.Outlined.AudioFile
    ExplorerFileCategory.ARCHIVE -> Icons.Outlined.FolderZip
    ExplorerFileCategory.DOCUMENT -> Icons.Outlined.Description
    else -> Icons.AutoMirrored.Outlined.InsertDriveFile
}
