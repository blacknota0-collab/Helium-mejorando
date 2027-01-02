package com.example.ui.screens.files

import android.graphics.drawable.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.files.FileSection
import com.example.data.files.ManagedEntry

@Composable
internal fun FmEntryList(d: FmDeps, innerPadding: PaddingValues) {
    val fmState = d.fmState
    val displayedEntries = d.displayedEntries
    val isVirtualRoot = d.isVirtualRoot
    val itemMenuContent: @Composable (ManagedEntry) -> Unit = { FmItemMenu(d, it) }
    val openEntry = d.openEntry
    var actionSheetTarget by fmState::actionSheetTarget
    var bookmarks by fmState::bookmarks
    var isGrid by fmState::isGrid
    var openItemMenuId by fmState::openItemMenuId
    var searchQuery by fmState::searchQuery
    var section by fmState::section
    var selectedIds by fmState::selectedIds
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
                    TextButton(
                        onClick = {
                            fmState.cloudSheetTab = 0
                            fmState.showCloudSheet = true
                        },
                    ) { Text("Conectar / ver cola en la nube") }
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
