package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.screens.chat.ChatLocalScreen
import com.example.ui.screens.conceptmap.ConceptMapViewerOverlay
import com.example.ui.screens.files.FileManagerView
import com.example.ui.screens.media.MediaCenterScreen
import com.example.ui.screens.overlays.ArchivedListView
import com.example.ui.screens.overlays.BusyOverlayView
import com.example.ui.screens.overlays.DocPickerView
import com.example.ui.screens.overlays.DocQAResultView
import com.example.ui.screens.overlays.FavoritesListView
import com.example.ui.screens.overlays.FlashcardsView
import com.example.ui.screens.overlays.ModelStatusOverlayView
import com.example.ui.screens.overlays.NotesListView
import com.example.ui.screens.overlays.ProcedureStepperOverlayView
import com.example.ui.screens.overlays.QuizResultView
import com.example.ui.screens.overlays.QuizRunView
import com.example.ui.screens.overlays.SavedQuizzesListView
import com.example.ui.screens.overlays.SharedTextActionOverlayView
import com.example.ui.screens.overlays.SourcePickerView
import com.example.ui.screens.overlays.StorageCleanerOverlayView
import com.example.ui.screens.overlays.StoriesListView
import com.example.ui.screens.overlays.StoryPlayView
import com.example.ui.screens.overlays.TasksListView
import com.example.ui.screens.overlays.TextViewerOverlayView
import com.example.ui.screens.overlays.TrainerView
import com.example.ui.screens.search.SafeSearchView
import com.example.ui.screens.teledrive.CloudAiVaultScreen
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.MediaCenterTab
import com.example.ui.viewmodel.ToolOverlay
import com.example.ui.viewmodel.dismissOverlay
import com.example.ui.viewmodel.emitShare
import com.example.ui.viewmodel.generateMindMap
import com.example.ui.viewmodel.openLocalFileChat
import com.example.ui.viewmodel.openMediaCenter
import com.example.ui.viewmodel.prepareDocumentPdfExport
import com.example.ui.viewmodel.saveGeneratedImageToGallery
import com.example.ui.viewmodel.saveTextAsNote
import com.example.ui.viewmodel.sendGeneratedImageToChat
import com.example.ui.viewmodel.shareConceptMapImage
import com.example.ui.viewmodel.shareGeneratedImage

/**
 * Slim router host for secondary tool overlays.
 * Adaptive sizing centers reading/form overlays on wide/DeX screens while letting
 * file/media grids and viewers use the full width.
 */
@Composable
fun ToolOverlayHost(
    overlay: ToolOverlay,
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    onScanCamera: () -> Unit,
    onScanGallery: () -> Unit,
    onPickImageModelZip: () -> Unit,
    onPickDocument: () -> Unit = {},
    onPickMarkdown: () -> Unit = {},
    onNewSkill: () -> Unit = {},
) {
    BackHandler(enabled = overlay !is ToolOverlay.Busy) {
        viewModel.dismissOverlay()
    }

    val isFullBleed = overlay is ToolOverlay.MediaCenter ||
        overlay is ToolOverlay.FileManager ||
        overlay is ToolOverlay.ConceptMapViewer

    val hostModifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .navigationBarsPadding()

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = hostModifier,
    ) {
        if (isFullBleed) {
            when (overlay) {
                ToolOverlay.FileManager -> FileManagerView(
                    onBack = { viewModel.dismissOverlay() },
                    onOpenInNeriPlayer = { viewModel.openMediaCenter(MediaCenterTab.MUSIC) },
                    onSendTextToLocalAi = { name, content, path ->
                        viewModel.openLocalFileChat(
                            fileName = name,
                            content = content,
                            sourcePath = path,
                            autoSend = true,
                        )
                    },
                )
                is ToolOverlay.MediaCenter -> MediaCenterScreen(
                    initialTab = overlay.initialTab,
                    onBack = { viewModel.dismissOverlay() },
                )
                is ToolOverlay.ConceptMapViewer -> ConceptMapViewerOverlay(
                    map = overlay.map,
                    onBack = { viewModel.dismissOverlay() },
                    onRegenerate = { mode, temp, density ->
                        viewModel.generateMindMap(
                            title = overlay.map.sourceTitle,
                            text = overlay.map.sourceText,
                            mode = mode,
                            temperature = temp,
                            density = density,
                        )
                    },
                    onSharePng = { mapData, isDark, accentArgb ->
                        viewModel.shareConceptMapImage(mapData, isDark, accentArgb)
                    },
                    onShareText = { viewModel.emitShare(it) },
                    onSaveAsNote = { viewModel.saveTextAsNote(it) },
                )
                else -> Unit
            }
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                val maxWidthDp = when (overlay) {
                    ToolOverlay.ImageStudio, ToolOverlay.SafeSearch, is ToolOverlay.LocalFileChat -> 960.dp
                    else -> 760.dp
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = maxWidthDp),
                ) {
                    when (overlay) {
                        is ToolOverlay.Busy -> BusyOverlayView(overlay, viewModel)
                        is ToolOverlay.DocumentViewer -> DocumentMarkdownViewer(
                            doc = overlay.doc,
                            docsDir = viewModel.repo.docsDir,
                            onBack = { viewModel.dismissOverlay() },
                            onExportPdf = { viewModel.prepareDocumentPdfExport(overlay.doc) },
                        )
                        ToolOverlay.Library -> LibraryScreen(
                            state = state,
                            viewModel = viewModel,
                            onBack = { viewModel.dismissOverlay() },
                            onAddDocument = onPickDocument,
                            onAddMarkdown = onPickMarkdown,
                            onNewSkill = onNewSkill,
                        )
                        is ToolOverlay.TextViewer -> TextViewerOverlayView(overlay, viewModel)
                        is ToolOverlay.ProcedureStepper -> ProcedureStepperOverlayView(overlay, viewModel)
                        is ToolOverlay.QuizRun -> QuizRunView(overlay, viewModel)
                        is ToolOverlay.QuizResult -> QuizResultView(overlay, viewModel)
                        is ToolOverlay.SavedQuizzesList -> SavedQuizzesListView(overlay, viewModel)
                        is ToolOverlay.FlashcardsRun -> FlashcardsView(overlay, viewModel)
                        is ToolOverlay.TrainerRun -> TrainerView(overlay, viewModel)
                        is ToolOverlay.StoriesList -> StoriesListView(overlay, viewModel)
                        is ToolOverlay.StoryPlay -> StoryPlayView(overlay, viewModel)
                        is ToolOverlay.NotesList -> NotesListView(overlay, viewModel)
                        is ToolOverlay.FavoritesList -> FavoritesListView(overlay, viewModel)
                        is ToolOverlay.ArchivedList -> ArchivedListView(overlay, viewModel)
                        is ToolOverlay.TasksList -> TasksListView(overlay, viewModel)
                        is ToolOverlay.DocQAResult -> DocQAResultView(overlay, viewModel)
                        ToolOverlay.ImageStudio -> ImageStudioView(
                            studio = state.imageStudio,
                            hasLlmModel = state.isModelPresent,
                            viewModel = viewModel,
                            onPickModelZip = onPickImageModelZip,
                            onShareImage = { viewModel.shareGeneratedImage(it) },
                            onSaveToGallery = { viewModel.saveGeneratedImageToGallery(it) },
                            onSendToChat = { viewModel.sendGeneratedImageToChat(it) },
                        )
                        ToolOverlay.SafeSearch -> SafeSearchView(
                            hasLlmModel = state.isModelPresent,
                            viewModel = viewModel,
                            onBack = { viewModel.dismissOverlay() },
                        )
                        ToolOverlay.CloudAiVault -> CloudAiVaultScreen(
                            hasLocalModel = state.isModelPresent,
                            viewModel = viewModel,
                            onBack = { viewModel.dismissOverlay() },
                        )
                        is ToolOverlay.LocalFileChat -> ChatLocalScreen(
                            onBack = { viewModel.dismissOverlay() },
                            initialFileName = overlay.fileName,
                            initialFileContent = overlay.content,
                            initialSourcePath = overlay.sourcePath,
                            autoSendInitial = overlay.autoSend,
                        )
                        is ToolOverlay.ModelStatus -> ModelStatusOverlayView(overlay, state, viewModel)
                        is ToolOverlay.StorageCleaner -> StorageCleanerOverlayView(overlay, viewModel)
                        is ToolOverlay.SharedTextAction -> SharedTextActionOverlayView(overlay, state, viewModel)
                        is ToolOverlay.SourcePicker -> SourcePickerView(overlay, state, viewModel, onScanCamera, onScanGallery)
                        is ToolOverlay.DocPicker -> DocPickerView(overlay, state, viewModel)
                        else -> Unit
                    }
                }
            }
        }
    }
}
