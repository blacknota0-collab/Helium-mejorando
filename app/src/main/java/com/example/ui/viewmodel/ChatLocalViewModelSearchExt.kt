package com.example.ui.viewmodel

import com.example.data.model.ModelSlot
import com.example.data.security.WebSafetyGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update

/**
 * ViewModel extensions powering the private HTTPS Safe Search screen and fenced
 * local-AI summaries resistant to indirect prompt injection from web pages.
 */
fun ChatLocalViewModel.openSafeSearch() {
    _uiState.update { cur ->
        cur.copy(toolOverlay = ToolOverlay.SafeSearch)
    }
}

suspend fun ChatLocalViewModel.askLocalAiAboutWebPage(
    question: String,
    pageText: String,
    sourceDomain: String,
): Result<String> {
    val cleanQuestion = WebSafetyGuard.sanitizeShortText(question, maxChars = 240)
        .ifBlank { "Resume los puntos principales de forma clara y objetiva." }
    if (!engine.isModelPresent) {
        return Result.failure(
            IllegalStateException("Instala un modelo .litertlm en Tú → Modelos para resumir páginas con IA local."),
        )
    }
    val slot = when {
        engine.isFastPresent -> ModelSlot.FAST
        engine.isProPresent -> ModelSlot.PRO
        else -> return Result.failure(IllegalStateException("No hay modelo local disponible."))
    }

    val guarded = WebSafetyGuard.buildGuardedAiPrompt(
        taskDirective = "Tarea del usuario: $cleanQuestion",
        untrustedExternalText = pageText,
        sourceLabel = sourceDomain.ifBlank { "web" },
        maxChars = WebSafetyGuard.DEFAULT_MAX_AI_CONTEXT_CHARS,
    )

    return try {
        val raw = engine.runSingleTurn(
            slot = slot,
            maxTokens = 2048,
            prompt = guarded.userPrompt,
            systemInstruction = guarded.systemInstruction,
            temperature = 0.2,
            topK = 16,
            topP = 0.9,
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
        _uiState.update { cur ->
            cur.copy(
                isModelLoaded = engine.isLoaded,
                loadedSlot = engine.currentLoadedSlot,
            )
        }
        val cleanOutput = WebSafetyGuard.sanitizeAiWebOutput(raw)
        if (cleanOutput.isBlank()) {
            Result.failure(IllegalStateException("La IA no devolvió respuesta."))
        } else {
            Result.success(cleanOutput)
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }
}
