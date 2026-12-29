package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.viewModelScope
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageBatchTools
import com.example.data.image.ImageEditCodec
import com.example.data.image.ImageGenerationRequest
import com.example.data.image.MatrixAxisType
import com.example.data.image.QueuedImageJob
import com.example.data.image.ThermalGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tanda 3 extensions on ChatLocalViewModel:
 * - Batch generation (1 / 2 / 4 / 8) keeping the local SD server warm
 * - Wildcards {a|b|c} expansion per item
 * - Background-safe queue (+ Cola) with real Android thermal auto-pause
 * - X-Y Matrix comparison runs that auto-stitch a labeled Contact Sheet
 * - Manual Contact Sheet export from selected gallery images
 */

fun ChatLocalViewModel.refreshThermalStatus() {
    val threshold = _uiState.value.settings.thermalPauseTempC
    val snap = ThermalGuard.readSnapshot(getApplication<Application>(), threshold)
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(thermalSnapshot = snap))
    }
}

fun ChatLocalViewModel.enqueueCurrentStudioBatch(startImmediately: Boolean = true) {
    val studio = _uiState.value.imageStudio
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
                    errorText = "El motor nativo QNN aún no está incluido en esta vista previa. Sincroniza a GitHub para compilar el APK.",
                ),
            )
        }
        return
    }

    val baseSeed = studio.seedText.toLongOrNull()
    val jobs = ImageBatchTools.buildBatchJobs(
        model = model,
        prompt = prompt,
        negativePrompt = studio.negativePrompt.trim(),
        width = studio.width,
        height = studio.height,
        steps = studio.steps,
        cfg = studio.cfg,
        baseSeed = baseSeed,
        count = studio.batchCount,
    ).map { it.copy(parentRecordId = studio.pendingParentRecordId) }
    _uiState.update { cur ->
        val nextQueue = cur.imageStudio.pendingQueue + jobs
        cur.copy(
            imageStudio = cur.imageStudio.copy(
                pendingQueue = nextQueue,
                pendingParentRecordId = null,
                errorText = null,
            ),
        )
    }
    if (studio.isGenerating) {
        emitToast(
            if (jobs.size == 1) "Añadida 1 tarea a la cola"
            else "Añadidas ${jobs.size} tareas a la cola",
        )
    } else if (startImmediately) {
        processImageQueue()
    }
}

fun ChatLocalViewModel.launchXYMatrix(
    xAxis: MatrixAxisType,
    yAxis: MatrixAxisType,
    cfgValues: List<Float>,
    stepValues: List<Int>,
    selectedModelIds: List<String>,
) {
    val studio = _uiState.value.imageStudio
    val defaultModel = studio.models.firstOrNull { it.id == studio.selectedModelId }
    if (defaultModel == null) {
        emitToast("Primero importa un modelo .zip compatible")
        return
    }
    val prompt = studio.prompt.trim()
    if (prompt.isEmpty()) {
        emitToast("Escribe un prompt antes de lanzar la matriz")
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
    val selectedModels = studio.models.filter { it.id in selectedModelIds }.ifEmpty { listOf(defaultModel) }
    val lockedSeed = studio.seedText.toLongOrNull()
        ?: studio.latestResult?.seed?.takeIf { it >= 0 }
        ?: (100_000..9_999_999).random().toLong()

    val jobs = ImageBatchTools.buildXYMatrixJobs(
        xAxis = xAxis,
        yAxis = yAxis,
        cfgValues = cfgValues,
        stepValues = stepValues,
        selectedModels = selectedModels,
        defaultModel = defaultModel,
        prompt = prompt,
        negativePrompt = studio.negativePrompt.trim(),
        width = studio.width,
        height = studio.height,
        defaultSteps = studio.steps,
        defaultCfg = studio.cfg,
        lockedSeed = lockedSeed,
    )
    if (jobs.isEmpty()) return

    _uiState.update { cur ->
        cur.copy(
            imageStudio = cur.imageStudio.copy(
                pendingQueue = cur.imageStudio.pendingQueue + jobs,
                seedText = lockedSeed.toString(),
                seedLocked = true,
                errorText = null,
            ),
        )
    }
    emitToast("Matriz X-Y en cola (${jobs.size} imágenes · semilla $lockedSeed)")
    if (!studio.isGenerating) {
        processImageQueue()
    }
}

fun ChatLocalViewModel.removeQueuedImageJob(jobId: String) {
    _uiState.update { cur ->
        cur.copy(
            imageStudio = cur.imageStudio.copy(
                pendingQueue = cur.imageStudio.pendingQueue.filterNot { it.id == jobId },
            ),
        )
    }
}

fun ChatLocalViewModel.clearImageQueue() {
    _uiState.update { cur ->
        cur.copy(
            imageStudio = cur.imageStudio.copy(
                pendingQueue = emptyList(),
                isThermalPaused = false,
            ),
        )
    }
    emitToast("Cola vaciada")
}

fun ChatLocalViewModel.resumeImageQueueIgnoringThermal() {
    _uiState.update { cur ->
        cur.copy(
            imageStudio = cur.imageStudio.copy(
                isThermalPaused = false,
                autoThermalGuard = false,
            ),
        )
    }
    if (!_uiState.value.imageStudio.isGenerating && _uiState.value.imageStudio.pendingQueue.isNotEmpty()) {
        processImageQueue()
    }
}

fun ChatLocalViewModel.processImageQueue() {
    val startState = _uiState.value.imageStudio
    if (startState.isGenerating || startState.isImportingModel) return
    if (startState.pendingQueue.isEmpty()) return

    // Release LLM once so QNN / SD 1.5 gets full RAM headroom for the whole batch
    if (engine.isLoaded) {
        engine.releaseMemory()
        _uiState.update {
            it.copy(isModelLoaded = false, loadedSlot = null, modelStatusText = "RAM cedida al Estudio de Imagen")
        }
    }

    val totalPlanned = startState.pendingQueue.size
    _uiState.update { cur ->
        cur.copy(
            imageStudio = cur.imageStudio.copy(
                isGenerating = true,
                isThermalPaused = false,
                batchCurrentIndex = 0,
                batchTotalCount = totalPlanned,
                errorText = null,
            ),
        )
    }

    imageGenJob = viewModelScope.launch {
        val app = getApplication<Application>()
        var processed = 0
        val matrixBuckets = linkedMapOf<String, MutableList<Pair<GeneratedImageRecord, String>>>()
        val matrixMeta = linkedMapOf<String, Pair<Int, String>>() // groupId -> (cols, title)

        try {
            startForegroundIndicator(
                contactName = "Estudio de Imagen",
                body = if (totalPlanned > 1) "Preparando lote (0/$totalPlanned)…" else "Preparando generación…",
                progress = 0,
                progressMax = if (totalPlanned > 1) totalPlanned else 0,
            )
            while (true) {
                val curStudio = _uiState.value.imageStudio
                val nextJob = curStudio.pendingQueue.firstOrNull() ?: break

                // Check real device thermal status before starting the next image
                val threshold = _uiState.value.settings.thermalPauseTempC
                val thermal = ThermalGuard.readSnapshot(app, threshold)
                _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(thermalSnapshot = thermal)) }
                if (curStudio.autoThermalGuard && thermal.shouldPause) {
                    _uiState.update { cur ->
                        cur.copy(
                            imageStudio = cur.imageStudio.copy(
                                isGenerating = false,
                                isThermalPaused = true,
                                livePreviewBytes = null,
                                statusText = "Pausa térmica (${thermal.label}) · enfriando equipo…",
                            ),
                        )
                    }
                    emitToast("Pausa térmica automática (${thermal.label})")
                    return@launch
                }

                val model = curStudio.models.firstOrNull { it.id == nextJob.modelId }
                    ?: curStudio.models.firstOrNull()
                if (model == null) {
                    _uiState.update { cur ->
                        cur.copy(
                            imageStudio = cur.imageStudio.copy(
                                pendingQueue = cur.imageStudio.pendingQueue.drop(1),
                            ),
                        )
                    }
                    continue
                }

                processed++
                val remainingCount = curStudio.pendingQueue.size
                val dynamicTotal = maxOf(totalPlanned, processed + remainingCount - 1)

                _uiState.update { cur ->
                    cur.copy(
                        imageStudio = cur.imageStudio.copy(
                            pendingQueue = cur.imageStudio.pendingQueue.drop(1),
                            batchCurrentIndex = processed,
                            batchTotalCount = dynamicTotal,
                            progressStep = 0,
                            progressTotalSteps = nextJob.steps,
                            livePreviewBytes = null,
                            statusText = if (dynamicTotal > 1) {
                                "Lote $processed/$dynamicTotal · ${nextJob.label.ifBlank { model.name }}"
                            } else {
                                "Arrancando ${model.backend.badgeLabel}…"
                            },
                        ),
                    )
                }
                startForegroundIndicator(
                    contactName = "Estudio de Imagen",
                    body = if (dynamicTotal > 1) "Imagen $processed/$dynamicTotal · ${model.name}" else "Generando con ${model.name}…",
                    progress = processed,
                    progressMax = dynamicTotal,
                )

                val req = ImageGenerationRequest(
                    model = model,
                    prompt = nextJob.prompt,
                    negativePrompt = nextJob.negativePrompt,
                    width = nextJob.width,
                    height = nextJob.height,
                    steps = nextJob.steps,
                    cfg = nextJob.cfg,
                    seed = nextJob.seed,
                    showDiffusionProcess = curStudio.showLivePreview,
                    showDiffusionStride = 2,
                    parentRecordId = nextJob.parentRecordId,
                    albumId = curStudio.activeAlbumFilter,
                )

                val out = imageEngine.generate(
                    request = req,
                    onStatus = { status ->
                        _uiState.update { cur ->
                            cur.copy(
                                imageStudio = cur.imageStudio.copy(
                                    statusText = if (dynamicTotal > 1) "Lote $processed/$dynamicTotal · $status" else status,
                                    runtime = imageEngine.getRuntimeStatus(),
                                ),
                            )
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
                        if (total > 0 && (step == 1 || step == total || step % 4 == 0)) {
                            startForegroundIndicator(
                                contactName = "Estudio de Imagen",
                                body = if (dynamicTotal > 1) "Imagen $processed/$dynamicTotal · paso $step/$total" else "Paso $step/$total · ${model.name}",
                                progress = step,
                                progressMax = total,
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
                // OPTIMIZACIÓN: antes se llamaba imageRepo.loadGallery() completo
                // después de CADA imagen. Con galería de 500 imágenes y lote de 8,
                // eran 8 loadGallery() completos (escaneo de directorio + metadata).
                // Ahora actualizamos el estado localmente con listOf(record) + gallery.
                // Al final del while se hace UN SOLO loadGallery() completo.
                nextJob.matrixGroupId?.let { gid ->
                    matrixBuckets.getOrPut(gid) { mutableListOf() }.add(record to nextJob.label)
                    matrixMeta[gid] = nextJob.matrixColumns to nextJob.matrixTitle
                }

                _uiState.update { cur ->
                    cur.copy(
                        imageStudio = cur.imageStudio.copy(
                            latestResult = record,
                            gallery = listOf(record) + cur.imageStudio.gallery,
                            modelProfiles = updatedProfiles,
                            runtime = imageEngine.getRuntimeStatus(),
                            statusText = "Lista ($processed/$dynamicTotal) en ${"%.1f".format(out.durationMs / 1000f)} s",
                        ),
                    )
                }

                // Short breathing gap between queued images so UI & thermal reading settle cleanly
                if (_uiState.value.imageStudio.pendingQueue.isNotEmpty()) {
                    delay(400L)
                }
            }

            // Stitch any completed X-Y Matrix runs into labeled Contact Sheets automatically
            var stitchedCount = 0
            for ((gid, items) in matrixBuckets) {
                if (items.size >= 2) {
                    val (cols, title) = matrixMeta[gid] ?: (0 to "Matriz X-Y")
                    val sheet = createAndSaveContactSheetInternal(items, cols, title)
                    if (sheet != null) stitchedCount++
                }
            }

            // UN SOLO loadGallery() completo al final, en vez de N (uno por imagen).
            val finalGallery = withContext(Dispatchers.IO) { imageRepo.loadGallery() }
            _uiState.update { cur ->
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        isGenerating = false,
                        livePreviewBytes = null,
                        batchCurrentIndex = 0,
                        batchTotalCount = 0,
                        gallery = finalGallery,
                        latestResult = finalGallery.firstOrNull() ?: cur.imageStudio.latestResult,
                        statusText = when {
                            stitchedCount > 0 -> "Matriz X-Y y hoja de contactos listas ($processed imágenes)"
                            processed > 1 -> "Lote completo: $processed imágenes"
                            else -> "Lista"
                        },
                        runtime = imageEngine.getRuntimeStatus(),
                    ),
                )
            }
            emitToast(
                when {
                    stitchedCount > 0 -> "Matriz X-Y lista (hoja guardada en Galería)"
                    processed > 1 -> "Lote completo ($processed imágenes)"
                    else -> "Imagen creada"
                },
            )
        } catch (e: CancellationException) {
            _uiState.update { cur ->
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        isGenerating = false,
                        livePreviewBytes = null,
                        batchCurrentIndex = 0,
                        batchTotalCount = 0,
                        statusText = "Cola detenida (${cur.imageStudio.pendingQueue.size} pendientes)",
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
                        batchCurrentIndex = 0,
                        batchTotalCount = 0,
                        errorText = msg,
                        runtime = imageEngine.getRuntimeStatus(),
                    ),
                )
            }
            emitToast(msg.take(120))
        } finally {
            stopForegroundIndicator()
        }
    }
}

private suspend fun ChatLocalViewModel.createAndSaveContactSheetInternal(
    items: List<Pair<GeneratedImageRecord, String>>,
    columns: Int,
    title: String,
): GeneratedImageRecord? = withContext(Dispatchers.IO) {
    val decoded = mutableListOf<Pair<Bitmap, String>>()
    try {
        items.take(12).forEach { (rec, label) ->
    // Antes: decodeFile a full res (ARGB_8888). Con 12 imágenes de 512×512
    // = 12 MB en RAM. Ahora: decodeFileSampled con maxDim = 384 (los tiles
    // se redimensionan a 360px de todos modos) + RGB_565 → ~4x menos RAM.
    ImageEditCodec.decodeFileSampled(rec.file, maxDimension = 384)?.let { bmp ->
        decoded += bmp to label
    }
}
        if (decoded.size < 2) return@withContext null
        val sheet = ImageEditCodec.buildContactSheet(
            tiles = decoded,
            columns = columns,
            tileSize = 360,
            title = title,
        )
        val png = ImageEditCodec.encodePng(sheet)
        val first = items.first().first
        val fallbackModel = _uiState.value.imageStudio.models.firstOrNull() ?: return@withContext null
        val req = ImageGenerationRequest(
            model = fallbackModel,
            prompt = title.ifBlank { "Hoja de contactos (${items.size})" },
            negativePrompt = "",
            width = sheet.width,
            height = sheet.height,
            steps = first.steps,
            cfg = first.cfg,
            seed = first.seed,
        )
        val saved = imageRepo.saveGeneratedImage(png, req, first.seed, sheet.width, sheet.height, 0L)
        sheet.recycle()
        saved
    } catch (_: Throwable) {
        null
    } finally {
        decoded.forEach { it.first.recycle() }
    }
}

fun ChatLocalViewModel.createContactSheetFromRecords(records: List<GeneratedImageRecord>) {
    if (records.size < 2) {
        emitToast("Selecciona al menos 2 imágenes para crear la hoja")
        return
    }
    viewModelScope.launch {
        val labeled = records.take(9).map { rec ->
            rec to "CFG ${"%.1f".format(rec.cfg)} · ${rec.steps}p · s${rec.seed}"
        }
        val saved = createAndSaveContactSheetInternal(
            items = labeled,
            columns = 0,
            title = "Hoja de contactos (${labeled.size})",
        )
        if (saved != null) {
            val gallery = withContext(Dispatchers.IO) { imageRepo.loadGallery() }
            _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(gallery = gallery, latestResult = saved)) }
            emitToast("Hoja de contactos guardada en Galería")
        } else {
            emitToast("No se pudo crear la hoja (verifica tener un modelo importado)")
        }
    }
}