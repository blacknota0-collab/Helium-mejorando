package com.example.ui.screens.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.data.files.FileManagerEngine
import com.example.data.files.FileSection
import com.example.data.files.FmSortField
import com.example.data.files.ManagedEntry
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.ExplorerSource
import com.example.data.teledrive.TeleDriveSearchMatcher
import com.example.data.teledrive.db.DriveSyncStatus
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

internal class FmEntries(
    val cloud: List<ManagedEntry>,
    val trash: List<ManagedEntry>,
    val displayed: List<ManagedEntry>,
)

@Composable
internal fun rememberFmEntries(d: FmDeps): FmEntries {
    val fmState = d.fmState
    val cloudFolders = d.cloudFolders
    val context = d.context
    val dao = d.dao
    val driveDao = d.driveDao
    var activeSafMount by fmState::activeSafMount
    var bookmarks by fmState::bookmarks
    var currentDirPath by fmState::currentDirPath
    var rawLocalEntries by fmState::rawLocalEntries
    var refreshTick by fmState::refreshTick
    var searchQuery by fmState::searchQuery
    var section by fmState::section
    var showHidden by fmState::showHidden
    var sortAsc by fmState::sortAsc
    var sortField by fmState::sortField
    var storageSummary by fmState::storageSummary
    val cloudRecent by dao.observeAllRecentCachedFiles(150).collectAsState(initial = emptyList())
    val trashedDriveEntries by remember(driveDao) {
        driveDao?.observeTrashed() ?: flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val folderNames = remember(cloudFolders) { cloudFolders.associate { it.chatId to it.title } }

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

    return FmEntries(cloudEntries, trashEntries, displayedEntries)
}
