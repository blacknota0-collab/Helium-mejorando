package com.example.ui.viewmodel


import androidx.lifecycle.viewModelScope
import com.example.data.image.ImagePreset
import com.example.data.image.ImagePromptTools
import com.example.data.image.ModelProfileMeta
import com.example.data.image.PromptSnapshot
import com.example.data.image.SavedSeedEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val MAX_PROMPT_HISTORY = 20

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
