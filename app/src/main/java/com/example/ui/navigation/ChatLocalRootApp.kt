package com.example.ui.navigation

import com.example.ui.viewmodel.*
import com.example.ui.viewmodel.openFavorites
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.Agent
import com.example.data.model.ContactItem
import com.example.data.model.ModelSlot
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ContactsListScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ToolOverlayHost
import com.example.ui.screens.HubScreen
import com.example.ui.components.NeriMiniPlayer
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainTab
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.MediaCenterTab
import com.example.ui.viewmodel.openMediaCenter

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
        val isMedium = maxWidth >= 600.dp
        val isExpanded = maxWidth >= 840.dp
        val useSplitPane = when (state.settings.splitPaneMode) {
            2 -> true
            1 -> isMedium
            else -> isExpanded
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
                            state.activeTab == MainTab.GROUPS
                        )
                    if (showFab) {
                        FloatingActionButton(
                            onClick = {
                                when (state.activeTab) {
                                    MainTab.CHATS -> showAgentEditor = true to null
                                    MainTab.GROUPS -> showNewGroup = true
                                    else -> Unit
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
                    Column {
                        if (state.toolOverlay == null) {
                            NeriMiniPlayer(
                                onOpen = { viewModel.openMediaCenter(MediaCenterTab.MUSIC) },
                                modifier = if (isMedium) Modifier.navigationBarsPadding() else Modifier,
                            )
                        }
                        if (!isMedium) {
                            MainBottomBar(
                                activeTab = state.activeTab,
                                onSelectTab = { viewModel.selectTab(it) },
                            )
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
                    if (isMedium) {
                        MainNavigationRail(
                            activeTab = state.activeTab,
                            onSelectTab = { viewModel.selectTab(it) },
                        )
                    }

                    val activePaneWeight = when {
                        useSplitPane && isExpanded -> 0.34f
                        useSplitPane -> 0.40f
                        else -> 1f
                    }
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
                                MainTab.TOOLS -> HubScreen(
                                    state = state,
                                    viewModel = viewModel,
                                    onScanOcrCamera = onScanCamera,
                                    onScanOcrGallery = onScanGallery,
                                    onOpenAgentGenerator = { showAgentGenerator = true },
                                )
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
                        Box(modifier = Modifier.weight(1f - activePaneWeight).fillMaxHeight()) {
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
                    onPickDocument = onPickDocument,
                    onPickMarkdown = onPickMarkdown,
                    onNewSkill = { showNewSkillDialog = true },
                )
            }
        }
    }

    RootAppDialogsHost(
        state = state,
        viewModel = viewModel,
        showAgentEditor = showAgentEditor,
        onUpdateAgentEditor = { showAgentEditor = it },
        showAgentGenerator = showAgentGenerator,
        onDismissAgentGenerator = { showAgentGenerator = false },
        showNewGroup = showNewGroup,
        onDismissNewGroup = { showNewGroup = false },
        showLibraryAddSheet = showLibraryAddSheet,
        onDismissLibraryAddSheet = { showLibraryAddSheet = false },
        showNewSkillDialog = showNewSkillDialog,
        onOpenNewSkillDialog = { showNewSkillDialog = true },
        onDismissNewSkillDialog = { showNewSkillDialog = false },
        contactForOptions = contactForOptions,
        onSetContactForOptions = { contactForOptions = it },
        contactForTag = contactForTag,
        onSetContactForTag = { contactForTag = it },
        onPickDocument = onPickDocument,
        onPickMarkdown = onPickMarkdown,
        onExportTxt = onExportTxt,
        onExportPdf = onExportPdf,
        onExportMd = onExportMd,
    )
}
