package com.example.ui.screens.files

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.MainActivity
import com.example.R
import com.example.data.files.FileManagerEngine
import com.example.data.files.FileSection
import com.example.data.files.FmBookmark
import com.example.data.files.FmClipboard
import com.example.data.files.FmClipboardMode
import com.example.data.files.FmSafMount
import com.example.data.files.FmSortField
import com.example.data.files.ManagedEntry
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.ExplorerSource
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TeleDriveDatabase
import com.example.data.teledrive.TeleDriveFileStager
import com.example.HeliumApplication
import com.example.data.teledrive.TeleDriveMimeCatalog
import com.example.data.teledrive.TeleDriveSearchMatcher
import com.example.data.teledrive.TeleDriveUploadJobEntity
import com.example.data.teledrive.TeleDriveUploadStatus
import com.example.data.teledrive.db.DriveEntity
import com.example.data.teledrive.db.DriveSyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val fmArchiveExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")
private val fmDocExts = setOf("pdf", "txt", "md", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "json", "xml", "epub")

@Composable
fun FileManagerView(
    onBack: () -> Unit,
    onOpenTeleDrive: () -> Unit,
    onOpenInNeriPlayer: (() -> Unit)? = null,
    onSendTextToLocalAi: ((fileName: String, content: String, sourcePath: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val dao = remember { TeleDriveDatabase.getInstance(context).teleDriveDao() }
    val driveDao = remember(context) { (context.applicationContext as? HeliumApplication)?.driveDao }
    val cloudFolders by dao.observeFolders().collectAsState(initial = emptyList())
    val cloudRecent by dao.observeAllRecentCachedFiles(150).collectAsState(initial = emptyList())
    val trashedDriveEntries by remember(driveDao) {
        driveDao?.observeTrashed() ?: flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val folderNames = remember(cloudFolders) { cloudFolders.associate { it.chatId to it.title } }

    var section by remember { mutableStateOf(FileSection.APP_STORAGE) }
    var currentDirPath by remember { mutableStateOf("") }
    var activeSafMount by remember { mutableStateOf<FmSafMount?>(null) }
    var showHidden by remember { mutableStateOf(FileManagerEngine.loadShowHidden(context)) }
    var bookmarks by remember { mutableStateOf(FileManagerEngine.loadBookmarks(context)) }
    var safMounts by remember { mutableStateOf(FileManagerEngine.loadSafMounts(context)) }
    var storageSummary by remember { mutableStateOf(FileManagerEngine.getStorageSummary(context)) }
    var refreshTick by remember { mutableIntStateOf(0) }

    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeQuickFilter by remember { mutableStateOf<DriveQuickFilter?>(null) }
    var sortField by remember { mutableStateOf(FmSortField.NAME) }
    var sortAsc by remember { mutableStateOf(true) }
    var isGrid by remember { mutableStateOf(false) }

    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var clipboard by remember { mutableStateOf<FmClipboard?>(null) }
    var topMenuOpen by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var fabMenuOpen by remember { mutableStateOf(false) }
    var openItemMenuId by remember { mutableStateOf<String?>(null) }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showGoToDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ManagedEntry?>(null) }
    var compressTargets by remember { mutableStateOf<List<ManagedEntry>?>(null) }
    var deleteTargets by remember { mutableStateOf<List<ManagedEntry>?>(null) }
    var propertiesTarget by remember { mutableStateOf<ManagedEntry?>(null) }
    var previewTarget by remember { mutableStateOf<ManagedEntry?>(null) }
    var actionSheetTarget by remember { mutableStateOf<ManagedEntry?>(null) }

    var rawLocalEntries by remember { mutableStateOf<List<ManagedEntry>>(emptyList()) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var isSyncingCloud by remember { mutableStateOf(false) }
    val downloadProgress = remember { mutableStateMapOf<Int, Int>() }

    val toast: (String) -> Unit = remember(context) {
        { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        safMounts = FileManagerEngine.addSafMount(context, uri)
        val mounted = safMounts.firstOrNull()
        if (mounted != null) {
            activeSafMount = mounted
            section = FileSection.EXTERNAL_SAF
            selectedIds = emptySet()
            refreshTick++
            toast("Almacenamiento añadido: ${mounted.displayName}")
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val dest = if (section == FileSection.APP_STORAGE) currentDirPath else ""
            FileManagerEngine.importUriIntoFolder(context, uri, dest)
                .onSuccess {
                    toast("Importado: ${it.name}")
                    refreshTick++
                }
                .onFailure { toast(it.message ?: "No se pudo importar.") }
        }
    }

    val cloudEntries = remember(cloudRecent, folderNames) {
        cloudRecent.map { e ->
            ManagedEntry(
                id = "cloud_${e.id}",
                name = e.fileName,
                path = e.localPath,
                parentPath = "cloud://${e.chatId}",
                isDirectory = false,
                sizeBytes = e.sizeBytes,
                dateMs = e.dateMs.takeIf { it > 0L } ?: e.cachedAtMs,
                mimeType = e.mimeType,
                isCloud = true,
                isDownloaded = e.isDownloaded && e.localPath.isNotBlank() && File(e.localPath).exists(),
                chatId = e.chatId,
                messageId = e.messageId,
                fileId = e.fileId,
                thumbnailPath = e.thumbnailLocalPath,
                originLabel = folderNames[e.chatId] ?: "TeleDrive",
            )
        }
    }

    LaunchedEffect(section, currentDirPath, activeSafMount, showHidden, refreshTick, bookmarks) {
        rawLocalEntries = withContext(Dispatchers.IO) {
            storageSummary = FileManagerEngine.getStorageSummary(context)
            when (section) {
                FileSection.APP_STORAGE -> FileManagerEngine.listLocalDirectory(context, currentDirPath, showHidden)
                FileSection.EXTERNAL_SAF -> {
                    val uri = activeSafMount?.let { FileManagerEngine.resolveSafTreeUri(it.uriString) }
                    if (uri != null) FileManagerEngine.listSafDirectory(context, uri, showHidden) else emptyList()
                }
                FileSection.TELEDRIVE_CLOUD -> emptyList()
                FileSection.RECENT -> FileManagerEngine.collectAllLocalFiles(context, showHidden)
                FileSection.IMAGES -> FileManagerEngine.collectAllLocalFiles(context, showHidden)
                    .filter { it.mimeType.startsWith("image/", true) }
                FileSection.VIDEOS -> FileManagerEngine.collectAllLocalFiles(context, showHidden)
                    .filter { it.mimeType.startsWith("video/", true) }
                FileSection.AUDIO -> FileManagerEngine.collectAllLocalFiles(context, showHidden)
                    .filter { it.mimeType.startsWith("audio/", true) }
                FileSection.DOCUMENTS -> FileManagerEngine.collectAllLocalFiles(context, showHidden)
                    .filter {
                        val ext = it.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        ext in fmDocExts || it.mimeType.startsWith("text/", true) || it.mimeType == "application/pdf"
                    }
                FileSection.ARCHIVES -> FileManagerEngine.collectAllLocalFiles(context, showHidden)
                    .filter { it.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in fmArchiveExts }
                FileSection.DOWNLOADS -> FileManagerEngine.collectAllLocalFiles(context, showHidden)
                    .filter { it.originLabel == "Descargas TeleDrive" }
                FileSection.BOOKMARKS -> bookmarks.map { bm ->
                    val f = File(bm.path)
                    ManagedEntry(
                        id = "bm_${bm.path}",
                        name = bm.label,
                        path = bm.path,
                        parentPath = "",
                        isDirectory = bm.isSaf || bm.isCloud || f.isDirectory,
                        sizeBytes = if (f.isFile) f.length() else 0L,
                        dateMs = f.lastModified(),
                        isCloud = bm.isCloud,
                        chatId = bm.chatId,
                        safUri = if (bm.isSaf) FileManagerEngine.resolveSafTreeUri(bm.path) else null,
                        originLabel = if (bm.isCloud) "TeleDrive" else if (bm.isSaf) "Externo" else "Favorito",
                    )
                }
                FileSection.TRASH -> emptyList()
            }
        }
    }

    val trashEntries = remember(trashedDriveEntries) {
        trashedDriveEntries.map { row ->
            ManagedEntry(
                id = row.id,
                name = row.name,
                path = row.localPath.orEmpty(),
                parentPath = "",
                isDirectory = row.isFolder,
                sizeBytes = row.sizeBytes,
                dateMs = row.updatedAtMs,
                mimeType = row.mimeType,
                isCloud = row.syncStatus == DriveSyncStatus.SYNCED,
                isDownloaded = !row.localPath.isNullOrBlank() && File(row.localPath).exists(),
                originLabel = "Papelera",
            )
        }
    }

    val displayedEntries by remember(rawLocalEntries, cloudEntries, trashEntries, section, searchQuery, sortField, sortAsc) {
        derivedStateOf {
            val base = when (section) {
                FileSection.TELEDRIVE_CLOUD -> cloudEntries
                FileSection.RECENT -> (rawLocalEntries + cloudEntries).sortedByDescending { it.dateMs }
                FileSection.TRASH -> trashEntries
                else -> rawLocalEntries
            }
            val filtered = if (searchQuery.isBlank()) base else base.filter { entry ->
                if (entry.isDirectory) {
                    entry.name.contains(searchQuery.trim(), ignoreCase = true)
                } else {
                    TeleDriveSearchMatcher.matches(
                        ExplorerFileItem(
                            id = entry.id,
                            source = if (entry.isCloud) ExplorerSource.TELEDRIVE else ExplorerSource.APP_LOCAL,
                            fileName = entry.name,
                            mimeType = entry.mimeType,
                            sizeBytes = entry.sizeBytes,
                            dateMs = entry.dateMs,
                            category = ExplorerFileCategory.classify(entry.name, entry.mimeType),
                            originLabel = entry.originLabel,
                        ),
                        searchQuery,
                    )
                }
            }
            val comparator = compareBy<ManagedEntry> { !it.isDirectory }.then(
                when (sortField) {
                    FmSortField.NAME -> compareBy { it.name.lowercase(Locale.ROOT) }
                    FmSortField.DATE -> compareBy { it.dateMs }
                    FmSortField.SIZE -> compareBy { it.sizeBytes }
                    FmSortField.TYPE -> compareBy { it.name.substringAfterLast('.', "").lowercase(Locale.ROOT) }
                },
            )
            val dirsFirst = filtered.filter { it.isDirectory }.sortedWith(
                if (sortAsc) comparator else comparator.reversed(),
            )
            val filesSorted = filtered.filterNot { it.isDirectory }.sortedWith(
                if (sortAsc) comparator else comparator.reversed(),
            )
            dirsFirst + filesSorted
        }
    }

    val folderCount = remember(displayedEntries) { displayedEntries.count { it.isDirectory } }
    val fileCount = remember(displayedEntries) { displayedEntries.count { !it.isDirectory } }
    val isVirtualRoot = section == FileSection.APP_STORAGE && currentDirPath.isBlank()
    val canGoUp = section == FileSection.APP_STORAGE && currentDirPath.isNotBlank()
    val currentBookmarkKey = if (section == FileSection.APP_STORAGE) currentDirPath else section.name
    val isCurrentBookmarked = bookmarks.any { it.path == currentBookmarkKey }

    val goUp: () -> Unit = {
        if (section == FileSection.APP_STORAGE && currentDirPath.isNotBlank()) {
            val cur = File(currentDirPath)
            val parent = cur.parentFile
            currentDirPath = if (parent != null && FileManagerEngine.isInsideAllowedLocalRoot(context, parent)) {
                parent.absolutePath
            } else {
                ""
            }
            selectedIds = emptySet()
        }
    }

    BackHandler {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            searchOpen -> { searchOpen = false; searchQuery = "" }
            selectedIds.isNotEmpty() -> selectedIds = emptySet()
            canGoUp -> goUp()
            else -> onBack()
        }
    }

    val openEntry: (ManagedEntry) -> Unit = { entry ->
        if (entry.isDirectory) {
            when {
                entry.safUri != null -> {
                    activeSafMount = FmSafMount(entry.safUri.toString(), entry.name)
                    section = FileSection.EXTERNAL_SAF
                    selectedIds = emptySet()
                }
                entry.isCloud -> {
                    section = FileSection.TELEDRIVE_CLOUD
                    selectedIds = emptySet()
                }
                else -> {
                    section = FileSection.APP_STORAGE
                    currentDirPath = entry.path
                    selectedIds = emptySet()
                }
            }
        } else if (entry.isCloud && !entry.isDownloaded) {
            scope.launch {
                downloadProgress[entry.fileId] = 1
                TdLibClientManager.shared.downloadFile(entry.fileId, onProgress = { pct -> downloadProgress[entry.fileId] = pct })
                    .onSuccess { localPath ->
                        downloadProgress.remove(entry.fileId)
                        toast("Descargado: ${entry.name}")
                        refreshTick++
                        FileManagerEngine.openEntryExternal(context, entry.copy(path = localPath, isDownloaded = true))
                            .onFailure { toast(it.message ?: "Guardado localmente.") }
                    }
                    .onFailure {
                        downloadProgress.remove(entry.fileId)
                        toast(it.message ?: "No se pudo descargar.")
                    }
            }
        } else {
            previewTarget = entry
        }
    }

    val uploadToTeleDrive: (ManagedEntry) -> Unit = { entry ->
        scope.launch {
            val f = File(entry.path)
            if (!f.exists()) { toast("Archivo no encontrado."); return@launch }
            val uri = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            }.getOrNull() ?: run { toast("No se pudo preparar el archivo."); return@launch }
            statusBanner = "Preparando ${entry.name} para TeleDrive…"
            TeleDriveFileStager.stageUri(context.applicationContext, uri)
                .onSuccess { staged ->
                    val dup = withContext(Dispatchers.IO) { dao.findExistingBySha256(staged.sha256) }
                    if (dup != null) {
                        TeleDriveFileStager.deleteStagedFileSafely(context.applicationContext, staged.file.absolutePath)
                        toast("Ya está en cola o subido a TeleDrive.")
                    } else {
                        withContext(Dispatchers.IO) {
                            val targetChatId = TdLibClientManager.shared.status.value.selectedFolderChatId
                            dao.insertUploadJob(
                                TeleDriveUploadJobEntity(
                                    targetChatId = targetChatId,
                                    displayName = staged.displayName,
                                    localStagingPath = staged.file.absolutePath,
                                    mimeType = staged.mimeType,
                                    sizeBytes = staged.sizeBytes,
                                    sha256 = staged.sha256,
                                    isDangerousExtension = staged.isDangerousExtension,
                                    status = TeleDriveUploadStatus.PENDING.name,
                                ),
                            )
                        }
                        toast("En cola de TeleDrive: ${staged.displayName}")
                    }
                    statusBanner = null
                }
                .onFailure {
                    statusBanner = null
                    toast(it.message ?: "Error al encolar.")
                }
        }
    }

    val itemMenuContent: @Composable (ManagedEntry) -> Unit = { entry ->
        val isVmRoot = section == FileSection.APP_STORAGE && currentDirPath.isBlank() && entry.isDirectory
        FileItemOverflowMenu(
            expanded = openItemMenuId == entry.id,
            entry = entry,
            isBookmarked = bookmarks.any { it.path == entry.path },
            isVirtualRoot = isVmRoot,
            onDismiss = { openItemMenuId = null },
            onOpen = { openEntry(entry) },
            onDownloadCloud = { openEntry(entry) },
            onCut = { clipboard = FmClipboard(FmClipboardMode.CUT, listOf(entry)); toast("Cortado: ${entry.name}") },
            onCopy = { clipboard = FmClipboard(FmClipboardMode.COPY, listOf(entry)); toast("Copiado: ${entry.name}") },
            onRename = { renameTarget = entry },
            onToggleEncrypt = {
                scope.launch {
                    FileManagerEngine.toggleEncryptFile(context, entry)
                        .onSuccess {
                            toast(if (entry.isEncrypted) "Descifrado: ${it.name}" else "Cifrado: ${it.name}")
                            refreshTick++
                        }
                        .onFailure { toast(it.message ?: "No se pudo cifrar/descifrar.") }
                }
            },
            onCompressZip = { compressTargets = listOf(entry) },
            onExtractZip = {
                scope.launch {
                    FileManagerEngine.extractZip(context, entry)
                        .onSuccess { toast("Extraído en ${it.name}"); refreshTick++ }
                        .onFailure { toast(it.message ?: "No se pudo extraer.") }
                }
            },
            onSaveToGallery = {
                scope.launch {
                    FileManagerEngine.saveToGallery(context, entry)
                        .onSuccess(toast)
                        .onFailure { toast(it.message ?: "Error al guardar.") }
                }
            },
            onSaveToDownloads = {
                scope.launch {
                    FileManagerEngine.saveToDownloads(context, entry)
                        .onSuccess(toast)
                        .onFailure { toast(it.message ?: "Error al guardar.") }
                }
            },
            onUploadToTeleDrive = { uploadToTeleDrive(entry) },
            onShare = {
                FileManagerEngine.shareEntries(context, listOf(entry))
                    .onFailure { toast(it.message ?: "No se pudo compartir.") }
            },
            onCopyPath = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ruta", entry.path.ifBlank { entry.name }))
                toast("Ruta copiada")
            },
            onToggleBookmark = {
                bookmarks = FileManagerEngine.toggleBookmark(
                    context,
                    FmBookmark(
                        label = entry.name,
                        path = entry.path,
                        isSaf = entry.safUri != null,
                        isCloud = entry.isCloud,
                        chatId = entry.chatId,
                    ),
                )
            },
            onProperties = { propertiesTarget = entry },
            onDelete = { deleteTargets = listOf(entry) },
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            FileManagerDrawerContent(
                activeSection = section,
                activeSafUri = activeSafMount?.uriString,
                storageSummary = storageSummary,
                cloudFileCount = cloudEntries.size,
                bookmarkCount = bookmarks.size,
                safMounts = safMounts,
                showHidden = showHidden,
                onSelectSection = { next ->
                    section = next
                    if (next == FileSection.APP_STORAGE) currentDirPath = ""
                    selectedIds = emptySet()
                    scope.launch { drawerState.close() }
                },
                onSelectSafMount = { mount ->
                    activeSafMount = mount
                    section = FileSection.EXTERNAL_SAF
                    selectedIds = emptySet()
                    scope.launch { drawerState.close() }
                },
                onAddStorage = {
                    scope.launch { drawerState.close() }
                    safTreeLauncher.launch(null)
                },
                onToggleShowHidden = {
                    showHidden = !showHidden
                    FileManagerEngine.saveShowHidden(context, showHidden)
                    refreshTick++
                },
                onOpenTeleDrive = {
                    scope.launch { drawerState.close() }
                    onOpenTeleDrive()
                },
            )
        },
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            topBar = {
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    Column {
                        if (selectedIds.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = { selectedIds = emptySet() }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Cancelar selección")
                                }
                                Text(
                                    text = "${selectedIds.size}",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                val chosen = displayedEntries.filter { it.id in selectedIds }
                                IconButton(onClick = {
                                    clipboard = FmClipboard(FmClipboardMode.CUT, chosen)
                                    selectedIds = emptySet()
                                    toast("${chosen.size} cortado(s)")
                                }) { Icon(Icons.Outlined.ContentCut, contentDescription = "Cortar") }
                                IconButton(onClick = {
                                    clipboard = FmClipboard(FmClipboardMode.COPY, chosen)
                                    selectedIds = emptySet()
                                    toast("${chosen.size} copiado(s)")
                                }) { Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar") }
                                IconButton(onClick = {
                                    compressTargets = chosen
                                    selectedIds = emptySet()
                                }) { Icon(Icons.Outlined.FolderZip, contentDescription = "Comprimir") }
                                IconButton(onClick = {
                                    FileManagerEngine.shareEntries(context, chosen)
                                        .onFailure { toast(it.message ?: "No se pudo compartir.") }
                                }) { Icon(Icons.Outlined.Share, contentDescription = "Compartir") }
                                IconButton(onClick = {
                                    deleteTargets = chosen
                                    selectedIds = emptySet()
                                }) {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = "Eliminar",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        } else {
                            DriveSearchTopBar(
                                query = searchQuery,
                                onQueryChange = {
                                    searchQuery = it
                                    searchOpen = it.isNotBlank()
                                },
                                isGrid = isGrid,
                                placeholder = "Buscar en Drive",
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onOpenSort = { sortMenuOpen = true },
                                onToggleGrid = { isGrid = !isGrid },
                                sortMenuContent = {
                                    FmSortMenu(
                                        expanded = sortMenuOpen,
                                        sortField = sortField,
                                        sortAscending = sortAsc,
                                        isGrid = isGrid,
                                        onDismiss = { sortMenuOpen = false },
                                        onPickSort = { sortField = it },
                                        onToggleAscending = { sortAsc = !sortAsc },
                                        onToggleGrid = { isGrid = !isGrid },
                                    )
                                },
                            )
                            DriveFilterChipsRow(
                                selectedFilter = activeQuickFilter,
                                onSelectFilter = { filter ->
                                    activeQuickFilter = if (activeQuickFilter == filter) null else filter
                                    selectedIds = emptySet()
                                    when (filter) {
                                        DriveQuickFilter.RECENT -> section = FileSection.RECENT
                                        DriveQuickFilter.STARRED -> section = FileSection.BOOKMARKS
                                        DriveQuickFilter.OFFLINE -> {
                                            section = FileSection.APP_STORAGE
                                            currentDirPath = ""
                                        }
                                        DriveQuickFilter.DOCUMENTS -> section = FileSection.DOCUMENTS
                                        DriveQuickFilter.PHOTOS -> section = FileSection.IMAGES
                                        DriveQuickFilter.VIDEOS -> section = FileSection.VIDEOS
                                        DriveQuickFilter.ARCHIVES -> section = FileSection.ARCHIVES
                                    }
                                },
                            )
                            if (section == FileSection.APP_STORAGE && currentDirPath.isBlank()) {
                                val quickFolders = remember(context, showHidden, cloudFolders) {
                                    buildList {
                                        FileManagerEngine.listVirtualRoot(context, showHidden).take(4).forEach { dir ->
                                            add(
                                                DriveQuickFolderItem(
                                                    id = dir.path,
                                                    title = dir.name,
                                                    subtitle = if (dir.childCount == 1) "1 elem." else "${dir.childCount} elem.",
                                                ),
                                            )
                                        }
                                        if (cloudFolders.isNotEmpty()) {
                                            add(
                                                DriveQuickFolderItem(
                                                    id = "cloud_root",
                                                    title = "TeleDrive",
                                                    subtitle = "${cloudFolders.size} canales",
                                                ),
                                            )
                                        }
                                    }
                                }
                                DriveQuickFoldersStrip(
                                    folders = quickFolders,
                                    onFolderClick = { item ->
                                        if (item.id == "cloud_root") {
                                            section = FileSection.TELEDRIVE_CLOUD
                                        } else {
                                            section = FileSection.APP_STORAGE
                                            currentDirPath = item.id
                                        }
                                        selectedIds = emptySet()
                                    },
                                )
                            }
                        }

                        if (searchQuery.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                TeleDriveSearchMatcher.quickExtensions.forEach { ext ->
                                    FilterChip(
                                        selected = searchQuery.contains(ext, ignoreCase = true),
                                        onClick = { searchQuery = if (searchQuery.trim() == ext) "" else ext },
                                        label = { Text(ext) },
                                    )
                                }
                            }
                        }

                        // Minimalist location / breadcrumb line
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = when {
                                    section == FileSection.APP_STORAGE && currentDirPath.isBlank() -> "Memoria de la app"
                                    section == FileSection.APP_STORAGE ->
                                        "Memoria de la app › ${File(currentDirPath).name}"
                                    section == FileSection.TELEDRIVE_CLOUD -> "TeleDrive › Nube"
                                    section == FileSection.EXTERNAL_SAF -> "Externo › ${activeSafMount?.displayName.orEmpty()}"
                                    else -> section.label
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.clickable(enabled = canGoUp) { goUp() },
                            )
                            if (section == FileSection.TELEDRIVE_CLOUD) {
                                Spacer(Modifier.width(12.dp))
                                TextButton(
                                    enabled = !isSyncingCloud,
                                    onClick = {
                                        scope.launch {
                                            isSyncingCloud = true
                                            TdLibClientManager.shared.syncRecentCloudFiles(context, cloudFolders) {
                                                statusBanner = it
                                            }.onSuccess { toast("Sincronizados $it archivo(s).") }
                                                .onFailure { toast(it.message ?: "Error al sincronizar.") }
                                            isSyncingCloud = false
                                            statusBanner = null
                                        }
                                    },
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sincronizar")
                                }
                            }
                        }

                        if (statusBanner != null || isSyncingCloud || downloadProgress.isNotEmpty()) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            statusBanner?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                )
                            }
                        }

                        clipboard?.let { clip ->
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${if (clip.mode == FmClipboardMode.CUT) "Mover" else "Copiar"}: ${clip.entries.size} elemento(s)",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = { clipboard = null }) { Text("Cancelar") }
                                    TextButton(
                                        enabled = section == FileSection.APP_STORAGE,
                                        onClick = {
                                            scope.launch {
                                                FileManagerEngine.pasteClipboard(context, clip, currentDirPath)
                                                    .onSuccess { n ->
                                                        toast("Pegados $n elemento(s).")
                                                        clipboard = null
                                                        refreshTick++
                                                    }
                                                    .onFailure { toast(it.message ?: "No se pudo pegar.") }
                                            }
                                        },
                                    ) { Text("Pegar aquí") }
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { fabMenuOpen = true },
                    modifier = Modifier.testTag("fm_fab_add"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Crear nuevo")
                }
            },
        ) { innerPadding ->
            if (displayedEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp),
                        )
                        Text(
                            text = when {
                                searchQuery.isNotBlank() -> "Sin resultados para «$searchQuery»"
                                section == FileSection.TELEDRIVE_CLOUD -> "Aún no hay archivos en la nube sincronizados."
                                section == FileSection.BOOKMARKS -> "No tienes favoritos todavía."
                                section == FileSection.TRASH -> "La papelera está vacía."
                                else -> "Esta carpeta está vacía."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (section == FileSection.TELEDRIVE_CLOUD) {
                            TextButton(onClick = onOpenTeleDrive) { Text("Abrir TeleDrive") }
                        }
                    }
                }
            } else if (isGrid) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = innerPadding.calculateTopPadding() + 8.dp,
                        bottom = innerPadding.calculateBottomPadding() + 92.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(displayedEntries, key = { it.id }) { entry ->
                        FmGridCard(
                            entry = entry,
                            selected = entry.id in selectedIds,
                            menuExpanded = openItemMenuId == entry.id,
                            onToggleMenu = { open ->
                                if (open) {
                                    if (section == FileSection.TRASH) {
                                        openItemMenuId = entry.id
                                    } else {
                                        actionSheetTarget = entry
                                    }
                                } else {
                                    openItemMenuId = null
                                }
                            },
                            onClick = {
                                if (selectedIds.isNotEmpty()) {
                                    selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                                } else {
                                    openEntry(entry)
                                }
                            },
                            onLongClick = { selectedIds = selectedIds + entry.id },
                            menuContent = { itemMenuContent(entry) },
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = innerPadding.calculateBottomPadding() + 92.dp,
                    ),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(displayedEntries, key = { it.id }) { entry ->
                        FmListRow(
                            entry = entry,
                            selected = entry.id in selectedIds,
                            isBookmarked = bookmarks.any { it.path == entry.path },
                            isVirtualRoot = isVirtualRoot,
                            menuExpanded = openItemMenuId == entry.id,
                            onToggleMenu = { open ->
                                if (open) {
                                    if (section == FileSection.TRASH) {
                                        openItemMenuId = entry.id
                                    } else {
                                        actionSheetTarget = entry
                                    }
                                } else {
                                    openItemMenuId = null
                                }
                            },
                            onClick = {
                                if (selectedIds.isNotEmpty()) {
                                    selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                                } else {
                                    openEntry(entry)
                                }
                            },
                            onLongClick = { selectedIds = selectedIds + entry.id },
                            menuContent = { itemMenuContent(entry) },
                        )
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        FmTextInputDialog(
            title = "Nueva carpeta",
            label = "Nombre de la carpeta",
            initialValue = "",
            confirmText = "Crear",
            onDismiss = { showNewFolderDialog = false },
            onConfirm = { name ->
                showNewFolderDialog = false
                scope.launch {
                    val parent = if (section == FileSection.APP_STORAGE) currentDirPath else ""
                    FileManagerEngine.createFolder(context, parent, name)
                        .onSuccess { toast("Carpeta creada: ${it.name}"); refreshTick++ }
                        .onFailure { toast(it.message ?: "No se pudo crear la carpeta.") }
                }
            },
        )
    }

    renameTarget?.let { target ->
        FmTextInputDialog(
            title = "Renombrar",
            label = "Nuevo nombre",
            initialValue = target.name,
            confirmText = "Guardar",
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                scope.launch {
                    FileManagerEngine.renameEntry(context, target, newName)
                        .onSuccess { toast("Renombrado a ${it.name}"); refreshTick++ }
                        .onFailure { toast(it.message ?: "No se pudo renombrar.") }
                }
            },
        )
    }

    compressTargets?.let { targets ->
        val defaultZip = if (targets.size == 1) targets.first().name.substringBeforeLast('.') else "archivos"
        FmTextInputDialog(
            title = "Comprimir en ZIP",
            label = "Nombre del archivo ZIP",
            initialValue = defaultZip,
            confirmText = "Comprimir",
            onDismiss = { compressTargets = null },
            onConfirm = { zipName ->
                compressTargets = null
                scope.launch {
                    val dest = if (section == FileSection.APP_STORAGE) currentDirPath else ""
                    FileManagerEngine.compressToZip(context, targets, dest, zipName)
                        .onSuccess { toast("Creado ${it.name}"); refreshTick++ }
                        .onFailure { toast(it.message ?: "No se pudo comprimir.") }
                }
            },
        )
    }

    deleteTargets?.let { targets ->
        FmDeleteConfirmDialog(
            count = targets.size,
            sampleName = targets.firstOrNull()?.name.orEmpty(),
            onDismiss = { deleteTargets = null },
            onConfirm = {
                deleteTargets = null
                scope.launch {
                    FileManagerEngine.deleteEntries(context, targets)
                        .onSuccess { n -> toast("Eliminado(s) $n elemento(s)."); refreshTick++ }
                        .onFailure { toast(it.message ?: "No se pudo eliminar.") }
                }
            },
        )
    }

    propertiesTarget?.let { target ->
        FmPropertiesDialog(entry = target, onDismiss = { propertiesTarget = null })
    }

    if (showGoToDialog) {
        FmTextInputDialog(
            title = "Ir a…",
            label = "Nombre de carpeta o sección (ej. Fotos, TeleDrive)",
            initialValue = "",
            confirmText = "Ir",
            onDismiss = { showGoToDialog = false },
            onConfirm = { query ->
                showGoToDialog = false
                val q = query.lowercase(Locale.ROOT)
                when {
                    q.contains("nube") || q.contains("tele") -> section = FileSection.TELEDRIVE_CLOUD
                    q.contains("rec") -> section = FileSection.RECENT
                    q.contains("imag") || q.contains("foto") -> section = FileSection.IMAGES
                    q.contains("vid") -> section = FileSection.VIDEOS
                    q.contains("mus") || q.contains("aud") -> section = FileSection.AUDIO
                    q.contains("doc") -> section = FileSection.DOCUMENTS
                    q.contains("zip") || q.contains("rar") || q.contains("comp") -> section = FileSection.ARCHIVES
                    q.contains("desc") -> section = FileSection.DOWNLOADS
                    q.contains("fav") -> section = FileSection.BOOKMARKS
                    else -> {
                        val match = FileManagerEngine.listVirtualRoot(context, showHidden)
                            .firstOrNull { it.name.lowercase(Locale.ROOT).contains(q) }
                        if (match != null) {
                            section = FileSection.APP_STORAGE
                            currentDirPath = match.path
                        } else {
                            toast("No se encontró «$query».")
                        }
                    }
                }
            },
        )
    }

    if (fabMenuOpen) {
        DriveCreateBottomSheet(
            onDismiss = { fabMenuOpen = false },
            onCreateFolder = { showNewFolderDialog = true },
            onUploadFile = { importFileLauncher.launch(arrayOf("*/*")) },
            onScanOcr = { importFileLauncher.launch(arrayOf("image/*", "application/pdf")) },
            onOpenTeleDrive = onOpenTeleDrive,
        )
    }

    previewTarget?.let { target ->
        UnifiedDrivePreviewHost(
            target = target.let {
                UnifiedPreviewTarget(
                    title = it.name,
                    localPath = it.path,
                    mimeType = it.mimeType,
                    sizeBytes = it.sizeBytes,
                    isCloudPending = it.isCloud && !it.isDownloaded,
                )
            },
            onDismiss = { previewTarget = null },
            onOpenExternal = {
                FileManagerEngine.openEntryExternal(context, target)
                    .onFailure { toast(it.message ?: "No hay app para abrir este archivo.") }
            },
            onShare = {
                FileManagerEngine.shareEntries(context, listOf(target))
                    .onFailure { toast(it.message ?: "No se pudo compartir.") }
            },
            onOpenInNeriPlayer = onOpenInNeriPlayer,
            onSendTextToLocalAi = onSendTextToLocalAi,
        )
    }

    actionSheetTarget?.let { entry ->
        val isLocalWritable = !entry.isCloud && entry.safUri == null && !(section == FileSection.APP_STORAGE && currentDirPath.isBlank() && entry.isDirectory)
        DriveItemActionSheet(
            title = entry.name,
            subtitle = if (entry.isDirectory) "${entry.childCount} elementos" else entry.mimeType,
            isStarred = bookmarks.any { it.path == entry.path },
            isEncrypted = entry.isEncrypted,
            canModifyLocal = isLocalWritable,
            canAnalyzeWithAi = !entry.isDirectory && TeleDriveMimeCatalog.isCodeOrText(entry.name, entry.mimeType) && onSendTextToLocalAi != null,
            onDismiss = { actionSheetTarget = null },
            onToggleStar = {
                bookmarks = FileManagerEngine.toggleBookmark(
                    context,
                    FmBookmark(
                        label = entry.name,
                        path = entry.path,
                        isSaf = entry.safUri != null,
                        isCloud = entry.isCloud,
                        chatId = entry.chatId,
                    ),
                )
            },
            onMove = { clipboard = FmClipboard(FmClipboardMode.CUT, listOf(entry)); toast("Listo para mover: ${entry.name}") },
            onRename = { renameTarget = entry },
            onToggleEncrypt = {
                scope.launch {
                    FileManagerEngine.toggleEncryptFile(context, entry)
                        .onSuccess {
                            toast(if (entry.isEncrypted) "Descifrado: ${it.name}" else "Cifrado: ${it.name}")
                            refreshTick++
                        }
                        .onFailure { toast(it.message ?: "No se pudo cifrar/descifrar.") }
                }
            },
            onCompressZip = { compressTargets = listOf(entry) },
            onShare = {
                FileManagerEngine.shareEntries(context, listOf(entry))
                    .onFailure { toast(it.message ?: "No se pudo compartir.") }
            },
            onMoveToTrash = {
                scope.launch {
                    val activeDao = driveDao
                    if (activeDao != null) {
                        withContext(Dispatchers.IO) {
                            activeDao.upsert(
                                DriveEntity(
                                    id = entry.id,
                                    name = entry.name,
                                    mimeType = entry.mimeType,
                                    isFolder = entry.isDirectory,
                                    sizeBytes = entry.sizeBytes,
                                    localPath = entry.path,
                                    syncStatus = DriveSyncStatus.LOCAL_ONLY,
                                    isTrashed = true,
                                    updatedAtMs = System.currentTimeMillis(),
                                ),
                            )
                        }
                        toast("Movido a la papelera.")
                    } else {
                        deleteTargets = listOf(entry)
                    }
                }
            },
            onAnalyzeWithAi = if (onSendTextToLocalAi != null) {
                {
                    scope.launch {
                        val txt = withContext(Dispatchers.IO) {
                            runCatching {
                                // Lee como máximo 256K caracteres sin cargar el archivo entero en RAM
                                File(entry.path).bufferedReader().use { reader ->
                                    val buf = CharArray(256 * 1024)
                                    var n = 0
                                    while (n < buf.size) {
                                        val read = reader.read(buf, n, buf.size - n)
                                        if (read < 0) break
                                        n += read
                                    }
                                    String(buf, 0, n)
                                }
                            }.getOrDefault("")
                        }
                        if (txt.isNotBlank()) onSendTextToLocalAi(entry.name, txt, entry.path)
                        else toast("No se pudo leer texto del archivo.")
                    }
                }
            } else null,
        )
    }
}
