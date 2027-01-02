@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.model.ModelMode
import com.example.data.model.ModelSlot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun ChatLocalViewModel.executePrompt(

    title: String,

    prompt: String,

    systemInstruction: String? = null,

    temperature: Double = 0.5,

    topK: Int = 40,

    topP: Double = 0.95,

    preferPro: Boolean = false,

    progressLabel: (String) -> String = { if (it.isBlank()) "Pensando…" else "Generando respuesta…" },

    onSuccess: (String) -> Unit,

) {

    if (_uiState.value.isBusy) {

        emitToast("Espera a que termine la tarea actual")

        return

    }

    if (!engine.isModelPresent) {

        emitToast("Primero elige un modelo .litertlm en Tú → Modelos")

        return

    }

    val decision = resolveRoute(

        prompt = prompt,

        requestedMode = if (preferPro) ModelMode.PRO else ModelMode.AUTO,

        hasHeavyRag = preferPro || prompt.length > 3500,

        isBackgroundTask = !preferPro && prompt.length < 1500,

    )

    stopRequested = false

    _uiState.update {

        it.copy(

            isBusy = true,

            lastRoutingReason = decision.reason,

            toolOverlay = ToolOverlay.Busy("$title (${decision.slot.shortLabel})", "Cargando modelo…", true),

        )

    }

    viewModelScope.launch {

        var output = ""

        var err: String? = null

        try {

            output = try {

                engine.runSingleTurn(

                    slot = decision.slot,

                    maxTokens = maxTokensFor(decision.slot),

                    prompt = prompt,

                    systemInstruction = systemInstruction,

                    temperature = temperature,

                    topK = topK,

                    topP = topP,

                    onChunk = { partial ->

                        _uiState.update { it.copy(toolOverlay = ToolOverlay.Busy("$title (${decision.slot.shortLabel})", progressLabel(partial), true)) }

                    },

                )

            } catch (e: Throwable) {

                if (!stopRequested && decision.slot == ModelSlot.PRO && engine.isFastPresent) {

                    emitToast("E4B sin memoria suficiente · cambiando a E2B")

                    engine.releaseMemory()

                    engine.runSingleTurn(

                        slot = ModelSlot.FAST,

                        maxTokens = maxTokensFor(ModelSlot.FAST),

                        prompt = prompt,

                        systemInstruction = systemInstruction,

                        temperature = temperature,

                        topK = topK,

                        topP = topP,

                        onChunk = { partial ->

                            _uiState.update { it.copy(toolOverlay = ToolOverlay.Busy("$title (E2B)", progressLabel(partial), true)) }

                        },

                    )

                } else throw e

            }

        } catch (e: Throwable) {

            if (!stopRequested) err = e.message ?: "Error al generar"

        } finally {

            _uiState.update {

                it.copy(

                    isBusy = false,

                    isModelLoaded = engine.isLoaded,

                    loadedSlot = engine.currentLoadedSlot,

                )

            }

        }

        if (stopRequested) {

            _uiState.update { it.copy(toolOverlay = null) }

        } else if (err != null || output.isBlank()) {

            _uiState.update { it.copy(toolOverlay = null) }

            emitToast(err ?: "El modelo no respondió")

        } else {

            onSuccess(output)

        }

    }

}

fun ChatLocalViewModel.cancelBusyTool() {

    stopRequested = true

    activeTaskJob?.cancel()

    engine.cancelActive()

    _uiState.update { it.copy(toolOverlay = null, isBusy = false) }

}

fun ChatLocalViewModel.dismissOverlay() {

    val current = _uiState.value.toolOverlay
    val next = if (returnToSpace && current !is ToolOverlay.UnifiedSpace) {
        ToolOverlay.UnifiedSpace()
    } else {
        null
    }
    returnToSpace = false

    if (current == ToolOverlay.ImageStudio && !_uiState.value.imageStudio.isGenerating) {

        imageEngine.stopServer()

    }

    _uiState.update {

        it.copy(

            toolOverlay = next,

            imageStudio = it.imageStudio.copy(runtime = imageEngine.getRuntimeStatus()),

        )

    }

    when (current) {

        is ToolOverlay.ImageStudio -> refreshImageGallery()

        is ToolOverlay.NotesList,

        is ToolOverlay.FavoritesList,

        is ToolOverlay.StoriesList,

        is ToolOverlay.TasksList,

        is ToolOverlay.ArchivedList -> {

            refreshArchivedAndCounts()

        }

        is ToolOverlay.SharedTextAction -> {

            refreshDocs()

        }

        else -> { }

    }

}



// ---------- Tools Launchers ----------

fun ChatLocalViewModel.openSourcePicker(title: String, purpose: SourcePurpose) {

    _uiState.update { it.copy(toolOverlay = ToolOverlay.SourcePicker(title, purpose)) }

}

fun ChatLocalViewModel.openDocPicker(title: String, purpose: DocPurpose) {

    if (_uiState.value.documents.isEmpty()) {

        emitToast("Añade documentos en la pestaña Biblioteca")

        return

    }

    _uiState.update { it.copy(toolOverlay = ToolOverlay.DocPicker(title, purpose)) }

}
