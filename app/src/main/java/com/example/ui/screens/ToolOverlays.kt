package com.example.ui.screens

import com.example.ui.viewmodel.*
import com.example.ui.viewmodel.saveTextAsNote
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.example.ui.screens.media.NeriPlayback
import androidx.compose.ui.Modifier
import com.example.ui.screens.chat.ChatLocalScreen
import com.example.ui.screens.conceptmap.ConceptMapViewerOverlay
import com.example.ui.screens.files.FileManagerView
import com.example.ui.screens.media.MediaGalleryScreen
import com.example.ui.screens.media.NeriPlayerScreen
import com.example.ui.screens.overlays.ArchivedListView
import com.example.ui.screens.overlays.BusyOverlayView
import com.example.ui.screens.overlays.DocPickerView
import com.example.ui.screens.overlays.DocQAResultView
import com.example.ui.screens.overlays.FavoritesListView
import com.example.ui.screens.overlays.FlashcardsView
import com.example.ui.screens.overlays.ModelStatusOverlayView
import com.example.ui.screens.overlays.NotesListView
import com.example.ui.screens.overlays.ProcedureStepperOverlayView
import com.example.ui.screens.overlays.PromptStudioView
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
import com.example.ui.screens.teledrive.TeleDriveView
import com.example.ui.screens.video.VideoStudioView
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.ToolOverlay
import com.example.ui.viewmodel.openFileManager
import com.example.ui.viewmodel.openLocalFileChat
import com.example.ui.viewmodel.openNeriPlayer
import com.example.ui.viewmodel.openTeleDrive

/**
 * Slim router host for secondary tool overlays.
 * Each destination lives in its own focused module under `com.example.ui.screens.overlays`
 * (or its feature package) and is composed lazily only when active.
 */
@Composable
fun ToolOverlayHost(
    overlay: ToolOverlay,
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    onScanCamera: () -> Unit,
    onScanGallery: () -> Unit,
    onPickImageModelZip: () -> Unit,
) {
    BackHandler(enabled = overlay !is ToolOverlay.Busy && overlay !is ToolOverlay.VideoStudio) {
        viewModel.dismissOverlay()
    }

    // El video tiene su propio audio: se pausa la música al entrar.
    LaunchedEffect(overlay is ToolOverlay.VideoStudio) {
        if (overlay is ToolOverlay.VideoStudio) NeriPlayback.pause()
    }

    val hostModifier = if (overlay is ToolOverlay.VideoStudio) {
        Modifier.fillMaxSize()
    } else {
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = hostModifier,
    ) {
        when (overlay) {
            is ToolOverlay.Busy -> BusyOverlayView(overlay, viewModel)
            is ToolOverlay.DocumentViewer -> DocumentMarkdownViewer(
                doc = overlay.doc,
                docsDir = viewModel.repo.docsDir,
                onBack = { viewModel.dismissOverlay() },
                onExportPdf = { viewModel.prepareDocumentPdfExport(overlay.doc) },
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
            is ToolOverlay.PromptStudio -> PromptStudioView(overlay, viewModel)
            ToolOverlay.ImageStudio -> ImageStudioView(
                studio = state.imageStudio,
                hasLlmModel = state.isModelPresent,
                viewModel = viewModel,
                onPickModelZip = onPickImageModelZip,
                onShareImage = { viewModel.shareGeneratedImage(it) },
                onSaveToGallery = { viewModel.saveGeneratedImageToGallery(it) },
                onSendToChat = { viewModel.sendGeneratedImageToChat(it) },
            )
            ToolOverlay.VideoStudio -> VideoStudioView(
                hasLlmModel = state.isModelPresent,
                viewModel = viewModel,
            )
            ToolOverlay.SafeSearch -> SafeSearchView(
                hasLlmModel = state.isModelPresent,
                viewModel = viewModel,
                onBack = { viewModel.dismissOverlay() },
            )
            ToolOverlay.TeleDrive -> TeleDriveView(
                hasLocalModel = state.isModelPresent,
                viewModel = viewModel,
                onBack = { viewModel.dismissOverlay() },
                onOpenFileManager = { viewModel.openFileManager() },
                onOpenInNeriPlayer = { viewModel.openNeriPlayer() },
                onSendTextToLocalAi = { name, content, path ->
                    viewModel.openLocalFileChat(
                        fileName = name,
                        content = content,
                        sourcePath = path,
                        autoSend = true,
                    )
                },
            )
            ToolOverlay.FileManager -> FileManagerView(
                onBack = { viewModel.dismissOverlay() },
                onOpenTeleDrive = { viewModel.openTeleDrive() },
                onOpenInNeriPlayer = { viewModel.openNeriPlayer() },
                onSendTextToLocalAi = { name, content, path ->
                    viewModel.openLocalFileChat(
                        fileName = name,
                        content = content,
                        sourcePath = path,
                        autoSend = true,
                    )
                },
            )
            ToolOverlay.NeriPlayer -> NeriPlayerScreen(
                onBack = { viewModel.dismissOverlay() },
            )
            ToolOverlay.MediaGallery -> MediaGalleryScreen(
                onBack = { viewModel.dismissOverlay() },
            )
            is ToolOverlay.UnifiedSpace -> UnifiedSpaceScreen(
                state = state,
                viewModel = viewModel,
                initialSource = overlay.source,
                initialFilter = overlay.filter,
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
        }
    }
}
