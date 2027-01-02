package com.example.ui.screens.files

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.data.files.FileManagerEngine
import com.example.data.files.FileSection
import com.example.data.files.FmBookmark
import com.example.data.files.FmClipboard
import com.example.data.files.FmClipboardMode
import com.example.data.teledrive.TeleDriveMimeCatalog
import com.example.data.teledrive.db.DriveEntity
import com.example.data.teledrive.db.DriveSyncStatus
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun FmDialogHost(d: FmDeps) {
    val fmState = d.fmState
    val context = d.context
    val driveDao = d.driveDao
    val importFileLauncher = d.importFileLauncher
    val onOpenInNeriPlayer = d.onOpenInNeriPlayer
    val onSendTextToLocalAi = d.onSendTextToLocalAi
    val scope = d.scope
    val toast = d.toast
    var actionSheetTarget by fmState::actionSheetTarget
    var bookmarks by fmState::bookmarks
    var clipboard by fmState::clipboard
    var compressTargets by fmState::compressTargets
    var currentDirPath by fmState::currentDirPath
    var deleteTargets by fmState::deleteTargets
    var fabMenuOpen by fmState::fabMenuOpen
    var previewTarget by fmState::previewTarget
    var propertiesTarget by fmState::propertiesTarget
    var refreshTick by fmState::refreshTick
    var renameTarget by fmState::renameTarget
    var section by fmState::section
    var showGoToDialog by fmState::showGoToDialog
    var showHidden by fmState::showHidden
    var showNewFolderDialog by fmState::showNewFolderDialog
    var showCloudSheet by fmState::showCloudSheet
    var cloudSheetTab by fmState::cloudSheetTab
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
                        .onSuccess { created ->
                            val tdSnap = com.example.data.teledrive.TdLibClientManager.shared.status.value
                            var syncedCloud = false
                            if (tdSnap.authState == com.example.data.teledrive.TdAuthState.READY && tdSnap.selectedFolderChatId != 0L) {
                                val cleanName = com.example.data.teledrive.TeleDrivePaths.sanitizeSegment(created.name)
                                val parentPath = com.example.data.teledrive.TeleDrivePaths.normalizePath(tdSnap.selectedVirtualFolderPath)
                                val fullPath = com.example.data.teledrive.TeleDrivePaths.joinPath(parentPath, cleanName)
                                if (cleanName.isNotEmpty() && fullPath.isNotEmpty()) {
                                    withContext(Dispatchers.IO) {
                                        val parentId = if (parentPath.isEmpty()) 0L else d.dao.findVirtualFolder(tdSnap.selectedFolderChatId, parentPath)?.id ?: 0L
                                        d.dao.insertVirtualFolder(
                                            com.example.data.teledrive.TeleDriveVirtualFolderEntity(
                                                chatId = tdSnap.selectedFolderChatId,
                                                parentId = parentId,
                                                name = cleanName,
                                                fullPath = fullPath,
                                            ),
                                        )
                                    }
                                    syncedCloud = true
                                }
                            }
                            toast(
                                if (syncedCloud) "Carpeta creada y sincronizada: ${created.name}"
                                else "Carpeta creada: ${created.name}",
                            )
                            refreshTick++
                        }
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
            onOpenTeleDrive = {
                cloudSheetTab = 0
                showCloudSheet = true
            },
        )
    }

    if (showCloudSheet) {
        FileManagerCloudSheet(
            dao = d.dao,
            activeTab = cloudSheetTab,
            onChangeTab = { cloudSheetTab = it },
            onDismiss = { showCloudSheet = false; refreshTick++ },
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
