@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.model.ChatMessage
import com.example.data.model.ContactItem
import com.example.data.model.ModelSlot
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

fun ChatLocalViewModel.sendMessage(

    contact: ContactItem,

    rawText: String,

    imageFile: File? = null,

    forcedSlot: ModelSlot? = null,

    forceConceptMap: Boolean = false,

) {

    val state = _uiState.value

    val trimmed = rawText.trim()

    if (trimmed.isEmpty() && imageFile == null) return



    // Tanda 4: /img <descripción> command launches local Image Studio straight from chat

    if (trimmed.startsWith("/img ", ignoreCase = true) || trimmed.equals("/img", ignoreCase = true)) {

        val imgPrompt = trimmed.removePrefix("/img").removePrefix("/IMG").trim()

        repo.saveDraft(contact.file, "")

        _uiState.update { it.copy(draftText = "") }

        openImageStudio(initialPrompt = imgPrompt.ifBlank { null })

        if (imgPrompt.isNotBlank() && _uiState.value.imageStudio.models.isNotEmpty() && imageEngine.isBinaryPresent) {

            enqueueCurrentStudioBatch(startImmediately = true)

            emitToast("Generando «${imgPrompt.take(40)}» desde el chat")

        } else if (imgPrompt.isBlank()) {

            emitToast("Escribe tu prompt después de /img")

        }

        return

    }



    if (state.isBusy) {

        emitToast("Hay otra respuesta en curso")

        return

    }

    if (com.example.data.ai.cloud.CloudAiAgents.isCloudChat(contact)) {
        val prev = repo.loadMessages(contact.file)
        val finalCloudText = if (state.quotedMessage.isNotBlank()) {
            "↩ «${state.quotedMessage}»\n\n$trimmed"
        } else trimmed
        sendToCloudAiChat(contact, finalCloudText, prev)
        return
    }

    if (!engine.isModelPresent) {

        emitToast("Primero elige un modelo .litertlm en Tú → Modelos")

        return

    }



    // Bidirectional RAM swap: stop Image Studio loopback server before loading/running LLM

    if (imageEngineDelegate.isInitialized() && imageEngine.getRuntimeStatus().isServerRunning && !_uiState.value.imageStudio.isGenerating) {

        imageEngine.stopServer()

    }



    val finalUserText = if (state.quotedMessage.isNotBlank()) {

        "↩ «${state.quotedMessage}»\n\n$trimmed"

    } else trimmed



    repo.saveDraft(contact.file, "")

    val previousMessages = repo.loadMessages(contact.file)

    val updatedMessages = repo.appendMessage(

        chatFile = contact.file,

        text = finalUserText,

        isUser = true,

        author = "",

        imageFileName = imageFile?.name ?: "",

    )

    stopRequested = false

    val isVoiceActive = state.handsFreeContactPath == contact.file.path

    _streamingText.value = "…"

    _uiState.update {

        it.copy(

            messages = if (it.openContact?.file?.path == contact.file.path) updatedMessages else it.messages,

            draftText = "",

            quotedMessage = "",

            isBusy = true,

            streamingContactPath = contact.file.path,

            streamingAuthor = contact.name,

            groupStepProgress = if (contact.isGroup) 0 to contact.members.size else null,

        )

    }

    startForegroundIndicator(contact.name)



    activeTaskJob = viewModelScope.launch {

        var errorText: String? = null

        var durationMs = 0L

        var usedSlot = forcedSlot ?: ModelSlot.FAST

        var routingReason = ""

        var lastReplyInMemory: String = ""

        try {

            val totalSteps = if (contact.isGroup) contact.members.size else 1

            repo.recordTaskProgress(contact.name, trimmed, 0, totalSteps, isNew = true)



            val turn = SendTurn(
                contact, trimmed, finalUserText, previousMessages, imageFile,
                forcedSlot, forceConceptMap, isVoiceActive, totalSteps,
                usedSlot,
            )
            try {
                if (!contact.isGroup) runSingleReply(turn) else runGroupReply(turn)
            } finally {
                usedSlot = turn.usedSlot
                durationMs = turn.durationMs
                routingReason = turn.routingReason
                lastReplyInMemory = turn.lastReplyInMemory
            }

        } catch (e: Throwable) {

            if (!stopRequested) {

                errorText = e.message ?: e.toString()

                val partial = _streamingText.value.trim()

                if (partial.isNotBlank() && partial != "…") {

                    lastReplyInMemory = partial

                    val after = repo.appendMessage(

                        chatFile = contact.file,

                        text = partial,

                        isUser = false,

                        author = _uiState.value.streamingAuthor,

                        modelTag = usedSlot.shortLabel,

                    )

                    _uiState.update {

                        if (it.openContact?.file?.path == contact.file.path) it.copy(messages = after) else it

                    }

                }

            }

        } finally {
            finishTurn(contact, errorText, durationMs, usedSlot, routingReason, lastReplyInMemory)
        }

    }

}

internal class SendTurn(
    val contact: ContactItem,
    val trimmed: String,
    val finalUserText: String,
    val previousMessages: List<ChatMessage>,
    val imageFile: File?,
    val forcedSlot: ModelSlot?,
    val forceConceptMap: Boolean,
    val isVoiceActive: Boolean,
    val totalSteps: Int,
    var usedSlot: ModelSlot,
) {
    var durationMs = 0L
    var routingReason = ""
    var lastReplyInMemory: String = ""
}
