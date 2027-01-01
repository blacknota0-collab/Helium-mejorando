package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.Agent
import com.example.data.model.ContactItem
import com.example.data.model.ModelSlot
import com.example.ui.screens.AgentEditorDialog
import com.example.ui.screens.AgentGeneratorDialog
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ContactOptionsDialog
import com.example.ui.screens.ContactsListScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MarkdownImportDialog
import com.example.ui.screens.NewGroupDialog
import com.example.ui.screens.PdfImportModeDialog
import com.example.ui.screens.PhotoQuestionDialog
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ReminderDialog
import com.example.ui.screens.ToolOverlayHost
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainTab
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.createGroup
import com.example.ui.viewmodel.deleteAgentOrGroup
import com.example.ui.viewmodel.deleteCustomCatalogAgent
import com.example.ui.viewmodel.duplicateAgent
import com.example.ui.viewmodel.duplicateCustomCatalogAgent
import com.example.ui.viewmodel.exportCustomCatalogAgentsJson
import com.example.ui.viewmodel.importCustomCatalogAgentsJson
import com.example.ui.viewmodel.saveAgent
import com.example.ui.viewmodel.saveGeneratedAgentToCatalog
import com.example.ui.viewmodel.saveGeneratedAgents
import com.example.ui.viewmodel.togglePinned
import com.example.ui.viewmodel.updateCustomCatalogAgent

private data class NavDest(
    val tab: MainTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val mainDestinations = listOf(
    NavDest(MainTab.CHATS, "Chats", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    NavDest(MainTab.GROUPS, "Grupos", Icons.Rounded.Groups, Icons.Outlined.Groups),
    NavDest(MainTab.TOOLS, "Herramientas", Icons.Rounded.Build, Icons.Outlined.Build),
    NavDest(MainTab.LIBRARY, "Biblioteca", Icons.Rounded.FolderCopy, Icons.Outlined.FolderCopy),
    NavDest(MainTab.PROFILE, "Tú", Icons.Rounded.Person, Icons.Outlined.PersonOutline),
)

@Composable
internal fun ChatLocalRootApp(
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    onPickModel: (ModelSlot) -> Unit,
    onPickDocument: () -> Unit,
    onPickMarkdown: () -> Unit,
    onPickPhoto: () -> Unit,
    onTakePhoto: () -> Unit,
    onScanCamera: () -> Unit,
    onScanGallery: () -> Unit,
    onPickBackupFolder: () -> Unit,
    onExportBackupZip: () -> Unit,
    onPickRestoreZip: () -> Unit,
    onExportTxt: (String) -> Unit,
    onExportPdf: (String) -> Unit,
    onExportMd: (String) -> Unit,
    onRequestVoice: () -> Unit,
    onPickImageModelZip: () -> Unit,
) {
    val extra = LocalChatColors.current

    var showAgentEditor by remember { mutableStateOf<Pair<Boolean, Agent?>>(false to null) }
    var showAgentGenerator by remember { mutableStateOf(false) }
    var showNewGroup by remember { mutableStateOf(false) }
    var showLibraryAddSheet by remember { mutableStateOf(false) }
    var showNewSkillDialog by remember { mutableStateOf(false) }
    var contactForOptions by remember { mutableStateOf<ContactItem?>(null) }
    var contactForTag by remember { mutableStateOf<ContactItem?>(null) }

    BackHandler(enabled = state.toolOverlay == null && state.openContact != null) {
        viewModel.closeChat()
    }
    BackHandler(enabled = state.toolOverlay == null && state.openContact == null && state.activeTab != MainTab.CHATS) {
        viewModel.selectTab(MainTab.CHATS)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val isWide = maxWidth >= 600.dp
        val useSplitPane = when (state.settings.splitPaneMode) {
            2 -> true
            1 -> isWide
            else -> false
        } && (state.activeTab == MainTab.CHATS || state.activeTab == MainTab.GROUPS) && state.openContact != null

        val showFullChat = state.openContact != null && !useSplitPane

        if (showFullChat) {
            ChatScreen(
                contact = state.openContact,
                state = state,
                viewModel = viewModel,
                showBackButton = true,
                onPickPhoto = onPickPhoto,
                onTakePhoto = onTakePhoto,
                onPickDocument = onPickDocument,
                onRequestVoice = onRequestVoice,
            )
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                floatingActionButton = {
                    val showFab = !useSplitPane && (
                        state.activeTab == MainTab.CHATS ||
                            state.activeTab == MainTab.GROUPS ||
                            state.activeTab == MainTab.LIBRARY
                        )
                    if (showFab) {
                        FloatingActionButton(
                            onClick = {
                                when (state.activeTab) {
                                    MainTab.CHATS -> showAgentEditor = true to null
                                    MainTab.GROUPS -> showNewGroup = true
                                    MainTab.LIBRARY -> showLibraryAddSheet = true
                                }
                            },
                            containerColor = extra.accent,
                            contentColor = extra.onAccent,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.testTag("main_fab"),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Crear nuevo")
                        }
                    }
                },
                bottomBar = {
                    if (!isWide) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                        ) {
                            mainDestinations.forEach { dest ->
                                val selected = state.activeTab == dest.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = {
                                        Icon(
                                            if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label,
                                        )
                                    },
                                    label = { Text(dest.label, maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = extra.accent,
                                        selectedTextColor = extra.accent,
                                        indicatorColor = extra.accentSoft,
                                    ),
                                    modifier = Modifier.testTag("nav_${dest.tab.name.lowercase()}"),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .statusBarsPadding(),
                ) {
                    if (isWide) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight(),
                        ) {
                            Spacer(Modifier.padding(top = 12.dp))
                            mainDestinations.forEach { dest ->
                                val selected = state.activeTab == dest.tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = { Icon(if (selected) dest.selectedIcon else dest.unselectedIcon, contentDescription = dest.label) },
                                    label = { Text(dest.label, maxLines = 1) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = extra.accent,
                                        selectedTextColor = extra.accent,
                                        indicatorColor = extra.accentSoft,
                                    ),
                                )
                            }
                        }
                    }

                    val activePaneWeight = if (useSplitPane) 0.38f else 1f
                    Box(modifier = Modifier.weight(activePaneWeight).fillMaxHeight()) {
                        AnimatedContent(
                            targetState = state.activeTab,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                            label = "main_tab_transition",
                        ) { tab ->
                            when (tab) {
                                MainTab.CHATS -> ContactsListScreen(
                                    state = state,
                                    isGroupTab = false,
                                    onSearchChange = { viewModel.updateHomeSearch(it) },
                                    onSelectTag = { viewModel.setTagFilter(it) },
                                    onOpenContact = { viewModel.openChat(it) },
                                    onLongPressContact = { contactForOptions = it },
                                    onOpenSearchResult = { res -> viewModel.openChat(res.contact, state.homeSearchQuery, 0) },
                                    onOpenTools = { viewModel.selectTab(MainTab.TOOLS) },
                                    onOpenFavorites = { viewModel.openFavorites() },
                                    onOpenArchived = { viewModel.openArchivedList(isGroup = false) },
                                    onOpenAgentGenerator = { showAgentGenerator = true },
                                )
                                MainTab.GROUPS -> ContactsListScreen(
                                    state = state,
                                    isGroupTab = true,
                                    onSearchChange = { viewModel.updateHomeSearch(it) },
                                    onSelectTag = { viewModel.setTagFilter(it) },
                                    onOpenContact = { viewModel.openChat(it) },
                                    onLongPressContact = { contactForOptions = it },
                                    onOpenSearchResult = { res -> viewModel.openChat(res.contact, state.homeSearchQuery, 0) },
                                    onOpenTools = { viewModel.selectTab(MainTab.TOOLS) },
                                    onOpenFavorites = { viewModel.openFavorites() },
                                    onOpenArchived = { viewModel.openArchivedList(isGroup = true) },
                                    onOpenAgentGenerator = { showAgentGenerator = true },
                                )
                                MainTab.TOOLS -> ToolsScreen(
                                    state = state,
                                    viewModel = viewModel,
                                    onScanOcrCamera = onScanCamera,
                                    onScanOcrGallery = onScanGallery,
                                    onOpenAgentGenerator = { showAgentGenerator = true },
                                )
                                MainTab.LIBRARY -> LibraryScreen(state = state, viewModel = viewModel)
                                MainTab.PROFILE -> ProfileScreen(
                                    state = state,
                                    viewModel = viewModel,
                                    onPickModel = onPickModel,
                                    onPickBackupFolder = onPickBackupFolder,
                                    onExportBackupZip = onExportBackupZip,
                                    onPickRestoreZip = onPickRestoreZip,
                                )
                            }
                        }
                    }

                    if (useSplitPane) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(extra.border),
                        )
                        Box(modifier = Modifier.weight(0.62f).fillMaxHeight()) {
                            ChatScreen(
                                contact = state.openContact,
                                state = state,
                                viewModel = viewModel,
                                showBackButton = false,
                                onPickPhoto = onPickPhoto,
                                onTakePhoto = onTakePhoto,
                                onPickDocument = onPickDocument,
                                onRequestVoice = onRequestVoice,
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = state.toolOverlay != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            state.toolOverlay?.let { overlay ->
                ToolOverlayHost(
                    overlay = overlay,
                    state = state,
                    viewModel = viewModel,
                    onScanCamera = onScanCamera,
                    onScanGallery = onScanGallery,
                    onPickImageModelZip = onPickImageModelZip,
                )
            }
        }
    }

    if (showAgentEditor.first) {
        AgentEditorDialog(
            initialAgent = showAgentEditor.second,
            onSave = { agent, isEdit -> viewModel.saveAgent(agent, isEdit) },
            onDismiss = { showAgentEditor = false to null },
        )
    }

    if (showAgentGenerator) {
        AgentGeneratorDialog(
            existingAgents = state.agents,
            customCatalogAgents = state.customCatalogAgents,
            onSaveSelected = { generated -> viewModel.saveGeneratedAgents(generated) },
            onSaveToCatalog = { agent, isFromRandom ->
                viewModel.saveGeneratedAgentToCatalog(agent, isFromRandom)
            },
            onUpdateCustomAgent = { updated -> viewModel.updateCustomCatalogAgent(updated) },
            onDuplicateCustomAgent = { id -> viewModel.duplicateCustomCatalogAgent(id) },
            onDeleteCustomAgent = { id -> viewModel.deleteCustomCatalogAgent(id) },
            onImportCustomJson = { json -> viewModel.importCustomCatalogAgentsJson(json) },
            onExportCustomJson = { viewModel.exportCustomCatalogAgentsJson() },
            onShowToast = { msg -> viewModel.emitToast(msg) },
            onDismiss = { showAgentGenerator = false },
        )
    }

    if (showNewGroup) {
        NewGroupDialog(
            agents = state.agents,
            onCreate = { name, members -> viewModel.createGroup(name, members) },
            onDismiss = { showNewGroup = false },
        )
    }

    contactForOptions?.let { contact ->
        ContactOptionsDialog(
            contact = contact,
            onTogglePin = { viewModel.togglePinned(contact) },
            onTag = { contactForTag = contact },
            onEditAgent = { showAgentEditor = true to contact.members.firstOrNull() },
            onDuplicateAgent = {
                contact.members.firstOrNull()?.let { viewModel.duplicateAgent(it) }
            },
            onClearMessages = { viewModel.clearChatMessages(contact) },
            onDelete = { viewModel.deleteAgentOrGroup(contact) },
            onDismiss = { contactForOptions = null },
        )
    }

    contactForTag?.let { contact ->
        var tag by remember(contact) { mutableStateOf(contact.tag) }
        AlertDialog(
            onDismissRequest = { contactForTag = null },
            title = { Text("Etiqueta para ${contact.name}") },
            text = {
                OutlinedTextField(
                    value = tag,
                    onValueChange = { tag = it },
                    placeholder = { Text("Trabajo, Estudio, Personal…") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setContactTag(contact, tag)
                    contactForTag = null
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.setContactTag(contact, "")
                    contactForTag = null
                }) { Text("Quitar") }
            },
        )
    }

    if (showLibraryAddSheet) {
        AlertDialog(
            onDismissRequest = { showLibraryAddSheet = false },
            title = { Text("Añadir a Biblioteca") },
            text = {
                Column {
                    ListItem(
                        headlineContent = { Text("Añadir documento") },
                        supportingContent = { Text("PDF, DOCX, TXT, MD, CSV o imagen con OCR") },
                        modifier = Modifier.clickable {
                            showLibraryAddSheet = false
                            onPickDocument()
                        },
                    )
                    ListItem(
                        headlineContent = { Text("Nueva skill compartida") },
                        supportingContent = { Text("Guía corta reutilizable por todos los agentes") },
                        modifier = Modifier.clickable {
                            showLibraryAddSheet = false
                            showNewSkillDialog = true
                        },
                    )
                    ListItem(
                        headlineContent = { Text("Importar archivo .md") },
                        supportingContent = { Text("Convertir en agente o skill") },
                        modifier = Modifier.clickable {
                            showLibraryAddSheet = false
                            onPickMarkdown()
                        },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showLibraryAddSheet = false }) { Text("Cerrar") } },
        )
    }

    if (showNewSkillDialog) {
        var name by remember { mutableStateOf("") }
        var guide by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewSkillDialog = false },
            title = { Text("Nueva skill") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Título") }, singleLine = true)
                    OutlinedTextField(value = guide, onValueChange = { guide = it }, label = { Text("Guía (máx. 600)") }, minLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveSkill(name, guide)
                    showNewSkillDialog = false
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { showNewSkillDialog = false }) { Text("Cancelar") } },
        )
    }

    state.pendingMarkdownImport?.let { md ->
        MarkdownImportDialog(
            md = md,
            onImportAsAgent = { viewModel.confirmMarkdownImport(asAgent = true) },
            onImportAsSkill = { viewModel.confirmMarkdownImport(asAgent = false) },
            onDismiss = { viewModel.dismissMarkdownImport() },
        )
    }

    state.pendingPdfImport?.let { pending ->
        PdfImportModeDialog(
            displayName = pending.displayName,
            sizeBytes = pending.sizeBytes,
            totalPages = pending.totalPages,
            onSelectMode = { mode, startPage, endPage ->
                viewModel.confirmPdfImport(mode, startPage, endPage)
            },
            onDismiss = { viewModel.cancelPdfImport() },
        )
    }

    state.pendingPhotoSend?.let { pending ->
        PhotoQuestionDialog(
            photoFile = pending.file,
            onSend = { q -> viewModel.confirmPhotoSend(q) },
            onCreateConceptMap = { viewModel.confirmPhotoSend("", forceConceptMap = true) },
            onDismiss = { viewModel.cancelPhotoSend() },
        )
    }

    state.pendingReminder?.let { (contact, initialText) ->
        ReminderDialog(
            contact = contact,
            initialText = initialText,
            onSendToChat = { text -> viewModel.sendMessage(contact, text) },
            onDismiss = { viewModel.clearReminder() },
        )
    }

    state.pendingExportContent?.let { pending ->
        val baseTitle = pending.baseName
        val isDocExport = pending.imageBaseDir == viewModel.repo.docsDir
        AlertDialog(
            onDismissRequest = { viewModel.clearPendingExport() },
            title = { Text(if (isDocExport) "Exportar documento" else "Exportar conversación") },
            text = {
                Column {
                    if (!isDocExport) {
                        ListItem(
                            headlineContent = { Text("Archivo de texto (.txt)") },
                            modifier = Modifier.clickable { onExportTxt(baseTitle) },
                        )
                        ListItem(
                            headlineContent = { Text("Markdown (.md)") },
                            supportingContent = { Text("Ideal para Obsidian, Notion o GitHub") },
                            modifier = Modifier.clickable { onExportMd(baseTitle) },
                        )
                    }
                    ListItem(
                        headlineContent = { Text("Documento PDF (.pdf)") },
                        supportingContent = if (isDocExport) {
                            { Text("Formato A4 con títulos y figuras WebP incrustadas") }
                        } else null,
                        modifier = Modifier.clickable { onExportPdf(baseTitle) },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.clearPendingExport() }) { Text("Cancelar") } },
        )
    }
}
