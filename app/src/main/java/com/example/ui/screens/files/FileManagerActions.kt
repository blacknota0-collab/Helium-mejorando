package com.example.ui.screens.files

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.example.data.files.FileManagerEngine
import com.example.data.files.FileSection
import com.example.data.files.FmSafMount
import com.example.data.files.ManagedEntry
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TeleDriveFileStager
import com.example.data.teledrive.TeleDriveUploadJobEntity
import com.example.data.teledrive.TeleDriveUploadStatus
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun fmGoUp(d: FmDeps): () -> Unit {
    val fmState = d.fmState
    val context = d.context
    var currentDirPath by fmState::currentDirPath
    var section by fmState::section
    var selectedIds by fmState::selectedIds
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
    return goUp
}

internal fun fmOpenEntry(d: FmDeps): (ManagedEntry) -> Unit {
    val fmState = d.fmState
    val context = d.context
    val downloadProgress = fmState.downloadProgress
    val scope = d.scope
    val toast = d.toast
    var activeSafMount by fmState::activeSafMount
    var currentDirPath by fmState::currentDirPath
    var previewTarget by fmState::previewTarget
    var refreshTick by fmState::refreshTick
    var section by fmState::section
    var selectedIds by fmState::selectedIds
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
    return openEntry
}

internal fun fmUploadBatchToTeleDrive(d: FmDeps): (List<ManagedEntry>) -> Unit {
    val fmState = d.fmState
    val context = d.context
    val dao = d.dao
    val scope = d.scope
    val toast = d.toast
    var statusBanner by fmState::statusBanner
    return { entries ->
        val localFiles = entries.filter { !it.isDirectory && !it.isCloud }
        if (localFiles.isEmpty()) {
            toast("Selecciona archivos locales para subir a la nube.")
        } else {
            scope.launch {
                var queued = 0
                var duplicates = 0
                var failed = 0
                val tdSnap = TdLibClientManager.shared.status.value
                statusBanner = "Preparando ${localFiles.size} archivo(s) para la nube…"
                localFiles.forEach { entry ->
                    val f = File(entry.path)
                    if (!f.exists()) {
                        failed++
                        return@forEach
                    }
                    val uri = runCatching {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                    }.getOrNull()
                    if (uri == null) {
                        failed++
                        return@forEach
                    }
                    TeleDriveFileStager.stageUri(context.applicationContext, uri)
                        .onSuccess { staged ->
                            val dup = withContext(Dispatchers.IO) { dao.findExistingBySha256(staged.sha256) }
                            if (dup != null) {
                                TeleDriveFileStager.deleteStagedFileSafely(context.applicationContext, staged.file.absolutePath)
                                duplicates++
                            } else {
                                withContext(Dispatchers.IO) {
                                    dao.insertUploadJob(
                                        TeleDriveUploadJobEntity(
                                            targetChatId = tdSnap.selectedFolderChatId,
                                            targetFolderPath = tdSnap.selectedVirtualFolderPath,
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
                                queued++
                            }
                        }
                        .onFailure { failed++ }
                }
                statusBanner = null
                if (queued > 0 && tdSnap.authState == com.example.data.teledrive.TdAuthState.READY && tdSnap.selectedFolderChatId != 0L) {
                    val intent = android.content.Intent(context, com.example.service.TeleDriveUploadService::class.java).apply {
                        putExtra(com.example.service.TeleDriveUploadService.EXTRA_TARGET_CHAT_ID, tdSnap.selectedFolderChatId)
                        putExtra(com.example.service.TeleDriveUploadService.EXTRA_TARGET_FOLDER_PATH, tdSnap.selectedVirtualFolderPath)
                    }
                    runCatching { androidx.core.content.ContextCompat.startForegroundService(context, intent) }
                }
                val summary = buildString {
                    if (queued > 0) append("$queued en subida/cola")
                    if (duplicates > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("$duplicates ya existían")
                    }
                    if (failed > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("$failed con error")
                    }
                }.ifBlank { "No se pudieron preparar los archivos." }
                toast(summary)
                if (queued > 0 && tdSnap.authState != com.example.data.teledrive.TdAuthState.READY) {
                    fmState.cloudSheetTab = 0
                    fmState.showCloudSheet = true
                }
            }
        }
    }
}

internal fun fmUploadToTeleDrive(d: FmDeps): (ManagedEntry) -> Unit {
    val batch = fmUploadBatchToTeleDrive(d)
    return { entry -> batch(listOf(entry)) }
}
