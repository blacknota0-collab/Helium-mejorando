package com.example.ui.viewmodel

import android.app.WallpaperManager
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.viewModelScope
import com.example.data.image.ExportImageFormat
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageEditCodec
import com.example.data.image.ImageGenerationRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ChatLocal")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("No se pudo crear el archivo en Galería")
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("No se pudo escribir la imagen")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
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
