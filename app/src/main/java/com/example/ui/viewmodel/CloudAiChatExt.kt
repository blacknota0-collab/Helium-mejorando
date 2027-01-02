package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.ai.cloud.AiFallbackRouter
import com.example.data.ai.cloud.CloudAiAgents
import com.example.data.ai.cloud.CloudChatMessage
import com.example.data.model.ChatMessage
import com.example.data.model.ContactItem
import com.example.data.security.NetworkShield
import com.example.data.teledrive.TeleDriveVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Handles messaging inside individual Cloud AI agent chats (`IA · Groq`, `IA · Gemini`, etc.)
 * and inside the unified `Consejo IA (Nube)` group chat — completely detached from TeleDrive.
 */
internal fun ChatLocalViewModel.sendToCloudAiChat(
    contact: ContactItem,
    userText: String,
    previousMessages: List<ChatMessage>,
) {
    val context = getApplication<android.app.Application>()
    val vault = TeleDriveVault(context)
    val router = AiFallbackRouter.shared
    val isGroup = CloudAiAgents.isCloudGroup(contact)

    repo.saveDraft(contact.file, "")
    val afterUser = repo.appendMessage(
        chatFile = contact.file,
        text = userText,
        isUser = true,
        author = "",
    )
    _streamingText.value = "…"
    _uiState.update {
        it.copy(
            messages = if (it.openContact?.file?.path == contact.file.path) afterUser else it.messages,
            draftText = "",
            quotedMessage = "",
            isBusy = true,
            streamingContactPath = contact.file.path,
            streamingAuthor = if (isGroup) CloudAiAgents.CLOUD_AI_GROUP_NAME else contact.name,
        )
    }

    viewModelScope.launch {
        val snapshot = withContext(Dispatchers.IO) { vault.loadSnapshot() }
        val history = previousMessages.takeLast(8).map { msg ->
            CloudChatMessage(
                role = if (msg.isUser) "user" else "assistant",
                content = msg.text.take(2_500),
            )
        } + CloudChatMessage(role = "user", content = userText.take(4_000))

        val targets = if (isGroup) {
            CloudAiAgents.selectTargetsForGroupMessage(userText)
        } else {
            listOfNotNull(CloudAiAgents.resolveProvider(contact.name))
        }

        val configuredTargets = targets.filter { p ->
            (snapshot.providerEnabled[p] ?: true) && !vault.getProviderKey(p).isNullOrBlank()
        }

        if (configuredTargets.isEmpty()) {
            val missingLabel = if (isGroup) {
                "Ninguna IA en la nube tiene clave API guardada todavía. Abre Herramientas → Claves IA Nube para agregar una o varias (Groq, Gemini, OpenRouter, etc.) y vuelve a escribir aquí."
            } else {
                "Falta la clave API de ${targets.firstOrNull()?.displayName ?: contact.name}. Agrégala cifrada en Herramientas → Claves IA Nube para chatear con este agente."
            }
            val updated = withContext(Dispatchers.IO) {
                repo.appendMessage(
                    chatFile = contact.file,
                    text = missingLabel,
                    isUser = false,
                    author = if (isGroup) "Sistema" else contact.name,
                    modelTag = "Sin clave",
                )
            }
            _streamingText.value = ""
            _uiState.update {
                it.copy(
                    messages = if (it.openContact?.file?.path == contact.file.path) updated else it.messages,
                    isBusy = false,
                    streamingContactPath = "",
                )
            }
            return@launch
        }

        var latestMessages = afterUser
        for (provider in configuredTargets) {
            val specName = CloudAiAgents.specs.firstOrNull { it.provider == provider }?.agentName ?: provider.displayName
            _uiState.update { it.copy(streamingAuthor = specName) }
            _streamingText.value = "Consultando a ${provider.displayName}…"

            val res = router.completeWithFallback(
                providerOrder = listOf(provider),
                keyLookup = { p -> if (p == provider) vault.getProviderKey(p) else null },
                enabledLookup = { p -> p == provider },
                modelLookup = { p -> snapshot.providerModels[p] ?: p.defaultModel },
                systemPrompt = "Eres $specName en un chat de Chat Local. Responde de forma clara, útil y concisa en español.",
                messages = history,
                localFallback = null,
            )

            val replyText = res.fold(
                onSuccess = { out -> out.text },
                onFailure = { err -> "⚠️ ${NetworkShield.scrubSensitiveTokens(err.message ?: "Error al responder.")}" },
            )
            val modelLabel = snapshot.providerModels[provider] ?: provider.defaultModel

            latestMessages = withContext(Dispatchers.IO) {
                repo.appendMessage(
                    chatFile = contact.file,
                    text = replyText,
                    isUser = false,
                    author = specName,
                    modelTag = modelLabel.substringAfterLast('/').take(22),
                )
            }
            _uiState.update {
                it.copy(messages = if (it.openContact?.file?.path == contact.file.path) latestMessages else it.messages)
            }
        }

        _streamingText.value = ""
        _uiState.update {
            it.copy(
                isBusy = false,
                streamingContactPath = "",
                streamingAuthor = "",
            )
        }
        refreshChats()
    }
}

/** Opens the standalone Cloud AI Keys Vault screen from Herramientas or Chat. */
fun ChatLocalViewModel.openCloudAiVault() {
    _uiState.update { it.copy(toolOverlay = ToolOverlay.CloudAiVault) }
}

/** Opens the unified Media Center (Imágenes, Videos y Música). */
fun ChatLocalViewModel.openMediaCenter(tab: MediaCenterTab = MediaCenterTab.ALL) {
    _uiState.update { it.copy(toolOverlay = ToolOverlay.MediaCenter(tab)) }
}

/** Opens the Documents & Skills Library from Hub. */
fun ChatLocalViewModel.openLibrary() {
    _uiState.update { it.copy(toolOverlay = ToolOverlay.Library) }
}

/** Opens the music tab inside the unified Media Center. */
fun ChatLocalViewModel.openNeriPlayer() = openMediaCenter(MediaCenterTab.MUSIC)

/** Opens the unified Media Center from Hub or legacy shortcuts. */
fun ChatLocalViewModel.openMediaGallery() = openMediaCenter(MediaCenterTab.ALL)

/** Kept for compatibility with any caller opening from secondary screens. */
fun ChatLocalViewModel.openFromSpace(open: () -> Unit) {
    open()
}
