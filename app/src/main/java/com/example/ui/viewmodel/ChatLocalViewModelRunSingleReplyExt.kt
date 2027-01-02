@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import com.example.data.ai.ModelRoutingDecision
import com.example.data.model.ConceptMapMode
import com.example.data.model.ConceptMapParser
import com.example.data.model.TextProcessing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

internal suspend fun ChatLocalViewModel.runSingleReply(turn: SendTurn) {
    val contact = turn.contact
    val trimmed = turn.trimmed
    val finalUserText = turn.finalUserText
    val previousMessages = turn.previousMessages
    val imageFile = turn.imageFile
    val forcedSlot = turn.forcedSlot
    val forceConceptMap = turn.forceConceptMap
    val isVoiceActive = turn.isVoiceActive

    val summary = maybeRefreshSummary(contact, previousMessages)

    val (prepared, rag) = withContext(Dispatchers.Default) {

        preparePrompt(contact, finalUserText, contact.name)

    }

    val citations = rag.citations

    val effectiveImageFile = imageFile ?: rag.matchedFigureFile?.takeIf { rag.shouldAttachImageToModel }

    val agent = contact.members.firstOrNull()

    val isConceptMapRequest = forceConceptMap || ConceptMapParser.isConceptMapIntent(trimmed)

    val tempOverride = if (isConceptMapRequest) ConceptMapMode.CHAT_DEFAULT_TEMPERATURE else null

    val topKOverride = if (isConceptMapRequest) ConceptMapMode.topKFor(ConceptMapMode.CHAT_DEFAULT_TEMPERATURE) else null

    val topPOverride = if (isConceptMapRequest) ConceptMapMode.topPFor(ConceptMapMode.CHAT_DEFAULT_TEMPERATURE) else null

    val sysOverride = if (isConceptMapRequest) ConceptMapParser.systemInstructionFor(ConceptMapMode.STRICT) else null

    val effectivePrompt = if (isConceptMapRequest) ConceptMapParser.buildChatPrompt(prepared) else prepared

    val decision = if (forcedSlot != null && engine.fileFor(forcedSlot).exists()) {

        ModelRoutingDecision(forcedSlot, "Solicitado (${forcedSlot.shortLabel})")

    } else {

        val hasRecentImg = previousMessages.takeLast(3).any { it.imageFileName.isNotEmpty() }

        resolveRoute(

            prompt = trimmed,

            requestedMode = effectiveModelMode(contact, agent),

            hasImage = effectiveImageFile != null && effectiveImageFile.exists(),

            hasHeavyRag = citations.isNotEmpty() || effectivePrompt.length > 3600,

            isStudyMode = contact.isStudyMode,

            isVoiceMode = isVoiceActive,

            hasRecentImage = hasRecentImg,

        )

    }

    turn.usedSlot = decision.slot

    turn.routingReason = if (isConceptMapRequest) {

        "Mapa conceptual (temp 0.15)"

    } else if (imageFile == null && rag.shouldAttachImageToModel && rag.matchedFigureFile != null) {

        "Figura + documento (${decision.reason})"

    } else decision.reason

    if (decision.fallbackApplied) {

        emitToast(decision.reason)

    }

    _uiState.update {

        it.copy(

            lastRoutingReason = turn.routingReason,

            modelStatusText = "${decision.slot.shortLabel} · ${turn.routingReason}",

        )

    }



    if (!stopRequested) {

        val (rawReply, dur, finalSlot) = runStreamWithFallback(

            preferredSlot = decision.slot,

            conversationKey = contact.file.path,

            agent = agent,

            recentHistory = previousMessages.takeLast(6),

            summary = summary,

            prompt = effectivePrompt,

            imageFile = effectiveImageFile,

            forceFreshConversation = citations.isNotEmpty() || forcedSlot != null || isConceptMapRequest || (effectiveImageFile != null),

            temperatureOverride = tempOverride,

            topKOverride = topKOverride,

            topPOverride = topPOverride,

            systemInstructionOverride = sysOverride,

        )

        turn.usedSlot = finalSlot

        turn.durationMs = dur

        val figureMarkdown = if (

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

            turn.lastReplyInMemory = reply

            val secs = (dur.coerceAtLeast(1L)) / 1000f

            val estTok = com.example.data.model.TextProcessing.estimateTokens(rawReply)

            val tps = estTok / secs

            val after = repo.appendMessage(

                chatFile = contact.file,

                text = reply,

                isUser = false,

                author = contact.name,

                modelTag = finalSlot.shortLabel,

                tokensPerSec = tps,

            )

            repo.appendGenerationMetric(

                com.example.data.model.GenerationMetric(

                    timestamp = System.currentTimeMillis(),

                    slotLabel = finalSlot.shortLabel,

                    routingReason = turn.routingReason,

                    durationMs = dur,

                    ttftMs = engine.lastTtftMs,

                    chars = rawReply.length,

                    approxTokensPerSec = tps,

                ),

            )

            _uiState.update {

                if (it.openContact?.file?.path == contact.file.path) it.copy(messages = after) else it

            }

        }

        if (citations.isNotEmpty() || isConceptMapRequest) engine.resetConversation()

        if (!stopRequested) repo.recordTaskProgress(contact.name, trimmed, 1, 1, isNew = false)

    }

}
