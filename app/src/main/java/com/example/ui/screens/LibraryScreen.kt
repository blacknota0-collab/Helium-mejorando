package com.example.ui.screens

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DocumentInfo
import com.example.data.model.Skill
import com.example.data.model.TextProcessing
import com.example.data.util.AppUtils
import com.example.ui.components.EmptyStateArt
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.renameDocument
import com.example.ui.viewmodel.openUnifiedSpace

private const val MAX_DOC_NAME_CHARS = 200
private const val MAX_SKILL_GUIDE_CHARS = 600

@Composable
fun LibraryScreen(
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    modifier: Modifier = Modifier,
) {
    val extra = LocalChatColors.current
    var segment by remember { mutableIntStateOf(0) } // 0 = Documentos, 1 = Skills
    var query by remember { mutableStateOf("") }
    var docForOptions by remember { mutableStateOf<DocumentInfo?>(null) }
    var docForRename by remember { mutableStateOf<DocumentInfo?>(null) }
    var docForFolder by remember { mutableStateOf<DocumentInfo?>(null) }
    var skillForEdit by remember { mutableStateOf<Pair<Int, Skill>?>(null) }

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
                    text = "Biblioteca",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${state.documents.size} documentos · ${state.skills.size} skills compartidas",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )
            }
        }

        item {
            ListItem(
                headlineContent = { Text("Espacio") },
                supportingContent = { Text("Archivos, nube, fotos y música") },
                leadingContent = { Icon(Icons.Outlined.Folder, null, tint = extra.accent) },
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { viewModel.openUnifiedSpace() },
            )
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
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text("Documentos (${state.documents.size})") }
                SegmentedButton(
                    selected = segment == 1,
                    onClick = { segment = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text("Skills (${state.skills.size})") }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(if (segment == 0) "Buscar documento o carpeta…" else "Buscar skill…") },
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

        if (segment == 0) {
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
                        SectionHeader("📁 $folder")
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
                                .clickable { viewModel.openDocumentViewer(doc) },
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(extra.accentSoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Outlined.Description, null, tint = extra.accent)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = doc.name,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${doc.ownerAgent.ifBlank { "Todos los agentes" }} · ${formatKb(doc.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extra.mutedText,
                                    )
                                }
                                IconButton(onClick = { docForOptions = doc }) {
                                    Icon(
                                        Icons.Outlined.MoreVert,
                                        contentDescription = "Opciones del documento",
                                        tint = extra.mutedText,
                                    )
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
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = skill.guide,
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

    docForOptions?.let { doc ->
        AlertDialog(
            onDismissRequest = { docForOptions = null },
            title = { Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    ListItem(
                        headlineContent = { Text("Todos los agentes") },
                        modifier = Modifier.clickable {
                            viewModel.setDocumentOwner(doc, "")
                            docForOptions = null
                        },
                    )
                    state.agents.forEach { agent ->
                        key(agent.name) {
                            ListItem(
                                headlineContent = { Text("Solo ${agent.name}") },
                                modifier = Modifier.clickable {
                                    viewModel.setDocumentOwner(doc, agent.name)
                                    docForOptions = null
                                },
                            )
                        }
                    }
                    ListItem(
                        headlineContent = { Text("Renombrar documento") },
                        modifier = Modifier.clickable {
                            docForRename = doc
                            docForOptions = null
                        },
                    )
                    val ext = doc.file.extension.lowercase()
                    if (ext == "md" || ext == "txt") {
                        ListItem(
                            headlineContent = { Text("Exportar como PDF") },
                            leadingContent = { Icon(Icons.Outlined.PictureAsPdf, null, tint = extra.accent) },
                            modifier = Modifier.clickable {
                                viewModel.prepareDocumentPdfExport(doc)
                                docForOptions = null
                            },
                        )
                    }
                    ListItem(
                        headlineContent = { Text("Mover a carpeta…") },
                        leadingContent = { Icon(Icons.Outlined.Folder, null) },
                        modifier = Modifier.clickable {
                            docForFolder = doc
                            docForOptions = null
                        },
                    )
                    ListItem(
                        headlineContent = { Text("Eliminar documento", color = MaterialTheme.colorScheme.error) },
                        modifier = Modifier.clickable {
                            viewModel.deleteDocument(doc)
                            docForOptions = null
                        },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { docForOptions = null }) { Text("Cerrar") } },
        )
    }

    docForRename?.let { doc ->
        var newName by remember(doc) { mutableStateOf(doc.name) }
        AlertDialog(
            onDismissRequest = { docForRename = null },
            title = { Text("Renombrar documento") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { if (it.length <= MAX_DOC_NAME_CHARS) newName = it },
                    label = { Text("Nuevo nombre") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameDocument(doc, newName.trim())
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

private fun formatKb(bytes: Long): String = AppUtils.formatBytes(bytes)