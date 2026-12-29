package com.example.ui.viewmodel

import android.app.WallpaperManager
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.viewModelScope
import com.example.data.image.ExportImageFormat
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageEditCodec
import com.example.data.image.ImageGenerationRequest
import com.example.data.image.ImagePreset
import com.example.data.image.ImagePromptTools
import com.example.data.image.ModelProfileMeta
import com.example.data.image.PromptSnapshot
import com.example.data.image.SavedSeedEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_PROMPT_HISTORY = 20

// ---------- Prompt Undo / Redo & Blender ----------
fun ChatLocalViewModel.pushPromptUndoSnapshot() {
    _uiState.update { cur ->
        val s = cur.imageStudio
        val snap = PromptSnapshot(s.prompt, s.negativePrompt)
        if (s.promptUndoStack.lastOrNull() == snap) return@update cur
        val nextUndo = (s.promptUndoStack + snap).takeLast(MAX_PROMPT_HISTORY)
        cur.copy(
            imageStudio = s.copy(
                promptUndoStack = nextUndo,
                promptRedoStack = emptyList(),
            ),
        )
    }
}

fun ChatLocalViewModel.undoStudioPrompt() {
    _uiState.update { cur ->
        val s = cur.imageStudio
        val prev = s.promptUndoStack.lastOrNull() ?: return@update cur
        val currentSnap = PromptSnapshot(s.prompt, s.negativePrompt)
        cur.copy(
            imageStudio = s.copy(
                prompt = prev.prompt,
                negativePrompt = prev.negativePrompt,
                promptUndoStack = s.promptUndoStack.dropLast(1),
                promptRedoStack = (s.promptRedoStack + currentSnap).takeLast(MAX_PROMPT_HISTORY),
            ),
        )
    }
}

fun ChatLocalViewModel.redoStudioPrompt() {
    _uiState.update { cur ->
        val s = cur.imageStudio
        val next = s.promptRedoStack.lastOrNull() ?: return@update cur
        val currentSnap = PromptSnapshot(s.prompt, s.negativePrompt)
        cur.copy(
            imageStudio = s.copy(
                prompt = next.prompt,
                negativePrompt = next.negativePrompt,
                promptUndoStack = (s.promptUndoStack + currentSnap).takeLast(MAX_PROMPT_HISTORY),
                promptRedoStack = s.promptRedoStack.dropLast(1),
            ),
        )
    }
}

fun ChatLocalViewModel.applyRandomStudioIdea() {
    pushPromptUndoSnapshot()
    val idea = ImagePromptTools.generateRandomIdea()
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(prompt = idea, errorText = null))
    }
    emitToast("Idea aleatoria cargada")
}

fun ChatLocalViewModel.applyBlendedPrompt(promptA: String, promptB: String, weightA: Float) {
    pushPromptUndoSnapshot()
    val blended = ImagePromptTools.blendPrompts(promptA, promptB, weightA)
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(prompt = blended, errorText = null))
    }
    emitToast("Prompts mezclados")
}

// ---------- Seeds (Lock / Random / ±1 / Saved Character Seeds) ----------
fun ChatLocalViewModel.lockLatestStudioSeed() {
    val s = _uiState.value.imageStudio
    val candidate = s.seedText.toLongOrNull() ?: s.latestResult?.seed?.takeIf { it >= 0 }
    if (candidate == null) {
        emitToast("Primero genera una imagen o escribe una semilla")
        return
    }
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(seedText = candidate.toString(), seedLocked = true))
    }
    emitToast("Semilla fijada: $candidate")
}

fun ChatLocalViewModel.setRandomStudioSeed() {
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(seedText = "", seedLocked = false))
    }
    emitToast("Modo semilla aleatoria")
}

fun ChatLocalViewModel.stepStudioSeed(delta: Long) {
    val s = _uiState.value.imageStudio
    val base = s.seedText.toLongOrNull() ?: s.latestResult?.seed?.takeIf { it >= 0 } ?: 1L
    val next = (base + delta).coerceAtLeast(1L)
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(seedText = next.toString(), seedLocked = true))
    }
}

fun ChatLocalViewModel.saveStudioSeed(name: String, seed: Long, modelName: String, promptSnippet: String, previewPath: String?) {
    val trimmed = name.trim().ifBlank { "Semilla $seed" }
    val entry = SavedSeedEntry(
        id = "seed_${System.currentTimeMillis()}",
        name = trimmed,
        seed = seed,
        modelName = modelName,
        promptSnippet = promptSnippet.take(120),
        previewFilePath = previewPath,
        createdAt = System.currentTimeMillis(),
    )
    viewModelScope.launch {
        val next = listOf(entry) + _uiState.value.imageStudio.savedSeeds
        withContext(Dispatchers.IO) { imageStore.saveSavedSeeds(next) }
        _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(savedSeeds = next)) }
        emitToast("Semilla guardada: $trimmed")
    }
}

fun ChatLocalViewModel.applySavedSeed(entry: SavedSeedEntry) {
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(seedText = entry.seed.toString(), seedLocked = true))
    }
    emitToast("Semilla «${entry.name}» aplicada (${entry.seed})")
}

fun ChatLocalViewModel.deleteSavedSeed(entry: SavedSeedEntry) {
    viewModelScope.launch {
        val next = _uiState.value.imageStudio.savedSeeds.filterNot { it.id == entry.id }
        withContext(Dispatchers.IO) { imageStore.saveSavedSeeds(next) }
        _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(savedSeeds = next)) }
    }
}

// ---------- Presets / Recipes ----------
fun ChatLocalViewModel.saveCurrentAsPreset(name: String, includeSeed: Boolean) {
    val s = _uiState.value.imageStudio
    val presetName = name.trim().ifBlank { "Receta ${s.presets.size + 1}" }
    val seedValue = if (includeSeed) {
        s.seedText.toLongOrNull() ?: s.latestResult?.seed?.takeIf { it >= 0 }
    } else {
        null
    }
    val preset = ImagePreset(
        id = "preset_${System.currentTimeMillis()}",
        name = presetName,
        modelId = s.selectedModelId,
        prompt = s.prompt,
        negativePrompt = s.negativePrompt,
        styles = s.selectedStyles,
        steps = s.steps,
        cfg = s.cfg,
        width = s.width,
        height = s.height,
        seed = seedValue,
        createdAt = System.currentTimeMillis(),
    )
    viewModelScope.launch {
        val next = listOf(preset) + s.presets
        withContext(Dispatchers.IO) { imageStore.savePresets(next) }
        _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(presets = next)) }
        emitToast(
            if (seedValue != null) "Receta «$presetName» guardada (con semilla $seedValue)"
            else "Receta «$presetName» guardada",
        )
    }
}

fun ChatLocalViewModel.applyImagePreset(preset: ImagePreset) {
    pushPromptUndoSnapshot()
    _uiState.update { cur ->
        val s = cur.imageStudio
        val resolvedModel = preset.modelId?.takeIf { id -> s.models.any { it.id == id } } ?: s.selectedModelId
        cur.copy(
            imageStudio = s.copy(
                selectedModelId = resolvedModel,
                prompt = preset.prompt,
                negativePrompt = preset.negativePrompt,
                selectedStyles = preset.styles,
                steps = preset.steps,
                cfg = preset.cfg,
                width = preset.width,
                height = preset.height,
                seedText = preset.seed?.toString().orEmpty(),
                seedLocked = preset.seed != null,
                errorText = null,
            ),
        )
    }
    emitToast("Receta «${preset.name}» aplicada")
}

fun ChatLocalViewModel.deleteImagePreset(preset: ImagePreset) {
    viewModelScope.launch {
        val next = _uiState.value.imageStudio.presets.filterNot { it.id == preset.id }
        withContext(Dispatchers.IO) { imageStore.savePresets(next) }
        _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(presets = next)) }
        emitToast("Receta eliminada")
    }
}

// ---------- Model Profiles & Automatic Benchmark ----------
internal fun ChatLocalViewModel.recordModelBenchmark(
    modelId: String,
    durationMs: Long,
    steps: Int,
    previewPath: String?,
): Map<String, ModelProfileMeta> {
    val existing = imageStore.loadModelProfiles().toMutableMap()
    val prev = existing[modelId] ?: ModelProfileMeta(modelId = modelId)
    val secPerStep = (durationMs / 1000f) / steps.coerceAtLeast(1)
    val prevCount = prev.sampleCount.coerceAtLeast(0)
    val newCount = prevCount + 1
    val avg = if (prev.avgSecPerStep != null && prevCount > 0) {
        ((prev.avgSecPerStep * prevCount) + secPerStep) / newCount
    } else {
        secPerStep
    }
    existing[modelId] = prev.copy(
        avgSecPerStep = avg,
        sampleCount = newCount,
        lastDurationMs = durationMs,
        previewFilePath = prev.previewFilePath ?: previewPath,
    )
    imageStore.saveModelProfiles(existing)
    return existing
}

fun ChatLocalViewModel.saveModelProfileMeta(
    modelId: String,
    notes: String,
    recommendedSteps: Int?,
    recommendedCfg: Float?,
    applyNow: Boolean = false,
) {
    viewModelScope.launch {
        val updated = withContext(Dispatchers.IO) {
            val map = imageStore.loadModelProfiles().toMutableMap()
            val prev = map[modelId] ?: ModelProfileMeta(modelId = modelId)
            map[modelId] = prev.copy(
                notes = notes.trim(),
                recommendedSteps = recommendedSteps,
                recommendedCfg = recommendedCfg,
            )
            imageStore.saveModelProfiles(map)
            map
        }
        _uiState.update { cur ->
            var s = cur.imageStudio.copy(modelProfiles = updated)
            if (applyNow) {
                if (recommendedSteps != null) s = s.copy(steps = recommendedSteps.coerceIn(4, 40))
                if (recommendedCfg != null) s = s.copy(cfg = recommendedCfg.coerceIn(1f, 15f))
            }
            cur.copy(imageStudio = s)
        }
        emitToast("Ficha del modelo guardada")
    }
}

// ---------- Hires Fix (Visor Pro, optional when model has vae_encoder) ----------
fun ChatLocalViewModel.runHiresFix(record: GeneratedImageRecord) {
    val studio = _uiState.value.imageStudio
    if (studio.isGenerating || studio.isImportingModel) return
    val model = studio.models.firstOrNull { it.id == studio.selectedModelId }
    if (model == null || !model.hasImg2Img) {
        emitToast("Hires Fix requiere un modelo con vae_encoder")
        return
    }
    if (!imageEngine.isBinaryPresent) {
        _uiState.update {
            it.copy(
                imageStudio = it.imageStudio.copy(
                    errorText = "El motor nativo QNN aún no está incluido en esta vista previa. Sincroniza a GitHub para compilar el APK.",
                ),
            )
        }
        return
    }
    val rawBmp = ImageEditCodec.decodeFile(record.file)
    if (rawBmp == null) {
        emitToast("No se pudo abrir la imagen")
        return
    }
    val safeSrc = ImageEditCodec.resizeCenterCrop(rawBmp, studio.width, studio.height)
    rawBmp.recycle()

    if (engine.isLoaded) {
        engine.releaseMemory()
        _uiState.update {
            it.copy(isModelLoaded = false, loadedSlot = null, modelStatusText = "RAM cedida al Estudio de Imagen")
        }
    }

    val req = ImageGenerationRequest(
        model = model,
        prompt = record.prompt.ifBlank { studio.prompt }.trim(),
        negativePrompt = record.negativePrompt.ifBlank { studio.negativePrompt }.trim(),
        width = studio.width,
        height = studio.height,
        steps = studio.steps,
        cfg = studio.cfg,
        seed = record.seed.takeIf { it >= 0 } ?: -1L,
        showDiffusionProcess = studio.showLivePreview,
        showDiffusionStride = 2,
        inputImagePng = ImageEditCodec.encodePng(safeSrc),
        denoiseStrength = 0.32f,
        parentRecordId = record.id,
        albumId = record.albumId,
    )
    safeSrc.recycle()

    _uiState.update {
        it.copy(
            imageStudio = it.imageStudio.copy(
                isGenerating = true,
                progressStep = 0,
                progressTotalSteps = req.steps,
                statusText = "Aplicando Hires Fix…",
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
            val saved = withContext(Dispatchers.IO) {
                imageRepo.saveGeneratedImage(out.pngBytes, req, out.seed, out.width, out.height, out.durationMs)
            }
            val updatedProfiles = withContext(Dispatchers.IO) {
                recordModelBenchmark(model.id, out.durationMs, req.steps, saved.file.absolutePath)
            }
            // OPTIMIZACIÓN: antes se hacía imageRepo.loadGallery() completo
            // (escaneo de directorio + metadata de N imágenes). Ahora actualizamos
            // el estado localmente con listOf(saved) + gallery.
            _uiState.update { cur ->
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        isGenerating = false,
                        livePreviewBytes = null,
                        latestResult = saved,
                        gallery = listOf(saved) + cur.imageStudio.gallery,
                        modelProfiles = updatedProfiles,
                        statusText = "Hires Fix listo en ${"%.1f".format(out.durationMs / 1000f)} s",
                        runtime = imageEngine.getRuntimeStatus(),
                    ),
                )
            }
            emitToast("Hires Fix listo en ${"%.1f".format(out.durationMs / 1000f)} s")
        } catch (e: CancellationException) {
            _uiState.update { cur ->
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        isGenerating = false,
                        livePreviewBytes = null,
                        statusText = "Hires Fix detenido",
                        runtime = imageEngine.getRuntimeStatus(),
                    ),
                )
            }
            emitToast("Hires Fix detenido")
        } catch (e: Throwable) {
            val msg = e.message ?: "Error al aplicar Hires Fix"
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

fun ChatLocalViewModel.upscaleRecord2xAndSave(record: GeneratedImageRecord) {
    viewModelScope.launch {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val src = ImageEditCodec.decodeFile(record.file) ?: error("No se pudo leer la imagen")
                val up = ImageEditCodec.upscaleBilinear(src, factor = 2)
                val png = ImageEditCodec.encodePng(up)
                val req = ImageGenerationRequest(
                    model = _uiState.value.imageStudio.models.firstOrNull { it.id == _uiState.value.imageStudio.selectedModelId }
                        ?: return@runCatching null,
                    prompt = record.prompt,
                    negativePrompt = record.negativePrompt,
                    width = up.width,
                    height = up.height,
                    steps = record.steps,
                    cfg = record.cfg,
                    seed = record.seed,
                    parentRecordId = record.id,
                    albumId = record.albumId,
                )
                val saved = imageRepo.saveGeneratedImage(png, req, record.seed, up.width, up.height, 0L)
                src.recycle()
                up.recycle()
                saved
            }
        }
        result.onSuccess { saved ->
            if (saved != null) {
                // OPTIMIZACIÓN: antes se hacía imageRepo.loadGallery() completo.
                // Ahora actualizamos el estado localmente.
                _uiState.update { cur ->
                    cur.copy(
                        imageStudio = cur.imageStudio.copy(
                            gallery = listOf(saved) + cur.imageStudio.gallery,
                            latestResult = saved,
                        ),
                    )
                }
                emitToast("Reescalada a ${saved.width}×${saved.height}")
            } else {
                emitToast("Importa un modelo primero")
            }
        }.onFailure { emitToast("No se pudo reescalar: ${it.message}") }
    }
}

fun ChatLocalViewModel.exportBitmapToDeviceGallery(
    bitmap: Bitmap,
    format: ExportImageFormat,
    quality: Int = 88,
) {
    viewModelScope.launch {
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = ImageEditCodec.exportCompressed(bitmap, format, quality)
                val resolver = getApplication<android.app.Application>().contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "ChatLocal_${System.currentTimeMillis()}.${format.ext}")
                    put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ChatLocal")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("No se pudo crear el archivo en Galería")
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("No se pudo escribir la imagen")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                bytes.size
            }
        }
        res.onSuccess { sizeBytes ->
            emitToast("Exportada en ${format.label} (${sizeBytes / 1024} KB)")
        }.onFailure { emitToast("Error al exportar: ${it.message}") }
    }
}

fun ChatLocalViewModel.applyRecordAsWallpaper(record: GeneratedImageRecord) {
    viewModelScope.launch {
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val bmp = ImageEditCodec.decodeFile(record.file) ?: error("No se pudo leer la imagen")
                val wm = WallpaperManager.getInstance(getApplication())
                wm.setBitmap(bmp)
                bmp.recycle()
            }
        }
        res.onSuccess { emitToast("Fondo de pantalla actualizado") }
            .onFailure { emitToast("No se pudo aplicar el fondo: ${it.message}") }
    }
}