@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import com.example.data.model.Agent
import com.example.data.model.ChatMessage
import com.example.data.model.ContactItem
import com.example.data.model.ModelSlot
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update

internal suspend fun ChatLocalViewModel.runStreamWithFallback(

    preferredSlot: ModelSlot,

    conversationKey: String,

    agent: Agent?,

    recentHistory: List<ChatMessage>,

    summary: String,

    prompt: String,

    imageFile: File?,

    forceFreshConversation: Boolean,

    temperatureOverride: Double? = null,

    topKOverride: Int? = null,

    topPOverride: Double? = null,

    systemInstructionOverride: String? = null,

): Triple<String, Long, ModelSlot> {

    return try {

        val (reply, dur) = engine.streamChatTurn(

            slot = preferredSlot,

            maxTokens = maxTokensFor(preferredSlot),

            conversationKey = conversationKey,

            agent = agent,

            recentHistory = recentHistory,

            summary = summary,

            prompt = prompt,

            imageFile = imageFile,

            forceFreshConversation = forceFreshConversation,

            temperatureOverride = temperatureOverride,

            topKOverride = topKOverride,

            topPOverride = topPOverride,

            systemInstructionOverride = systemInstructionOverride,

            onChunk = { chunk -> emitStreamingChunk(chunk) },

            onStatus = { status ->

                _uiState.update {

                    it.copy(

                        modelStatusText = status,

                        isModelLoaded = engine.isLoaded,

                        loadedSlot = engine.currentLoadedSlot,

                    )

                }

            },

        )

        emitStreamingChunk(reply, force = true)

        Triple(reply, dur, preferredSlot)

    } catch (err: Throwable) {

        val errMsg = err.message.orEmpty()

        val isImageDecodeError = errMsg.contains("Failed to decode image", ignoreCase = true) ||

            errMsg.contains("No se pudo decodificar la imagen", ignoreCase = true) ||

            (errMsg.contains("INVALID_ARGUMENT", ignoreCase = true) && errMsg.contains("image", ignoreCase = true))

        if (!stopRequested && !isImageDecodeError && preferredSlot == ModelSlot.PRO && engine.isFastPresent) {

            emitToast("E4B sin memoria suficiente · liberando RAM y cambiando a E2B")

            _uiState.update { it.copy(modelStatusText = "Liberando E4B…") }

            engine.releaseMemoryAndSettle(pauseMs = 500L)

            val (reply, dur) = engine.streamChatTurn(

                slot = ModelSlot.FAST,

                maxTokens = maxTokensFor(ModelSlot.FAST),

                conversationKey = conversationKey,

                agent = agent,

                recentHistory = recentHistory,

                summary = summary,

                prompt = prompt,

                imageFile = imageFile,

                forceFreshConversation = true,

                temperatureOverride = temperatureOverride,

                topKOverride = topKOverride,

                topPOverride = topPOverride,

                systemInstructionOverride = systemInstructionOverride,

                onChunk = { chunk -> emitStreamingChunk(chunk) },

                onStatus = { status ->

                    _uiState.update {

                        it.copy(

                            modelStatusText = status,

                            isModelLoaded = engine.isLoaded,

                            loadedSlot = engine.currentLoadedSlot,

                        )

                    }

                },

            )

            emitStreamingChunk(reply, force = true)

            Triple(reply, dur, ModelSlot.FAST)

        } else {

            throw err

        }

    }

}

internal suspend fun ChatLocalViewModel.maybeRefreshSummary(contact: ContactItem, all: List<ChatMessage>): String {

    val older = all.dropLast(12)

    if (older.size < 4) return ""

    val signature = "${all.first().timestamp}_${all.first().text.take(30)}"

    val existing = repo.getSummary(contact.file, signature, older.size)

    if (existing != null && older.size - existing.second < 8) return existing.first



    val summarySlot = if (engine.isFastPresent) ModelSlot.FAST else ModelSlot.PRO

    _uiState.update { it.copy(modelStatusText = "repasando la conversación (${summarySlot.shortLabel})…") }

    val prevText = existing?.first.orEmpty()

    val prevCount = existing?.second ?: 0

    val newSlice = older.drop(prevCount).takeLast(16).joinToString("\n") { m ->

        "${if (m.isUser) "Usuario" else "IA"}: ${m.text.take(400)}"

    }

    val summary = runCatching {

        engine.runSingleTurn(

            slot = summarySlot,

            maxTokens = maxTokensFor(summarySlot),

            prompt = "Resumen anterior: $prevText\n\nMensajes nuevos:\n$newSlice\n\n" +

                "Escribe un resumen actualizado de máximo 120 palabras con datos, decisiones y pendientes. No inventes.",

            onChunk = {},

        )

    }.getOrDefault("").take(1200)

    if (summary.isNotBlank() && !stopRequested) {

        repo.saveSummary(contact.file, summary, older.size, signature)

    }

    return summary

}

fun ChatLocalViewModel.stopGeneration() {

    stopRequested = true

    engine.cancelActive()

    _uiState.update { it.copy(modelStatusText = "Deteniendo…") }

}

fun ChatLocalViewModel.regenerateLast(contact: ContactItem, forcedSlot: ModelSlot? = null) {

    if (_uiState.value.isBusy) return

    val msgs = repo.loadMessages(contact.file)

    val lastUserIdx = msgs.indexOfLast { it.isUser }

    if (lastUserIdx < 0) return

    val prompt = msgs[lastUserIdx].text

    val img = msgs[lastUserIdx].imageFileName.takeIf { it.isNotEmpty() }?.let { File(repo.photosDir, it) }

    repo.replaceMessages(contact.file, msgs.take(lastUserIdx))

    engine.resetConversation()

    sendMessage(contact, prompt, img, forcedSlot = forcedSlot)

}
