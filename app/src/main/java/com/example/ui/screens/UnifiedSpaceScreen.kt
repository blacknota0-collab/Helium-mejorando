package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.SpaceItemType
import com.example.data.model.SpaceSource
import com.example.data.util.AppUtils
import com.example.ui.components.NeriMiniPlayer
import com.example.ui.components.SectionHeader
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainTab
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.openFromSpace
import com.example.ui.viewmodel.openMediaGallery
import com.example.ui.viewmodel.openNeriPlayer
import com.example.ui.viewmodel.openStorageCleaner
import com.example.ui.viewmodel.openTeleDrive
import com.example.ui.viewmodel.openFileManager

/**
 * Vista unificada «Espacio»: Local / TeleDrive / accesos a Docs y multimedia.
 * Consolida Galería, Música, Video, Archivos y TeleDrive en un solo flujo.
 */
@Composable
fun UnifiedSpaceScreen(
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    initialSource: SpaceSource = SpaceSource.LOCAL,
    initialFilter: SpaceItemType = SpaceItemType.TODO,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current

    var sourceIndex by remember {
        mutableIntStateOf(if (initialSource == SpaceSource.TELEDRIVE) 1 else 0)
    }
    var filter by remember { mutableStateOf(initialFilter) }

    val recent = remember(state.documents) {
        state.documents.sortedByDescending { it.lastModified }.take(12)
    }
    val docsBytes = remember(state.documents) {
        state.documents.sumOf { it.sizeBytes }
    }

    fun go(block: () -> Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        viewModel.openFromSpace(block)
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { viewModel.dismissOverlay() }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver")
            }
            Text("Espacio", style = MaterialTheme.typography.headlineMedium)
        }

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            SegmentedButton(
                selected = sourceIndex == 0,
                onClick = { sourceIndex = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            ) { Text("Local") }
            SegmentedButton(
                selected = sourceIndex == 1,
                onClick = { sourceIndex = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            ) { Text("TeleDrive") }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SpaceItemType.entries.forEach { type ->
                FilterChip(
                    selected = filter == type,
                    onClick = { filter = type },
                    label = { Text(type.label()) },
                )
            }
        }

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item {
                if (sourceIndex == 1) {
                    SpaceRow(
                        title = "Abrir TeleDrive",
                        subtitle = "Sincronizar y explorar nube",
                        icon = Icons.Outlined.CloudDone,
                    ) { go { viewModel.openTeleDrive() } }
                } else {
                    when (filter) {
                        SpaceItemType.FOTOS, SpaceItemType.VIDEO, SpaceItemType.TODO -> {
                            SpaceRow("Galería", "Fotos y videos locales", Icons.Outlined.PhotoLibrary) {
                                go { viewModel.openMediaGallery() }
                            }
                        }
                        else -> Unit
                    }
                    if (filter == SpaceItemType.MUSICA || filter == SpaceItemType.TODO) {
                        SpaceRow("Música", "NeriPlayer", Icons.Outlined.MusicNote) {
                            go { viewModel.openNeriPlayer() }
                        }
                    }
                    if (filter == SpaceItemType.VIDEO || filter == SpaceItemType.TODO) {
                        SpaceRow("Video", "Video Studio / galería", Icons.Outlined.VideoLibrary) {
                            go { viewModel.openMediaGallery() }
                        }
                    }
                    if (filter == SpaceItemType.CARPETAS || filter == SpaceItemType.TODO) {
                        SpaceRow("Archivos", "Locales y ZIP", Icons.Outlined.FolderOpen) {
                            go { viewModel.openFileManager() }
                        }
                    }
                    if (filter == SpaceItemType.DOCS || filter == SpaceItemType.TODO) {
                        SpaceRow(
                            "Biblioteca",
                            "${state.documents.size} documentos · ${AppUtils.formatBytes(docsBytes)}",
                            Icons.Outlined.LibraryBooks,
                        ) {
                            viewModel.selectTab(MainTab.LIBRARY)
                            viewModel.dismissOverlay()
                        }
                    }
                    SpaceRow("Limpiar espacio", "Temporales y caché", Icons.Outlined.CleaningServices) {
                        go { viewModel.openStorageCleaner() }
                    }
                }
            }

            if (sourceIndex == 0 &&
                (filter == SpaceItemType.DOCS || filter == SpaceItemType.TODO) &&
                recent.isNotEmpty()
            ) {
                item { SectionHeader("Recientes") }
                items(recent, key = { it.file.path }) { doc ->
                    SpaceRow(
                        title = doc.name,
                        subtitle = AppUtils.formatBytes(doc.sizeBytes),
                        icon = Icons.Outlined.Description,
                    ) {
                        go { viewModel.openDocumentViewer(doc) }
                    }
                }
            }
        }

        NeriMiniPlayer(onOpen = { go { viewModel.openNeriPlayer() } })
    }
}

private fun SpaceItemType.label(): String = when (this) {
    SpaceItemType.TODO -> "Todo"
    SpaceItemType.FOTOS -> "Fotos"
    SpaceItemType.MUSICA -> "Música"
    SpaceItemType.VIDEO -> "Video"
    SpaceItemType.DOCS -> "Docs"
    SpaceItemType.CARPETAS -> "Carpetas"
}

@Composable
private fun SpaceRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    val extra = LocalChatColors.current
    ListItem(
        headlineContent = {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, contentDescription = null, tint = extra.accent) },
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(18.dp))
            .pressScale()
            .clickable(onClick = onClick),
    )
}
