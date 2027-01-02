package com.example.ui.screens

import com.example.ui.viewmodel.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DocumentInfo
import com.example.data.model.Skill
import com.example.data.model.TextProcessing
import com.example.data.util.AppUtils
import com.example.ui.components.EmptyStateArt
import com.example.ui.components.SectionHeader
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.openFileManager
import com.example.ui.viewmodel.openMediaGallery
import com.example.ui.viewmodel.openNeriPlayer
import com.example.ui.viewmodel.openSpaceMusic
import com.example.ui.viewmodel.openSpacePhotos
import com.example.ui.viewmodel.openSpaceTeleDrive
import com.example.ui.viewmodel.openSpaceVideo
import com.example.ui.viewmodel.openTeleDrive
import com.example.ui.viewmodel.openUnifiedSpace
import com.example.ui.viewmodel.renameDocument

private const val MAX_DOC_NAME_CHARS = 200
private const val MAX_SKILL_GUIDE_CHARS = 600

/**
 * Pestaña «Espacio» (MainTab.LIBRARY):
 * 3 segmentos Local / TeleDrive / Docs-Skills según documento maestro.
 */
@Composable
fun LibraryScreen(
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    modifier: Modifier = Modifier,
) {
    val extra = LocalChatColors.current
    val haptic = LocalHapticFeedback.current
    // 0 = Local, 1 = TeleDrive, 2 = Docs/Skills
    var segment by remember { mutableIntStateOf(2) }
    var docsSub by remember { mutableIntStateOf(0) } // 0 = Documentos, 1 = Skills (dentro de Docs/Skills)
    var query by remember { mutableStateOf("") }
    var docForOptions by remember { mutableStateOf<DocumentInfo?>(null) }
    var docForRename by remember { mutableStateOf<DocumentInfo?>(null) }
    var docForFolder by remember { mutableStateOf<DocumentInfo?>(null) }
    var skillForEdit by remember { mutableStateOf<Pair<Int, Skill>?>(null) }

    fun tap(block: () -> Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        block()
    }

    val normQ = remember(query) {
        TextProcessing.normalizeForSearch(query.trim())
    }
    val filteredDocs = remember(state.documents, normQ) {
        state.documents.filter {
            normQ.isEmpty() || TextProcessing.normalizeForSearch("${it.name} ${it.folder} ${it.ownerAgent}").contains(normQ)
        }
    }
    val filteredSkills = remember(state.skills, normQ) {
        state.skills.mapIndexed { i, s -> i to s }.filter { (_, s) ->
            normQ.isEmpty() || TextProcessing.normalizeForSearch("${s.name} ${s.guide}").contains(normQ)
        }
    }
    val groupedDocs = remember(filteredDocs) {
        filteredDocs.groupBy { it.folder.ifBlank { "General" } }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(
                    text = "Espacio",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = when (segment) {
                        0 -> "Archivos y media locales"
                        1 -> "Nube TeleDrive"
                        else -> "${state.documents.size} documentos · ${state.skills.size} skills"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )
            }
        }

        item {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                SegmentedButton(
                    selected = segment == 0,
                    onClick = { segment = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                ) { Text("Local") }
                SegmentedButton(
                    selected = segment == 1,
                    onClick = { segment = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                ) { Text("TeleDrive") }
                SegmentedButton(
                    selected = segment == 2,
                    onClick = { segment = 2 },
                    shape = SegmentedButtonDefaults.itemShape(2, 3),
                ) { Text("Docs/Skills") }
            }
        }

        // Buscador: oculto en TeleDrive (segment 1) según maestro
        if (segment != 1) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            when {
                                segment == 0 -> "Buscar en local…"
                                docsSub == 0 -> "Buscar documento o carpeta…"
                                else -> "Buscar skill…"
                            },
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = extra.mutedText) },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = extra.accent,
                        unfocusedBorderColor = extra.border,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        when (segment) {
            0 -> {
                // —— Local ——
                item {
                    SpaceQuickRow(
                        title = "Gestor de archivos",
                        subtitle = "Locales, ZIP y SAF",
                        icon = Icons.Outlined.FolderOpen,
                    ) { tap { viewModel.openFileManager() } }
                    SpaceQuickRow(
                        title = "Fotos",
                        subtitle = "Galería local",
                        icon = Icons.Outlined.PhotoLibrary,
                    ) { tap { viewModel.openSpacePhotos() } }
                    SpaceQuickRow(
                        title = "Música",
                        subtitle = "NeriPlayer",
                        icon = Icons.Outlined.MusicNote,
                    ) { tap { viewModel.openSpaceMusic() } }
                    SpaceQuickRow(
                        title = "Video",
                        subtitle = "Galería / Video Studio",
                        icon = Icons.Outlined.VideoLibrary,
                    ) { tap { viewModel.openSpaceVideo() } }
                    SpaceQuickRow(
                        title = "Espacio unificado",
                        subtitle = "Todo junto con filtros",
                        icon = Icons.Outlined.Folder,
                    ) { tap { viewModel.openUnifiedSpace() } }
                }
            }
            1 -> {
                // —— TeleDrive ——
                item {
                    SpaceQuickRow(
                        title = "Abrir TeleDrive",
                        subtitle = "Explorar y sincronizar nube",
                        icon = Icons.Outlined.CloudDone,
                    ) { tap { viewModel.openTeleDrive() } }
                    SpaceQuickRow(
                        title = "Espacio · TeleDrive",
                        subtitle = "Vista unificada origen nube",
                        icon = Icons.Outlined.Folder,
                    ) { tap { viewModel.openSpaceTeleDrive() } }
                    SpaceQuickRow(
                        title = "Galería (local + nube)",
                        subtitle = "Fotos y videos unidos",
                        icon = Icons.Outlined.PhotoLibrary,
                    ) { tap { viewModel.openMediaGallery() } }
                }
            }
            else -> {
                // —— Docs / Skills ——
                item {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        SegmentedButton(
                            selected = docsSub == 0,
                            onClick = { docsSub = 0 },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) { Text("Documentos (${state.documents.size})") }
                        SegmentedButton(
                            selected = docsSub == 1,
                            onClick = { docsSub = 1 },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) { Text("Skills (${state.skills.size})") }
                    }
                }

                if (docsSub == 0) {
                    if (filteredDocs.isEmpty()) {
                        item {
                            EmptyStateArt(
                                title = "Sin documentos",
                                subtitle = "Pulsa + para añadir PDF, DOCX, TXT, MD o imágenes escaneadas con OCR.",
                            )
                        }
                    } else {
                        groupedDocs.forEach { (folder, docs) ->
                            item(key = "folder_$folder") {
                                SectionHeader(folder)
                            }
                            items(docs, key = { it.file.path }) { doc ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                        .border(1.dp, extra.border, RoundedCornerShape(18.dp))
                                        .clip(RoundedCornerShape(18.dp))
                                        .pressScale()
                                        .clickable { viewModel.openDocumentViewer(doc) },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(extra.accentSoft),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                if (doc.name.endsWith(".pdf", ignoreCase = true)) {
                                                    Icons.Outlined.PictureAsPdf
                                                } else {
                                                    Icons.Outlined.Description
                                                },
                                                null,
                                                tint = extra.accent,
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = doc.name,
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = AppUtils.formatBytes(doc.sizeBytes),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = extra.mutedText,
                                            )
                                        }
                                        IconButton(onClick = { docForOptions = doc }) {
                                            Icon(Icons.Outlined.MoreVert, contentDescription = "Opciones")
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (filteredSkills.isEmpty()) {
                        item {
                            EmptyStateArt(
                                title = "Sin skills todavía",
                                subtitle = "Las skills son guías cortas que tus agentes consultan automáticamente.",
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = filteredSkills,
                            key = { _, pair -> "${pair.first}_${pair.second.name}" },
                        ) { _, (origIdx, skill) ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .border(1.dp, extra.border, RoundedCornerShape(18.dp))
                                    .clip(RoundedCornerShape(18.dp))
                                    .pressScale()
                                    .clickable { skillForEdit = origIdx to skill },
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(extra.accentSoft),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Outlined.Psychology, null, tint = extra.accent)
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = skill.name,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = skill.guide.take(80),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extra.mutedText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    docForOptions?.let { doc ->
        AlertDialog(
            onDismissRequest = { docForOptions = null },
            title = { Text(doc.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    TextButton(onClick = {
                        docForOptions = null
                        docForRename = doc
                    }) { Text("Renombrar") }
                    TextButton(onClick = {
                        docForOptions = null
                        docForFolder = doc
                    }) { Text("Mover de carpeta") }
                    TextButton(onClick = {
                        viewModel.deleteDocument(doc)
                        docForOptions = null
                    }) {
                        Text("Eliminar", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { docForOptions = null }) { Text("Cerrar") }
            },
        )
    }

    docForRename?.let { doc ->
        var name by remember(doc) { mutableStateOf(doc.name) }
        AlertDialog(
            onDismissRequest = { docForRename = null },
            title = { Text("Renombrar") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= MAX_DOC_NAME_CHARS) name = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameDocument(doc, name.trim())
                    docForRename = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { docForRename = null }) { Text("Cancelar") } },
        )
    }

    docForFolder?.let { doc ->
        var folder by remember(doc) { mutableStateOf(doc.folder) }
        AlertDialog(
            onDismissRequest = { docForFolder = null },
            title = { Text("Carpeta") },
            text = {
                OutlinedTextField(
                    value = folder,
                    onValueChange = { if (it.length <= MAX_DOC_NAME_CHARS) folder = it },
                    label = { Text("Nombre (vacío = General)") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setDocumentFolder(doc, folder.trim())
                    docForFolder = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { docForFolder = null }) { Text("Cancelar") } },
        )
    }

    skillForEdit?.let { (idx, skill) ->
        var name by remember(skill) { mutableStateOf(skill.name) }
        var guide by remember(skill) { mutableStateOf(skill.guide) }
        AlertDialog(
            onDismissRequest = { skillForEdit = null },
            title = { Text("Editar skill") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= MAX_DOC_NAME_CHARS) name = it },
                        label = { Text("Título") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = guide,
                        onValueChange = { if (it.length <= MAX_SKILL_GUIDE_CHARS) guide = it },
                        label = { Text("Guía (máx. 600)") },
                        supportingText = {
                            Text("${guide.length}/$MAX_SKILL_GUIDE_CHARS caracteres")
                        },
                        minLines = 4,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveSkill(name.trim(), guide.trim(), idx)
                    skillForEdit = null
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.deleteSkill(idx)
                    skillForEdit = null
                }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}

@Composable
private fun SpaceQuickRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
