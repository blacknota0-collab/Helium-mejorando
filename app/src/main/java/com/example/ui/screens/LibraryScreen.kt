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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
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
import com.example.ui.viewmodel.deleteDocument
import com.example.ui.viewmodel.deleteSkill
import com.example.ui.viewmodel.openDocumentViewer
import com.example.ui.viewmodel.renameDocument
import com.example.ui.viewmodel.saveSkill
import com.example.ui.viewmodel.setDocumentFolder

private const val MAX_DOC_NAME_CHARS = 200
private const val MAX_SKILL_GUIDE_CHARS = 600

/**
 * Minimalist Document Library & Skills overlay opened from Hub.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    onBack: () -> Unit,
    onAddDocument: () -> Unit,
    onAddMarkdown: () -> Unit,
    onNewSkill: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalChatColors.current
    var docsSub by remember { mutableIntStateOf(0) } // 0 = Documentos, 1 = Skills
    var query by remember { mutableStateOf("") }
    var showAddSheet by remember { mutableStateOf(false) }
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("library_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Documentos y skills",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${state.documents.size} documentos · ${state.skills.size} skills",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.mutedText,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showAddSheet = true },
                        modifier = Modifier.testTag("library_add_action"),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Añadir documento o skill")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddSheet = true },
                containerColor = extra.accent,
                contentColor = extra.onAccent,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("library_fab"),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Añadir")
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(bottom = 96.dp),
            ) {
                item {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        SegmentedButton(
                            selected = docsSub == 0,
                            onClick = { docsSub = 0 },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            modifier = Modifier.testTag("library_docs_tab"),
                        ) { Text("Documentos (${state.documents.size})") }
                        SegmentedButton(
                            selected = docsSub == 1,
                            onClick = { docsSub = 1 },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            modifier = Modifier.testTag("library_skills_tab"),
                        ) { Text("Skills (${state.skills.size})") }
                    }
                }

                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = {
                            Text(if (docsSub == 0) "Buscar documento o carpeta…" else "Buscar skill…")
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
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("library_search_input"),
                    )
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
                                                contentDescription = null,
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
                                        Icon(Icons.Outlined.Psychology, contentDescription = null, tint = extra.accent)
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

    if (showAddSheet) {
        AlertDialog(
            onDismissRequest = { showAddSheet = false },
            title = { Text("Añadir a Documentos y skills") },
            text = {
                Column {
                    ListItem(
                        headlineContent = { Text("Añadir documento") },
                        supportingContent = { Text("PDF, DOCX, TXT, MD, CSV o imagen con OCR") },
                        modifier = Modifier.clickable {
                            showAddSheet = false
                            onAddDocument()
                        },
                    )
                    ListItem(
                        headlineContent = { Text("Nueva skill compartida") },
                        supportingContent = { Text("Guía corta reutilizable por todos los agentes") },
                        modifier = Modifier.clickable {
                            showAddSheet = false
                            onNewSkill()
                        },
                    )
                    ListItem(
                        headlineContent = { Text("Importar archivo .md") },
                        supportingContent = { Text("Convertir en agente o skill") },
                        modifier = Modifier.clickable {
                            showAddSheet = false
                            onAddMarkdown()
                        },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showAddSheet = false }) { Text("Cerrar") } },
        )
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
