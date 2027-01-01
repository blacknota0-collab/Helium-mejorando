package com.example.ui.viewmodel

import com.example.data.model.ModelSlot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update

/** Opens the hardened TeleDrive & Hybrid Cloud AI hub overlay. */
fun ChatLocalViewModel.openTeleDrive() {
    _uiState.update { cur ->
        cur.copy(toolOverlay = ToolOverlay.TeleDrive)
    }
}

/** Opens the standalone minimalist File Manager directly from Herramientas. */
fun ChatLocalViewModel.openFileManager() {
    _uiState.update { cur ->
        cur.copy(toolOverlay = ToolOverlay.FileManager)
    }
}

/** Opens the Local File Chat (LiteRT-LM) overlay, optionally pre-attaching a text/code file. */
fun ChatLocalViewModel.openLocalFileChat(
    fileName: String? = null,
    content: String? = null,
    sourcePath: String? = null,
    autoSend: Boolean = true,
) {
    _uiState.update { cur ->
        cur.copy(
            toolOverlay = ToolOverlay.LocalFileChat(
                fileName = fileName,
                content = content,
                sourcePath = sourcePath,
                autoSend = autoSend,
            ),
        )
    }
}

/** Reuses the single in-RAM LocalInferenceEngine as the automatic offline fallback for AiFallbackRouter. */
suspend fun ChatLocalViewModel.runLocalAiForRouter(
    systemPrompt: String,
    userPrompt: String,
): Result<String> {
    if (!engine.isModelPresent) {
        return Result.failure(IllegalStateException("No hay modelo local instalado."))
    }
    val slot = when {
        engine.isFastPresent -> ModelSlot.FAST
        engine.isProPresent -> ModelSlot.PRO
        else -> return Result.failure(IllegalStateException("No hay modelo local disponible."))
    }
    return try {
        val raw = engine.runSingleTurn(
            slot = slot,
            maxTokens = 1024,
            prompt = userPrompt.take(4_000),
            systemInstruction = systemPrompt.take(2_000),
            temperature = 0.4,
            topK = 20,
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
        Result.success(raw)
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }
}
