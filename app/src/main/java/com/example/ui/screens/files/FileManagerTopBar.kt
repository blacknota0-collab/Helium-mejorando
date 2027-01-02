package com.example.ui.screens.files

import android.graphics.drawable.Icon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.files.FileManagerEngine
import com.example.data.files.FileSection
import com.example.data.files.FmClipboardMode
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TeleDriveSearchMatcher
import com.example.ui.screens.files.DriveQuickFilter
import java.io.File
import kotlinx.coroutines.launch

@Composable
internal fun FmTopBar(d: FmDeps) {
    val fmState = d.fmState
    val canGoUp = d.canGoUp
    val cloudFolders = d.cloudFolders
    val context = d.context
    val downloadProgress = fmState.downloadProgress
    val drawerState = d.drawerState
    val goUp = d.goUp
    val scope = d.scope
    val toast = d.toast
    var activeQuickFilter by fmState::activeQuickFilter
    var activeSafMount by fmState::activeSafMount
    var clipboard by fmState::clipboard
    var currentDirPath by fmState::currentDirPath
    var isGrid by fmState::isGrid
    var isSyncingCloud by fmState::isSyncingCloud
    var refreshTick by fmState::refreshTick
    var searchOpen by fmState::searchOpen
    var searchQuery by fmState::searchQuery
    var section by fmState::section
    var selectedIds by fmState::selectedIds
    var showHidden by fmState::showHidden
    var sortAsc by fmState::sortAsc
    var sortField by fmState::sortField
    var sortMenuOpen by fmState::sortMenuOpen
    var statusBanner by fmState::statusBanner
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        Column {
            if (selectedIds.isNotEmpty()) {
                FmSelectionBar(d)
            } else {
                DriveSearchTopBar(
                    query = searchQuery,
                    onQueryChange = {
                        searchQuery = it
                        searchOpen = it.isNotBlank()
                    },
                    isGrid = isGrid,
                    placeholder = "Buscar archivos locales y nube",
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

            // Minimalist location / breadcrumb + cloud status chip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        section == FileSection.APP_STORAGE && currentDirPath.isBlank() -> "Local y nube"
                        section == FileSection.APP_STORAGE ->
                            "Local › ${File(currentDirPath).name}"
                        section == FileSection.TELEDRIVE_CLOUD -> "TeleDrive › Nube"
                        section == FileSection.EXTERNAL_SAF -> "Externo › ${activeSafMount?.displayName.orEmpty()}"
                        else -> section.label
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.clickable(enabled = canGoUp) { goUp() },
                )
                Spacer(Modifier.width(10.dp))
                val tdStatus by TdLibClientManager.shared.status.collectAsState()
                val cloudReady = tdStatus.authState == com.example.data.teledrive.TdAuthState.READY
                FilterChip(
                    selected = cloudReady,
                    onClick = {
                        fmState.cloudSheetTab = 0
                        fmState.showCloudSheet = true
                    },
                    label = {
                        Text(if (cloudReady) "Nube conectada" else "Conectar nube")
                    },
                )
                if (section == FileSection.TELEDRIVE_CLOUD) {
                    Spacer(Modifier.width(6.dp))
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
}
