package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.util.AppUtils
import com.example.ui.components.NeriMiniPlayer
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainTab
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.openFileManager
import com.example.ui.viewmodel.openFromSpace
import com.example.ui.viewmodel.openMediaGallery
import com.example.ui.viewmodel.openNeriPlayer
import com.example.ui.viewmodel.openTeleDrive

@Composable
fun UnifiedSpaceScreen(state: MainUiState, viewModel: ChatLocalViewModel) {
    val recent = remember(state.documents) {
        state.documents.sortedByDescending { it.file.lastModified() }.take(5)
    }
    val docsBytes = remember(state.documents) { state.documents.sumOf { it.sizeBytes } }
    fun go(open: () -> Unit) = viewModel.openFromSpace(open)

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { viewModel.dismissOverlay() }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Volver")
            }
            Text("Espacio", style = MaterialTheme.typography.headlineMedium)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                SpaceRow("TeleDrive", "Tu nube", Icons.Outlined.CloudDone) { go { viewModel.openTeleDrive() } }
                SpaceRow("Archivos", "Locales y ZIP", Icons.Outlined.FolderOpen) { go { viewModel.openFileManager() } }
                SpaceRow("Galería", "Fotos y videos", Icons.Outlined.PhotoLibrary) { go { viewModel.openMediaGallery() } }
                SpaceRow("Música", "NeriPlayer", Icons.Outlined.MusicNote) { go { viewModel.openNeriPlayer() } }
                SpaceRow(
                    "Biblioteca",
                    "${state.documents.size} documentos · ${AppUtils.formatBytes(docsBytes)}",
                    Icons.Outlined.LibraryBooks,
                ) {
                    viewModel.selectTab(MainTab.LIBRARY)
                    viewModel.dismissOverlay()
                }
                SpaceRow("Limpiar espacio", "Temporales y caché", Icons.Outlined.CleaningServices) {
                    go { viewModel.openStorageCleaner() }
                }
            }
            if (recent.isNotEmpty()) {
                item { SectionHeader("Recientes") }
                items(recent, key = { it.file.path }) { doc ->
                    SpaceRow(doc.name, AppUtils.formatBytes(doc.sizeBytes), Icons.Outlined.Description) {
                        go { viewModel.openDocumentViewer(doc) }
                    }
                }
            }
        }
        NeriMiniPlayer(onOpen = { go { viewModel.openNeriPlayer() } })
    }
}

@Composable
private fun SpaceRow(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    val extra = LocalChatColors.current
    ListItem(
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, null, tint = extra.accent) },
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    )
}
