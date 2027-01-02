package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageGenerationRequest
import com.example.data.image.PngMetadataCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
                        val hasNewPreview = preview != null
                        cur.copy(
                            imageStudio = cur.imageStudio.copy(
                                progressStep = step,
                                progressTotalSteps = total,
                                livePreviewBytes = preview ?: cur.imageStudio.livePreviewBytes,
                                livePreviewVersion = if (hasNewPreview) cur.imageStudio.livePreviewVersion + 1 else cur.imageStudio.livePreviewVersion,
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
