package com.example.ui.screens.imagestudio

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageGalleryTools
import com.example.data.image.ImageStudioState
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError

// Tamaño de decodificación del thumb. 220px cubre xxhdpi (156dp grid * 3x density)
// con margen. Antes era 440 → ~75% de ahorro en RAM de bitmaps.
private const val THUMB_DECODE_SIZE_PX = 220

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageStudioGalleryTab(
    studio: ImageStudioState,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onEnterSelectionMode: () -> Unit,
    onExitSelectionMode: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectLongClick: (String) -> Unit,
    onToggleSelectAll: () -> Unit,
    onBatchSave: (List<GeneratedImageRecord>) -> Unit,
    onCreateContactSheet: (List<GeneratedImageRecord>) -> Unit,
    onStartTournament: (List<GeneratedImageRecord>) -> Unit,
    onRequestBatchDelete: () -> Unit,
    onAssignSelectedToAlbum: () -> Unit,
    onToggleSelectedVault: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectTagFilter: (String?) -> Unit,
    onOpenAlbums: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenVault: () -> Unit,
    onLockVault: () -> Unit,
    onOpenGalleryTools: () -> Unit,
    onUndoTrash: () -> Unit,
    onOpenRecord: (GeneratedImageRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current

    val topTags = remember(studio.gallery) {
        ImageGalleryTools.collectTopTags(studio.gallery, limit = 8)
    }
    val filteredGallery = remember(
        studio.gallery,
        studio.gallerySearchQuery,
        studio.galleryTagFilter,
        studio.activeAlbumFilter,
        studio.showVaultOnly,
        studio.vaultUnlocked,
    ) {
        if (studio.showVaultOnly && !studio.vaultUnlocked) emptyList()
        else studio.gallery.filter { rec ->
            ImageGalleryTools.matchesSearch(
                record = rec,
                query = studio.gallerySearchQuery,
                tagFilter = studio.galleryTagFilter,
                albumFilter = if (studio.showVaultOnly) null else studio.activeAlbumFilter,
                showVaultOnly = studio.showVaultOnly,
            )
        }
    }
    val selectedRecords = remember(filteredGallery, selectedIds) {
        filteredGallery.filter { it.id in selectedIds }
    }
    val allSelected = remember(filteredGallery, selectedRecords) {
        filteredGallery.isNotEmpty() && selectedRecords.size == filteredGallery.size
    }
    val activeAlbumName = remember(studio.albums, studio.activeAlbumFilter) {
        studio.albums.firstOrNull { it.id == studio.activeAlbumFilter }?.name
    }
    val tournamentList = remember(filteredGallery) {
        filteredGallery.take(8)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Search bar
        if (!selectionMode) {
            OutlinedTextField(
                value = studio.gallerySearchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Buscar prompt, modelo, semilla o #tag") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (studio.gallerySearchQuery.isNotBlank()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("image_gallery_search_input"),
            )

            // Organization controls row: Albums, Vault, Trash, Tools
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = studio.activeAlbumFilter != null && !studio.showVaultOnly,
                    onClick = onOpenAlbums,
                    label = { Text(activeAlbumName ?: "Álbumes (${studio.albums.size})") },
                    leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                FilterChip(
                    selected = studio.showVaultOnly,
                    onClick = {
                        if (studio.showVaultOnly) onLockVault() else onOpenVault()
                    },
                    label = { Text(if (studio.showVaultOnly) "Cerrar bóveda" else "Bóveda") },
                    leadingIcon = {
                        Icon(
                            if (studio.showVaultOnly) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
                AssistChip(
                    onClick = onOpenTrash,
                    label = { Text("Papelera (${studio.trash.size})") },
                    leadingIcon = { Icon(Icons.Outlined.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                AssistChip(
                    onClick = onOpenGalleryTools,
                    label = { Text("WebP / Meta") },
                    leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
            }

            // Separate auto-tags filter row
            if (topTags.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    topTags.forEach { (tag, count) ->
                        key(tag) {
                            val active = studio.galleryTagFilter == tag
                            FilterChip(
                                selected = active,
                                onClick = { onSelectTagFilter(if (active) null else tag) },
                                label = { Text("#$tag ($count)", style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            }
        }

        // Quick Undo bar after soft-deleting to Trash
        if (studio.lastTrashedBatch.isNotEmpty() && !selectionMode) {
            Surface(
                color = extra.accentSoft,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${studio.lastTrashedBatch.size} movida(s) a Papelera",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.accent,
                    )
                    TextButton(onClick = onUndoTrash) { Text("Deshacer") }
                }
            }
        }

        Surface(
            color = if (selectionMode) extra.accentSoft else MaterialTheme.colorScheme.surface,
            tonalElevation = if (selectionMode) 2.dp else 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (!selectionMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${filteredGallery.size} ${if (filteredGallery.size == 1) "imagen" else "imágenes"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (filteredGallery.size >= 2) {
                        TextButton(
                            onClick = { onStartTournament(tournamentList) },
                            modifier = Modifier.testTag("image_gallery_tournament_button"),
                        ) {
                            Icon(Icons.Outlined.EmojiEvents, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Torneo A/B")
                        }
                    }
                    if (filteredGallery.isNotEmpty()) {
                        TextButton(
                            onClick = onEnterSelectionMode,
                            modifier = Modifier.testTag("image_gallery_select_mode_button"),
                        ) {
                            Icon(Icons.Outlined.Checklist, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.image_studio_select_mode))
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onExitSelectionMode, modifier = Modifier.testTag("image_gallery_cancel_selection_button")) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cancelar selección")
                    }
                    Text(
                        "${selectedIds.size}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = extra.accent,
                    )
                    IconButton(enabled = selectedRecords.isNotEmpty(), onClick = onAssignSelectedToAlbum) {
                        Icon(Icons.Outlined.Folder, contentDescription = "Mover a álbum", tint = if (selectedRecords.isNotEmpty()) extra.accent else extra.mutedText)
                    }
                    IconButton(enabled = selectedRecords.isNotEmpty(), onClick = { onToggleSelectedVault(!studio.showVaultOnly) }) {
                        Icon(
                            if (studio.showVaultOnly) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                            contentDescription = if (studio.showVaultOnly) "Sacar de bóveda" else "Mover a bóveda",
                            tint = if (selectedRecords.isNotEmpty()) extra.accent else extra.mutedText,
                        )
                    }
                    IconButton(enabled = selectedRecords.size >= 2, onClick = { onStartTournament(selectedRecords) }) {
                        Icon(Icons.Outlined.EmojiEvents, contentDescription = "Torneo A/B", tint = if (selectedRecords.size >= 2) extra.accent else extra.mutedText)
                    }
                    IconButton(enabled = selectedRecords.size >= 2, onClick = { onCreateContactSheet(selectedRecords) }) {
                        Icon(Icons.Outlined.GridView, contentDescription = "Hoja de contactos", tint = if (selectedRecords.size >= 2) extra.accent else extra.mutedText)
                    }
                    IconButton(onClick = onToggleSelectAll) {
                        Icon(
                            Icons.Outlined.SelectAll,
                            contentDescription = if (allSelected) "Deseleccionar todas" else "Seleccionar todas",
                            tint = if (allSelected) extra.accent else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(enabled = selectedRecords.isNotEmpty(), onClick = { onBatchSave(selectedRecords) }) {
                        Icon(Icons.Outlined.Download, contentDescription = "Guardar seleccionadas", tint = if (selectedRecords.isNotEmpty()) extra.accent else extra.mutedText)
                    }
                    IconButton(enabled = selectedRecords.isNotEmpty(), onClick = onRequestBatchDelete) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Mover a papelera", tint = if (selectedRecords.isNotEmpty()) StatusError else extra.mutedText)
                    }
                }
            }
        }

        if (filteredGallery.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    when {
                        studio.showVaultOnly -> "No hay imágenes en tu bóveda privada."
                        studio.gallerySearchQuery.isNotBlank() || studio.galleryTagFilter != null || studio.activeAlbumFilter != null ->
                            "Ninguna imagen coincide con el filtro actual."
                        else -> stringResource(R.string.image_studio_gallery_empty)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = extra.mutedText,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                // Evita precargar items fuera de pantalla de más.
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                items(
                    items = filteredGallery,
                    key = { it.id },
                    // Todos los items son imágenes: permite a Compose reutilizar
                    // subcomposición entre celdas.
                    contentType = { "image_card" },
                ) { record ->
                    GalleryImageCard(
                        record = record,
                        selectionMode = selectionMode,
                        isSelected = record.id in selectedIds,
                        accentColor = extra.accent,
                        borderColor = extra.border,
                        onOpen = { onOpenRecord(record) },
                        onToggleSelect = { onToggleSelect(record.id) },
                        onLongClick = { onSelectLongClick(record.id) },
                    )
                }
            }
        }
    }
}

/**
 * Card individual de la galería.
 * Extraído a composable separado + `key` en el grid para que al togglear la selección
 * solo se recomponga el card afectado, no todo el grid.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryImageCard(
    record: GeneratedImageRecord,
    selectionMode: Boolean,
    isSelected: Boolean,
    accentColor: Color,
    borderColor: Color,
    onOpen: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongClick: () -> Unit,
) {
    val context = LocalContext.current

    // ImageRequest memoizado: antes se construía en cada recomposición del item.
    // Incluye lastModified en la memoryCacheKey para invalidar si el archivo cambia
    // (ej: compresión WebP). RGB_565 reduce ~50% la RAM del bitmap decodificado.
    val imageRequest = remember(record.file.absolutePath, record.file.lastModified()) {
        ImageRequest.Builder(context)
            .data(record.file)
            .size(THUMB_DECODE_SIZE_PX)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .memoryCacheKey("${record.id}_${record.file.lastModified()}")
            .crossfade(true)
            .build()
    }
    val isWebP = remember(record.file.absolutePath) {
        record.file.extension.equals("webp", true)
    }
    val placeholder = remember(borderColor) { ColorPainter(borderColor) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .border(
                width = if (isSelected) 2.5.dp else 1.dp,
                color = if (isSelected) accentColor else borderColor,
                shape = RoundedCornerShape(16.dp),
            )
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelect() else onOpen() },
                onLongClick = onLongClick,
            ),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            ) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = record.prompt.ifBlank { "Imagen generada" },
                    contentScale = ContentScale.Crop,
                    placeholder = placeholder,
                    error = placeholder,
                    modifier = Modifier.fillMaxSize(),
                )
                if (isWebP) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    ) { Text("WebP", color = Color.White, style = MaterialTheme.typography.labelSmall) }
                }
                if (selectionMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                if (isSelected) accentColor.copy(alpha = 0.20f)
                                else Color.Black.copy(alpha = 0.14f),
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                    ) {
                        if (isSelected) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Seleccionada",
                                tint = accentColor,
                                modifier = Modifier
                                    .size(26.dp)
                                    .background(Color.White, CircleShape),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                                    .border(2.dp, Color.White, CircleShape),
                            )
                        }
                    }
                }
            }
            Text(
                text = record.prompt.ifBlank { record.modelName },
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
    }
}