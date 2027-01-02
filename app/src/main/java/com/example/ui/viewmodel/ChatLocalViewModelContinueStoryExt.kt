@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageStudioState
import com.example.data.image.LocalImageModel
import com.example.data.model.StoryEntry
import com.example.data.model.TextProcessing
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun ChatLocalViewModel.continueStory(file: File, theme: String, decision: String) {

    val date = java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale("es")).format(System.currentTimeMillis())

    val before = if (file.exists()) runCatching { file.readText() }.getOrDefault("") else "$theme · $date"

    executePrompt(

        title = "Escribiendo historia",

        prompt = "Eres el narrador de un juego interactivo de $theme en español.\n" +

            "Historia hasta ahora:\n${before.take(300)}\n…\n${before.takeLast(2500)}\n\n" +

            "El jugador decide: $decision\nContinúa en máximo 90 palabras, en párrafos cortos sin líneas en blanco, y termina con tres opciones numeradas.",

        progressLabel = { it.takeLast(140).ifBlank { "Escribiendo…" } },

    ) { chapter ->

        val saved = repo.saveStory(file, "$before\n\n» $decision\n${chapter.replace(Regex("\n\\s*\n"), "\n")}")

        _uiState.update { it.copy(toolOverlay = ToolOverlay.StoryPlay(saved)) }

    }

}

fun ChatLocalViewModel.openStory(story: StoryEntry) {

    _uiState.update { it.copy(toolOverlay = ToolOverlay.StoryPlay(story)) }

}

fun ChatLocalViewModel.deleteStory(story: StoryEntry) {

    story.file.delete()

    _uiState.update { it.copy(toolOverlay = ToolOverlay.StoriesList(repo.loadStories())) }

}



// ---------- Local Dream Prompt Studio ----------

fun ChatLocalViewModel.openPromptStudio() {

    _uiState.update { it.copy(toolOverlay = ToolOverlay.PromptStudio()) }

}

fun ChatLocalViewModel.generateImagePrompt(idea: String, styles: String) {

    if (idea.isBlank()) return

    executePrompt(

        title = "Creando prompt",

        prompt = if (styles.isBlank()) idea.take(600) else "${idea.take(600)}\nStyle: $styles",

        systemInstruction = "You turn a Spanish idea into an image prompt. Answer with ONE line only: " +

            "short English tags separated by commas, at most 30 tags, most important first. No explanations.",

        temperature = 0.4,

    ) { raw ->

        val line = raw.lines().firstOrNull { it.contains(',') } ?: raw

        val trimmed = TextProcessing.trimPromptTokens("$styles, ${line.substringAfter(':').trim(' ', '"', '*', '.')}")

        _uiState.update { it.copy(toolOverlay = ToolOverlay.PromptStudio(positive = trimmed)) }

    }

}

fun ChatLocalViewModel.launchLocalDream() {

    engine.releaseMemory()

    imageEngine.stopServer()

    _uiState.update { it.copy(isModelLoaded = false, modelStatusText = "Modelo pausado para Local Dream") }

    _events.tryEmit(UiEvent.OpenLocalDream())

}



// ---------- Local Image Studio (delegated to ChatLocalViewModelImageStudioDelegate.kt) ----------

fun ChatLocalViewModel.openImageStudio(initialPrompt: String? = null, initialNegative: String? = null) =
    openImageStudioImpl(initialPrompt, initialNegative)

fun ChatLocalViewModel.closeImageStudio() = closeImageStudioImpl()

fun ChatLocalViewModel.refreshImageStudio() = refreshImageStudioImpl()

fun ChatLocalViewModel.refreshImageModels() = refreshImageModelsImpl()

fun ChatLocalViewModel.refreshImageGallery() = refreshImageGalleryImpl()

fun ChatLocalViewModel.refreshImageRuntime() = refreshImageRuntimeImpl()

fun ChatLocalViewModel.updateImageStudioState(transform: (ImageStudioState) -> ImageStudioState) =
    updateImageStudioStateImpl(transform)

fun ChatLocalViewModel.selectImageModel(modelId: String) = selectImageModelImpl(modelId)

fun ChatLocalViewModel.importImageModelZip(uri: Uri) = importImageModelZipImpl(uri)

fun ChatLocalViewModel.deleteImageModel(model: LocalImageModel) = deleteImageModelImpl(model)

fun ChatLocalViewModel.enhanceStudioPromptWithLlm(stylesCsv: String) = enhanceStudioPromptWithLlmImpl(stylesCsv)

fun ChatLocalViewModel.enhanceStudioNegativePromptWithLlm(stylesCsv: String) = enhanceStudioNegativePromptWithLlmImpl(stylesCsv)

fun ChatLocalViewModel.startImageGeneration() = startImageGenerationImpl()

fun ChatLocalViewModel.cancelImageGeneration() = cancelImageGenerationImpl()

fun ChatLocalViewModel.unloadImageServer() = unloadImageServerImpl()

fun ChatLocalViewModel.deleteGeneratedImage(record: GeneratedImageRecord) = deleteGeneratedImages(listOf(record))

fun ChatLocalViewModel.deleteGeneratedImages(records: List<GeneratedImageRecord>) = deleteGeneratedImagesImpl(records)

fun ChatLocalViewModel.saveGeneratedImageToGallery(record: GeneratedImageRecord) = saveGeneratedImageToGalleryImpl(record)

fun ChatLocalViewModel.saveGeneratedImagesToGallery(records: List<GeneratedImageRecord>) = saveGeneratedImagesToGalleryImpl(records)

fun ChatLocalViewModel.shareGeneratedImage(record: GeneratedImageRecord) = shareGeneratedImageImpl(record)

fun ChatLocalViewModel.sendGeneratedImageToChat(record: GeneratedImageRecord) = sendGeneratedImageToChatImpl(record)

internal fun ChatLocalViewModel.emitEvent(event: UiEvent) {
    _events.tryEmit(event)
}



// ---------- Storage Cleaner (cleanStorage moved to ChatLocalViewModelSettingsExt.kt) ----------

fun ChatLocalViewModel.openStorageCleaner() {

    viewModelScope.launch {

        val stats = withContext(Dispatchers.IO) { repo.computeStorageStats() }

        _uiState.update { it.copy(toolOverlay = ToolOverlay.StorageCleaner(stats)) }

    }

}



// ---------- Quick Templates ----------

fun ChatLocalViewModel.addQuickTemplate(name: String, prompt: String) {

    if (name.isBlank() || prompt.isBlank()) return

    repo.addCustomTemplate(name, prompt)

    viewModelScope.launch {

        val templates = withContext(Dispatchers.IO) { repo.loadTemplates() }

        _uiState.update { it.copy(templates = templates) }

    }

}

fun ChatLocalViewModel.deleteQuickTemplate(name: String) {

    repo.deleteCustomTemplate(name)

    viewModelScope.launch {

        val templates = withContext(Dispatchers.IO) { repo.loadTemplates() }

        _uiState.update { it.copy(templates = templates) }

    }

}



// ---------- External Shared Text ----------

fun ChatLocalViewModel.handleIncomingSharedText(text: String) {

    _uiState.update { it.copy(toolOverlay = ToolOverlay.SharedTextAction(text)) }

}



// ---------- Helpers ----------

fun ChatLocalViewModel.emitToast(msg: String) {

    _events.tryEmit(UiEvent.Toast(msg))

}

fun ChatLocalViewModel.emitShare(text: String) {

    _events.tryEmit(UiEvent.ShareText(text))

}

internal fun ChatLocalViewModel.updatePinnedNoteInState(note: String) {

    _uiState.update { it.copy(pinnedChatNote = note) }

}

internal fun ChatLocalViewModel.updateImageDiagnosticsState(logs: List<String>, port: Int, qnnBytes: Long) {

    val cappedLogs = if (logs.size > MAX_IMAGE_ENGINE_LOGS_IN_RAM) {

        logs.takeLast(MAX_IMAGE_ENGINE_LOGS_IN_RAM)

    } else logs

    _uiState.update { it.copy(imageEngineLogs = cappedLogs, imageEnginePort = port, imageEngineQnnBytes = qnnBytes) }

}

internal fun ChatLocalViewModel.setPendingExport(title: String, body: String) {

    _uiState.update { it.copy(pendingExportContent = PendingExport(title, body)) }

}
