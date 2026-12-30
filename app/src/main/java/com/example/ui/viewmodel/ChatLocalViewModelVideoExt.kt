package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.model.ModelSlot
import com.example.data.video.BuscadorInteligenteIA
import com.example.data.video.VideoSecurityPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel extensions integrating the ad-free Video module with Chat Local's single
 * in-memory [com.example.data.ai.LocalInferenceEngine] and Room-backed [videoRepository].
 */
fun ChatLocalViewModel.openVideoStudio() {
    _uiState.update { cur ->
        cur.copy(toolOverlay = ToolOverlay.VideoStudio)
    }
}

fun ChatLocalViewModel.closeVideoStudio() {
    _uiState.update { cur ->
        cur.copy(toolOverlay = null)
    }
}

suspend fun ChatLocalViewModel.releaseLlmForVideo() {
    if (!engine.isLoaded) return
    if (_uiState.value.isBusy || _uiState.value.handsFreeContactPath != null) return
    engine.releaseMemoryAndSettle(pauseMs = 300L)
    _uiState.update { cur ->
        cur.copy(
            isModelLoaded = engine.isLoaded,
            loadedSlot = engine.currentLoadedSlot,
            modelStatusText = "LLM liberado para reproducción de video",
        )
    }
    refreshMemoryInfo()
}

suspend fun ChatLocalViewModel.resolveVideoTitleWithLocalAi(userDescription: String): Result<String> {
    val sanitized = VideoSecurityPolicy.sanitizePromptForAi(userDescription)
    if (sanitized.isBlank()) {
        return Result.failure(IllegalArgumentException("Describe una escena, trama o tema primero."))
    }
    if (!engine.isModelPresent) {
        return Result.failure(
            IllegalStateException("Instala un modelo .litertlm en Tú → Modelos para usar la búsqueda con IA local."),
        )
    }
    val slot = when {
        engine.isFastPresent -> ModelSlot.FAST
        engine.isProPresent -> ModelSlot.PRO
        else -> return Result.failure(IllegalStateException("No hay modelo local disponible."))
    }
    return try {
        val buscador = BuscadorInteligenteIA { systemPrompt, prompt ->
            engine.runSingleTurn(
                slot = slot,
                maxTokens = 2048,
                prompt = prompt,
                systemInstruction = systemPrompt,
                temperature = 0.1,
                topK = 5,
                topP = 0.85,
                onChunk = {},
                onStatus = { status ->
                    _uiState.update { cur ->
                        cur.copy(
                            isModelLoaded = engine.isLoaded,
                            loadedSlot = engine.currentLoadedSlot,
                            modelStatusText = status,
                        )
                    }
                },
            )
        }
        val title = buscador.identificarTitulo(sanitized)
        _uiState.update { cur ->
            cur.copy(
                isModelLoaded = engine.isLoaded,
                loadedSlot = engine.currentLoadedSlot,
            )
        }
        if (title.isBlank()) {
            Result.failure(IllegalStateException("La IA no devolvió un título válido. Intenta dar más detalles."))
        } else {
            Result.success(title)
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }
}

fun ChatLocalViewModel.openVideoSourcesSettingsHint() {
    viewModelScope.launch {
        emitToast("Configura tus modelos .litertlm en la pestaña Tú → Modelos")
    }
}
