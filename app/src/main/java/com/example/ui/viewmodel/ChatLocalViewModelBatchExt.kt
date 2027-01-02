package com.example.ui.viewmodel


/**
 * Tanda 3 extensions on ChatLocalViewModel:
 * - Batch generation (1 / 2 / 4 / 8) keeping the local SD server warm
 * - Wildcards {a|b|c} expansion per item
 * - Background-safe queue (+ Cola) with real Android thermal auto-pause
 * - X-Y Matrix comparison runs that auto-stitch a labeled Contact Sheet
 * - Manual Contact Sheet export from selected gallery images
 */

import android.app.Application
import com.example.data.image.ImageBatchTools
import com.example.data.image.MatrixAxisType
import com.example.data.image.ThermalGuard
import kotlinx.coroutines.flow.update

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
