@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import com.example.data.model.ContactItem
import com.example.data.model.ModelMode
import com.example.data.model.ModelSlot
import com.example.data.model.TextProcessing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

internal suspend fun ChatLocalViewModel.runGroupReply(turn: SendTurn) {
    val contact = turn.contact
    val trimmed = turn.trimmed
    val finalUserText = turn.finalUserText
    val previousMessages = turn.previousMessages
    val totalSteps = turn.totalSteps

    val recentContext = previousMessages.takeLast(4).joinToString("\n") { m ->

        "${if (m.isUser) "Usuario" else m.author}: ${m.text.takeLast(800)}"

    }

    val contributions = StringBuilder()

    for ((idx, agent) in contact.members.withIndex()) {

        if (stopRequested) break

        val roleEnd = if (idx == contact.members.lastIndex) {

            "Da la respuesta final clara y completa al usuario."

        } else {

            "Haz tu parte de forma breve y precisa."

        }

        val rawPrompt = "Conversación previa:\n$recentContext\n\nTarea: $finalUserText\n\n" +

            "Aportes del equipo:\n${contributions.takeLast(4000)}\n\n$roleEnd"

        val (prepared, rag) = withContext(Dispatchers.Default) {

            preparePrompt(contact, rawPrompt, agent.name, finalUserText)

        }

        val citations = rag.citations

        val effectiveFigureFile = if (idx == contact.members.lastIndex && rag.shouldAttachImageToModel) {

            rag.matchedFigureFile

        } else null

        val decision = resolveRoute(

            prompt = trimmed,

            requestedMode = effectiveModelMode(contact, agent),

            hasImage = effectiveFigureFile != null && effectiveFigureFile.exists(),

            hasHeavyRag = citations.isNotEmpty(),

            isStudyMode = contact.isStudyMode,

            isBackgroundTask = idx < contact.members.lastIndex && agent.modelMode == ModelMode.AUTO,

        )

        turn.usedSlot = decision.slot

        turn.routingReason = decision.reason

        _streamingText.value = "…"

        _uiState.update {

            it.copy(

                streamingAuthor = agent.name,

                groupStepProgress = idx to totalSteps,

                lastRoutingReason = decision.reason,

                modelStatusText = "${agent.name} (${decision.slot.shortLabel}) · ${idx + 1}/$totalSteps",

            )

        }

        val (rawReply, dur, finalSlot) = runStreamWithFallback(

            preferredSlot = decision.slot,

            conversationKey = "${contact.file.path}_${agent.name}_$idx",

            agent = agent,

            recentHistory = emptyList(),

            summary = "",

            prompt = prepared,

            imageFile = effectiveFigureFile,

            forceFreshConversation = true,

        )

        turn.usedSlot = finalSlot

        turn.durationMs += dur

        val figureMarkdown = if (

            idx == contact.members.lastIndex &&

            rawReply.isNotBlank() &&

            rag.matchedFigureRelPath.isNotBlank() &&

            !rawReply.contains(rag.matchedFigureRelPath)

        ) {

            "\n\n![${rag.matchedFigureLabel}](${rag.matchedFigureRelPath})"

        } else ""

        val reply = when {

            rawReply.isBlank() -> ""

            citations.isNotEmpty() -> "$rawReply$figureMarkdown\n\n📄 Consultado: $citations"

            else -> "$rawReply$figureMarkdown"

        }

        if (reply.isNotBlank()) {

            if (idx == contact.members.lastIndex) turn.lastReplyInMemory = reply

            val secs = (dur.coerceAtLeast(1L)) / 1000f

            val estTok = com.example.data.model.TextProcessing.estimateTokens(rawReply)

            val tps = estTok / secs

            val after = repo.appendMessage(

                chatFile = contact.file,

                text = reply,

                isUser = false,

                author = agent.name,

                modelTag = finalSlot.shortLabel,

                tokensPerSec = tps,

            )

            _uiState.update {

                if (it.openContact?.file?.path == contact.file.path) it.copy(messages = after) else it

            }

            contributions.append("${agent.name}: ${rawReply.takeLast(2000)}\n")

        }

        if (!stopRequested) {

            repo.recordTaskProgress(contact.name, trimmed, idx + 1, totalSteps, isNew = false)

        }

    }

}

internal fun ChatLocalViewModel.finishTurn(
    contact: ContactItem,
    errorText: String?,
    durationMs: Long,
    usedSlot: ModelSlot,
    routingReason: String,
    lastReplyInMemory: String,
) {

    stopForegroundIndicator()

    val sec = (durationMs + 500) / 1000

    _streamingText.value = ""

    _uiState.update {

        it.copy(

            isBusy = false,

            streamingContactPath = null,

            groupStepProgress = null,

            lastDurationSec = sec,

            modelStatusText = if (errorText != null) "Error: $errorText"

            else if (stopRequested) "Respuesta detenida"

            else "${usedSlot.shortLabel} · ${sec} s" + if (routingReason.isNotBlank()) " · $routingReason" else "",

            isModelLoaded = engine.isLoaded,

            loadedSlot = engine.currentLoadedSlot,

        )

    }

    refreshChats()

    refreshMetrics()

    _events.tryEmit(UiEvent.NotifyFinished(contact.name, errorText == null, stopRequested))

    if (_uiState.value.handsFreeContactPath == contact.file.path) {

        if (isAppVisible && errorText == null && !stopRequested) {

            val lastReply = lastReplyInMemory

            voiceController.speak(lastReply) {

                if (isAppVisible && _uiState.value.handsFreeContactPath == contact.file.path) {

                    _events.tryEmit(UiEvent.RequestVoiceInput)

                }

            }

        } else {

            _uiState.update { it.copy(handsFreeContactPath = null) }

        }

    }

    if (!isAppVisible) releaseModelIfAllowed()

}
