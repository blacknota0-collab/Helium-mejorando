package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageAlbum
import com.example.data.image.ImageGenerationRequest
import com.example.data.image.ImagePreset
import com.example.data.image.ImageRuntimeStatus
import com.example.data.image.ImageStudioState
import com.example.data.image.ImageVaultConfig
import com.example.data.image.LocalImageModel
import com.example.data.image.ModelProfileMeta
import com.example.data.image.PngMetadataCodec
import com.example.data.image.SavedSeedEntry
import com.example.data.model.TextProcessing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
        title = "Optimizando prompt",
        prompt = if (stylesCsv.isBlank()) idea.take(600) else "${idea.take(600)}\nStyle: $stylesCsv",
        systemInstruction = "You turn a Spanish or English image idea into a Stable Diffusion 1.5 prompt. " +
            "Answer with ONE line only: short English tags separated by commas, at most 30 tags, most important first. No explanations.",
        temperature = 0.4,
    ) { raw ->
        val line = raw.lines().firstOrNull { it.contains(',') } ?: raw
        val merged = if (stylesCsv.isBlank()) line else "$stylesCsv, $line"
        val trimmed = TextProcessing.trimPromptTokens(merged.substringAfter(':').trim(' ', '"', '*', '.'))
        _uiState.update {
            it.copy(
                toolOverlay = ToolOverlay.ImageStudio,
                imageStudio = it.imageStudio.copy(
                    prompt = trimmed,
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

internal fun ChatLocalViewModel.startImageGenerationImpl() {
    val studio = _uiState.value.imageStudio
    if (studio.isGenerating || studio.isImportingModel) return
    val model = studio.models.firstOrNull { it.id == studio.selectedModelId }
    if (model == null) {
        emitToast("Primero importa un modelo .zip compatible")
        return
    }
    val prompt = studio.prompt.trim()
    if (prompt.isEmpty()) {
        emitToast("Escribe un prompt para generar")
        return
    }
    if (!imageEngine.isBinaryPresent) {
        _uiState.update {
            it.copy(
                imageStudio = it.imageStudio.copy(
                    errorText = "El motor nativo QNN aún no está incluido en esta vista previa. Sincroniza a GitHub para compilar el APK v7.2 con el motor integrado.",
                ),
            )
        }
        return
    }

    if (engine.isLoaded) {
        engine.releaseMemory()
        _uiState.update {
            it.copy(isModelLoaded = false, loadedSlot = null, modelStatusText = "RAM cedida al Estudio de Imagen")
        }
    }

    val seed = studio.seedText.toLongOrNull() ?: -1L
    val req = ImageGenerationRequest(
        model = model,
        prompt = prompt,
        negativePrompt = studio.negativePrompt.trim(),
        width = studio.width,
        height = studio.height,
        steps = studio.steps,
        cfg = studio.cfg,
        seed = seed,
        showDiffusionProcess = studio.showLivePreview,
        showDiffusionStride = 2,
    )

    _uiState.update {
        it.copy(
            imageStudio = it.imageStudio.copy(
                isGenerating = true,
                progressStep = 0,
                progressTotalSteps = req.steps,
                statusText = "Arrancando ${model.backend.badgeLabel}…",
                livePreviewBytes = null,
                errorText = null,
            ),
        )
    }

    imageGenJob = viewModelScope.launch {
        try {
            val out = imageEngine.generate(
                request = req,
                onStatus = { status ->
                    _uiState.update { cur ->
                        cur.copy(imageStudio = cur.imageStudio.copy(statusText = status, runtime = imageEngine.getRuntimeStatus()))
                    }
                },
                onProgress = { step, total, preview ->
                    _uiState.update { cur ->
                        cur.copy(
                            imageStudio = cur.imageStudio.copy(
                                progressStep = step,
                                progressTotalSteps = total,
                                livePreviewBytes = preview ?: cur.imageStudio.livePreviewBytes,
                            ),
                        )
                    }
                },
            )
            val record = withContext(Dispatchers.IO) {
                imageRepo.saveGeneratedImage(out.pngBytes, req, out.seed, out.width, out.height, out.durationMs)
            }
            val updatedProfiles = withContext(Dispatchers.IO) {
                recordModelBenchmark(model.id, out.durationMs, req.steps, record.file.absolutePath)
            }
            _uiState.update { cur ->
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        isGenerating = false,
                        livePreviewBytes = null,
                        latestResult = record,
                        gallery = listOf(record) + cur.imageStudio.gallery,
                        modelProfiles = updatedProfiles,
                        statusText = "Listo en ${"%.1f".format(out.durationMs / 1000f)} s",
                        runtime = imageEngine.getRuntimeStatus(),
                    ),
                )
            }
            emitToast("Imagen creada en ${"%.1f".format(out.durationMs / 1000f)} s")
        } catch (_: CancellationException) {
            _uiState.update { cur ->
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        isGenerating = false,
                        livePreviewBytes = null,
                        statusText = "Generación detenida",
                        runtime = imageEngine.getRuntimeStatus(),
                    ),
                )
            }
            emitToast("Generación detenida")
        } catch (e: Throwable) {
            val msg = e.message ?: "Error al generar imagen"
            _uiState.update { cur ->
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        isGenerating = false,
                        livePreviewBytes = null,
                        errorText = msg,
                        runtime = imageEngine.getRuntimeStatus(),
                    ),
                )
            }
            emitToast(msg.take(120))
        }
    }
}

internal fun ChatLocalViewModel.cancelImageGenerationImpl() {
    imageEngine.cancelGeneration()
    imageGenJob?.cancel()
}

internal fun ChatLocalViewModel.unloadImageServerImpl() {
    if (_uiState.value.imageStudio.isGenerating) {
        emitToast("Detén la generación primero")
        return
    }
    imageEngine.stopServer()
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(runtime = imageEngine.getRuntimeStatus(), statusText = "Motor descargado de RAM"))
    }
    emitToast("Memoria del motor de imagen liberada")
}

internal fun ChatLocalViewModel.deleteGeneratedImagesImpl(records: List<GeneratedImageRecord>) {
    if (records.isEmpty()) return
    val deletedIds = records.mapTo(mutableSetOf()) { it.id }
    viewModelScope.launch {
        val (gallery, trash) = withContext(Dispatchers.IO) {
            imageRepo.softDeleteImages(records)
            imageRepo.loadGallery() to imageRepo.loadTrash()
        }
        _uiState.update { cur ->
            cur.copy(
                imageStudio = cur.imageStudio.copy(
                    gallery = gallery,
                    trash = trash,
                    lastTrashedBatch = records,
                    latestResult = cur.imageStudio.latestResult?.takeUnless { it.id in deletedIds },
                ),
            )
        }
        emitToast(
            if (records.size == 1) "Movida a Papelera (30 días)"
            else "${records.size} movidas a Papelera (30 días)",
        )
    }
}

internal fun ChatLocalViewModel.saveGeneratedImageToGalleryImpl(record: GeneratedImageRecord) {
    viewModelScope.launch {
        imageRepo.saveToDeviceGallery(record)
            .onSuccess { emitToast("Guardada en Galería (Pictures/ChatLocal)") }
            .onFailure { emitToast("No se pudo guardar: ${it.message}") }
    }
}

internal fun ChatLocalViewModel.saveGeneratedImagesToGalleryImpl(records: List<GeneratedImageRecord>) {
    if (records.isEmpty()) return
    viewModelScope.launch {
        emitToast("Guardando ${records.size} imágenes…")
        val (saved, failed) = imageRepo.saveMultipleToDeviceGallery(records)
        val msg = when {
            failed == 0 && saved == 1 -> "1 imagen guardada en Galería"
            failed == 0 -> "$saved imágenes guardadas en Galería (Pictures/ChatLocal)"
            else -> "Guardadas $saved, fallaron $failed"
        }
        emitToast(msg)
    }
}

internal fun ChatLocalViewModel.shareGeneratedImageImpl(record: GeneratedImageRecord) {
    val strip = _uiState.value.imageStudio.stripMetadataOnShare
    if (!strip || !record.file.extension.equals("png", true)) {
        emitEvent(UiEvent.ShareImage(record.file, if (strip) "" else record.prompt))
        return
    }
    viewModelScope.launch {
        val cleanFile = withContext(Dispatchers.IO) {
            runCatching {
                val raw = record.file.readBytes()
                val stripped = PngMetadataCodec.stripTextMetadata(raw)
                val out = File(getApplication<Application>().cacheDir, "share_clean_${record.timestamp}.png")
                out.writeBytes(stripped)
                out
            }.getOrDefault(record.file)
        }
        emitEvent(UiEvent.ShareImage(cleanFile, ""))
    }
}

internal fun ChatLocalViewModel.sendGeneratedImageToChatImpl(record: GeneratedImageRecord) {
    viewModelScope.launch {
        val target = _uiState.value.openContact
            ?: _uiState.value.contacts.firstOrNull { !it.isGroup }
        if (target == null) {
            emitToast("Crea un chat primero")
            return@launch
        }
        val copied = withContext(Dispatchers.IO) {
            val dest = File(repo.photosDir, "gen_${record.timestamp}.png")
            record.file.copyTo(dest, overwrite = true)
        }
        imageEngine.stopServer()
        _uiState.update {
            it.copy(
                toolOverlay = null,
                pendingPhotoSend = PendingPhotoSend(target, copied),
            )
        }
    }
}
