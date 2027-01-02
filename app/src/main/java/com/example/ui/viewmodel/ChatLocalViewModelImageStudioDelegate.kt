package com.example.ui.viewmodel


import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageAlbum
import com.example.data.image.ImagePreset
import com.example.data.image.ImageRuntimeStatus
import com.example.data.image.ImageStudioState
import com.example.data.image.ImageVaultConfig
import com.example.data.image.LocalImageModel
import com.example.data.image.ModelProfileMeta
import com.example.data.image.SavedSeedEntry
import com.example.data.model.TextProcessing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Isolated delegate containing Local Image Studio actions extracted from [ChatLocalViewModel]
 * to keep the main ViewModel lean and modular while preserving exact public method signatures.
 */
internal fun ChatLocalViewModel.openImageStudioImpl(initialPrompt: String?, initialNegative: String?) {
    val releasedLlm = if (engine.isLoaded && !_uiState.value.isBusy && _uiState.value.handsFreeContactPath == null) {
        engine.releaseMemory()
        true
    } else {
        false
    }
    _uiState.update { cur ->
        cur.copy(
            toolOverlay = ToolOverlay.ImageStudio,
            isModelLoaded = engine.isLoaded,
            loadedSlot = engine.currentLoadedSlot,
            modelStatusText = if (releasedLlm) "LLM liberado para Estudio de Imagen" else cur.modelStatusText,
            imageStudio = cur.imageStudio.copy(
                prompt = initialPrompt ?: cur.imageStudio.prompt,
                negativePrompt = initialNegative ?: cur.imageStudio.negativePrompt,
                errorText = null,
            ),
        )
    }
    refreshImageStudio()
    if (releasedLlm) refreshMemoryInfo()
}

internal fun ChatLocalViewModel.closeImageStudioImpl() {
    if (!_uiState.value.imageStudio.isGenerating) {
        imageEngine.stopServer()
    }
    _uiState.update {
        it.copy(
            toolOverlay = null,
            imageStudio = it.imageStudio.copy(runtime = imageEngine.getRuntimeStatus()),
        )
    }
}

internal fun ChatLocalViewModel.refreshImageStudioImpl() {
    viewModelScope.launch {
        val data = withContext(Dispatchers.IO) {
            val models = imageRepo.listModels()
            val gallery = imageRepo.loadGallery()
            val trash = imageRepo.loadTrash()
            val albums = imageStore.loadAlbums()
            val vaultConfig = imageStore.loadVaultConfig()
            val runtime = imageEngine.getRuntimeStatus()
            val presets = imageStore.loadPresets()
            val savedSeeds = imageStore.loadSavedSeeds()
            val profiles = imageStore.loadModelProfiles()
            listOf(models, gallery, runtime, presets, savedSeeds, profiles, trash, albums, vaultConfig)
        }
        @Suppress("UNCHECKED_CAST")
        val models = data[0] as List<LocalImageModel>
        @Suppress("UNCHECKED_CAST")
        val gallery = data[1] as List<GeneratedImageRecord>
        val runtime = data[2] as ImageRuntimeStatus
        @Suppress("UNCHECKED_CAST")
        val presets = data[3] as List<ImagePreset>
        @Suppress("UNCHECKED_CAST")
        val savedSeeds = data[4] as List<SavedSeedEntry>
        @Suppress("UNCHECKED_CAST")
        val profiles = data[5] as Map<String, ModelProfileMeta>
        @Suppress("UNCHECKED_CAST")
        val trash = data[6] as List<GeneratedImageRecord>
        @Suppress("UNCHECKED_CAST")
        val albums = data[7] as List<ImageAlbum>
        val vaultConfig = data[8] as ImageVaultConfig
        _uiState.update { cur ->
            val keptSelection = cur.imageStudio.selectedModelId
                ?.takeIf { id -> models.any { it.id == id } }
                ?: models.firstOrNull()?.id
            cur.copy(
                imageStudio = cur.imageStudio.copy(
                    models = models,
                    selectedModelId = keptSelection,
                    gallery = gallery,
                    trash = trash,
                    albums = albums,
                    vaultConfig = vaultConfig,
                    runtime = runtime,
                    presets = presets,
                    savedSeeds = savedSeeds,
                    modelProfiles = profiles,
                ),
            )
        }
    }
}

internal fun ChatLocalViewModel.refreshImageModelsImpl() {
    viewModelScope.launch {
        val models = withContext(Dispatchers.IO) { imageRepo.listModels() }
        _uiState.update { cur ->
            val keptSelection = cur.imageStudio.selectedModelId
                ?.takeIf { id -> models.any { it.id == id } }
                ?: models.firstOrNull()?.id
            cur.copy(imageStudio = cur.imageStudio.copy(models = models, selectedModelId = keptSelection))
        }
    }
}

internal fun ChatLocalViewModel.refreshImageGalleryImpl() {
    viewModelScope.launch {
        val (gallery, trash) = withContext(Dispatchers.IO) {
            imageRepo.loadGallery() to imageRepo.loadTrash()
        }
        _uiState.update { cur ->
            cur.copy(imageStudio = cur.imageStudio.copy(gallery = gallery, trash = trash))
        }
    }
}

internal fun ChatLocalViewModel.refreshImageRuntimeImpl() {
    val runtime = imageEngine.getRuntimeStatus()
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(runtime = runtime))
    }
}

internal fun ChatLocalViewModel.updateImageStudioStateImpl(transform: (ImageStudioState) -> ImageStudioState) {
    _uiState.update { it.copy(imageStudio = transform(it.imageStudio)) }
}

internal fun ChatLocalViewModel.selectImageModelImpl(modelId: String) {
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(selectedModelId = modelId, errorText = null))
    }
}

internal fun ChatLocalViewModel.importImageModelZipImpl(uri: Uri) {
    if (_uiState.value.imageStudio.isImportingModel || _uiState.value.imageStudio.isGenerating) return
    viewModelScope.launch {
        _uiState.update {
            it.copy(
                imageStudio = it.imageStudio.copy(
                    isImportingModel = true,
                    importStatusText = "Leyendo archivo .zip…",
                    errorText = null,
                ),
            )
        }
        try {
            val imported = imageRepo.importModelZip(uri) { msg ->
                _uiState.update { cur ->
                    cur.copy(imageStudio = cur.imageStudio.copy(importStatusText = msg))
                }
            }
            val models = withContext(Dispatchers.IO) { imageRepo.listModels() }
            _uiState.update { cur ->
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        models = models,
                        selectedModelId = imported.id,
                        isImportingModel = false,
                        importStatusText = "",
                    ),
                )
            }
            emitToast("Modelo importado: ${imported.name} (${imported.backend.badgeLabel})")
        } catch (e: Throwable) {
            _uiState.update { cur ->
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        isImportingModel = false,
                        importStatusText = "",
                        errorText = e.message ?: "No se pudo importar el .zip",
                    ),
                )
            }
            emitToast("Error importando modelo: ${e.message}")
        }
    }
}

internal fun ChatLocalViewModel.deleteImageModelImpl(model: LocalImageModel) {
    viewModelScope.launch {
        if (_uiState.value.imageStudio.runtime.loadedModelId == model.id) {
            imageEngine.stopServer()
        }
        withContext(Dispatchers.IO) { imageRepo.deleteModel(model) }
        refreshImageModels()
        refreshImageRuntime()
        emitToast("Modelo eliminado")
    }
}

internal fun ChatLocalViewModel.enhanceStudioPromptWithLlmImpl(stylesCsv: String) {
    val idea = _uiState.value.imageStudio.prompt.trim()
    if (idea.isBlank()) return
    pushPromptUndoSnapshot()
    imageEngine.stopServer()
    executePrompt(
        title = "Optimizando prompt (E2B / E4B)",
        prompt = if (stylesCsv.isBlank()) idea.take(600) else "${idea.take(600)}\nStyle: $stylesCsv",
        systemInstruction = "You convert a Spanish or English image idea into an optimized Stable Diffusion 1.5 prompt. " +
            "Respond with EXACTLY two lines and no explanations:\n" +
            "POSITIVE: concise English comma-separated tags (max 30 tags, subject first)\n" +
            "NEGATIVE: concise English comma-separated tags to avoid quality/anatomy/style errors (max 20 tags)",
        temperature = 0.4,
    ) { raw ->
        val posLine = raw.lines()
            .firstOrNull { it.trim().startsWith("POSITIVE:", ignoreCase = true) }
            ?.substringAfter(':')
            ?: raw.lines().firstOrNull { it.contains(',') }
            ?: raw
        val negLine = raw.lines()
            .firstOrNull { it.trim().startsWith("NEGATIVE:", ignoreCase = true) }
            ?.substringAfter(':')
            .orEmpty()
        val mergedPos = if (stylesCsv.isBlank()) posLine else "$stylesCsv, $posLine"
        val trimmedPos = TextProcessing.trimPromptTokens(mergedPos.trim(' ', '"', '*', '.'))
        val trimmedNeg = negLine.trim(' ', '"', '*', '.')
            .takeIf { it.isNotBlank() }
            ?.let { TextProcessing.trimPromptTokens(it) }
        _uiState.update {
            it.copy(
                toolOverlay = ToolOverlay.ImageStudio,
                imageStudio = it.imageStudio.copy(
                    prompt = trimmedPos,
                    negativePrompt = trimmedNeg ?: it.imageStudio.negativePrompt,
                    originalIdeaEs = it.imageStudio.originalIdeaEs.ifBlank { idea },
                    errorText = null,
                ),
            )
        }
    }
}

internal fun ChatLocalViewModel.enhanceStudioNegativePromptWithLlmImpl(stylesCsv: String) {
    val studio = _uiState.value.imageStudio
    val currentNeg = studio.negativePrompt.trim()
    val positiveCtx = studio.prompt.trim()
    if (currentNeg.isBlank() && positiveCtx.isBlank() && stylesCsv.isBlank()) return
    pushPromptUndoSnapshot()
    imageEngine.stopServer()
    val inputPrompt = buildString {
        if (positiveCtx.isNotBlank()) appendLine("Positive prompt: ${positiveCtx.take(500)}")
        if (stylesCsv.isNotBlank()) appendLine("Style: $stylesCsv")
        if (currentNeg.isNotBlank()) appendLine("Current negative prompt to improve: ${currentNeg.take(500)}")
        else appendLine("Generate a strong negative prompt tailored to the positive prompt and style.")
    }
    executePrompt(
        title = "Optimizando negativo",
        prompt = inputPrompt,
        systemInstruction = "You craft or refine a Stable Diffusion 1.5 negative prompt (things to avoid). " +
            "Translate any Spanish terms to English. Answer with ONE line only: concise English tags separated by commas, " +
            "at most 30 tags, targeting quality issues, anatomy errors, and style mismatches. No explanations.",
        temperature = 0.35,
    ) { raw ->
        val line = raw.lines().firstOrNull { it.contains(',') } ?: raw
        val cleaned = TextProcessing.trimPromptTokens(line.substringAfter(':').trim(' ', '"', '*', '.'))
        if (cleaned.isNotBlank()) {
            _uiState.update {
                it.copy(
                    toolOverlay = ToolOverlay.ImageStudio,
                    imageStudio = it.imageStudio.copy(negativePrompt = cleaned, errorText = null),
                )
            }
        }
    }
}
