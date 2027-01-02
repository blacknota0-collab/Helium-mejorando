package com.example.ui.screens.files

import android.graphics.drawable.Icon
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.example.HeliumApplication
import com.example.data.files.FileManagerEngine
import com.example.data.files.FileSection
import com.example.data.teledrive.TeleDriveDatabase
import kotlinx.coroutines.launch

internal val fmArchiveExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")
internal val fmDocExts = setOf("pdf", "txt", "md", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "json", "xml", "epub")

@Composable
fun FileManagerView(
    onBack: () -> Unit,
    onOpenInNeriPlayer: (() -> Unit)? = null,
    onSendTextToLocalAi: ((fileName: String, content: String, sourcePath: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val dao = remember { TeleDriveDatabase.getInstance(context).teleDriveDao() }
    val driveDao = remember(context) { (context.applicationContext as? HeliumApplication)?.driveDao }
    val cloudFolders by dao.observeFolders().collectAsState(initial = emptyList())
    val fmState = remember { FmState(context) }
    val d = FmDeps(fmState)
    d.context = context
    d.scope = scope
    d.drawerState = drawerState
    d.dao = dao
    d.driveDao = driveDao
    d.cloudFolders = cloudFolders
    d.onBack = onBack
    d.onOpenInNeriPlayer = onOpenInNeriPlayer
    d.onSendTextToLocalAi = onSendTextToLocalAi

    var section by fmState::section
    var currentDirPath by fmState::currentDirPath
    var activeSafMount by fmState::activeSafMount
    var showHidden by fmState::showHidden
    var bookmarks by fmState::bookmarks
    var safMounts by fmState::safMounts
    var storageSummary by fmState::storageSummary
    var refreshTick by fmState::refreshTick

    var searchOpen by fmState::searchOpen
    var searchQuery by fmState::searchQuery
    var activeQuickFilter by fmState::activeQuickFilter
    var sortField by fmState::sortField
    var sortAsc by fmState::sortAsc
    var isGrid by fmState::isGrid

    var selectedIds by fmState::selectedIds
    var clipboard by fmState::clipboard
    var topMenuOpen by fmState::topMenuOpen
    var sortMenuOpen by fmState::sortMenuOpen
    var fabMenuOpen by fmState::fabMenuOpen
    var openItemMenuId by fmState::openItemMenuId

    var showNewFolderDialog by fmState::showNewFolderDialog
    var showGoToDialog by fmState::showGoToDialog
    var renameTarget by fmState::renameTarget
    var compressTargets by fmState::compressTargets
    var deleteTargets by fmState::deleteTargets
    var propertiesTarget by fmState::propertiesTarget
    var previewTarget by fmState::previewTarget
    var actionSheetTarget by fmState::actionSheetTarget

    var rawLocalEntries by fmState::rawLocalEntries
    var statusBanner by fmState::statusBanner
    var isSyncingCloud by fmState::isSyncingCloud
    val downloadProgress = fmState.downloadProgress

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

    val entries = rememberFmEntries(d)
    val cloudEntries = entries.cloud
    val trashEntries = entries.trash
    val displayedEntries = entries.displayed

    val folderCount = remember(displayedEntries) { displayedEntries.count { it.isDirectory } }
    val fileCount = remember(displayedEntries) { displayedEntries.count { !it.isDirectory } }
    val isVirtualRoot = section == FileSection.APP_STORAGE && currentDirPath.isBlank()
    val canGoUp = section == FileSection.APP_STORAGE && currentDirPath.isNotBlank()
    val currentBookmarkKey = if (section == FileSection.APP_STORAGE) currentDirPath else section.name
    val isCurrentBookmarked = bookmarks.any { it.path == currentBookmarkKey }
    d.toast = toast
    d.safTreeLauncher = safTreeLauncher
    d.importFileLauncher = importFileLauncher
    d.cloudEntries = cloudEntries
    d.trashEntries = trashEntries
    d.displayedEntries = displayedEntries
    d.folderCount = folderCount
    d.fileCount = fileCount
    d.isVirtualRoot = isVirtualRoot
    d.canGoUp = canGoUp
    d.currentBookmarkKey = currentBookmarkKey
    d.isCurrentBookmarked = isCurrentBookmarked

    val goUp = fmGoUp(d)
    d.goUp = goUp

    BackHandler {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            searchOpen -> { searchOpen = false; searchQuery = "" }
            selectedIds.isNotEmpty() -> selectedIds = emptySet()
            canGoUp -> goUp()
            else -> onBack()
        }
    }

    val openEntry = fmOpenEntry(d)
    d.openEntry = openEntry

    val uploadToTeleDrive = fmUploadToTeleDrive(d)
    d.uploadToTeleDrive = uploadToTeleDrive
    val uploadBatchToTeleDrive = fmUploadBatchToTeleDrive(d)
    d.uploadBatchToTeleDrive = uploadBatchToTeleDrive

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
                    fmState.cloudSheetTab = 0
                    fmState.showCloudSheet = true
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
                FmTopBar(d)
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
            FmEntryList(d, innerPadding)
        }
    }

    FmDialogHost(d)
}
