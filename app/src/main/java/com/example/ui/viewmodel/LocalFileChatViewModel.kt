package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class ChatRole {
    USER,
    ASSISTANT,
    SYSTEM,
}

data class AttachedFileContext(
    val fileName: String,
    val content: String,
    val truncated: Boolean = false,
    val sourcePath: String? = null,
)

data class EcosystemChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: ChatRole,
    val text: String,
    val attachment: AttachedFileContext? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
)

data class ChatLocalUiState(
    val sessionId: String = "default_file_chat",
    val messages: List<EcosystemChatMessage> = emptyList(),
    val draftText: String = "",
    val attachedFile: AttachedFileContext? = null,
    val isGenerating: Boolean = false,
    val errorMessage: String? = null,
    val navigateToChatPending: Boolean = false,
    val statusBanner: String? = null,
)

interface LocalLlmEngine {
    suspend fun generateResponse(
        prompt: String,
        history: List<EcosystemChatMessage>,
    ): String

    fun streamResponse(
        prompt: String,
        history: List<EcosystemChatMessage>,
    ): Flow<String>
}

interface ChatHistoryRepository {
    suspend fun loadSession(sessionId: String): List<EcosystemChatMessage>
    suspend fun upsertMessage(sessionId: String, message: EcosystemChatMessage)
    suspend fun clearSession(sessionId: String)
}

/**
 * ViewModel dedicado al Chat Local con análisis de archivos (LiteRT-LM),
 * persistencia en Room (`chat_messages`), streaming `Flow<String>`, cancelación
 * con `NonCancellable` y reintento por mensaje.
 *
 * Coexiste sin conflicto con el `ChatLocalViewModel` principal del ecosistema.
 */
class LocalFileChatViewModel(
    private val llmEngine: LocalLlmEngine,
    private val historyRepository: ChatHistoryRepository,
    val sessionId: String = "default_file_chat",
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatLocalUiState(sessionId = sessionId))
    val uiState: StateFlow<ChatLocalUiState> = _uiState.asStateFlow()

    private var generationJob: Job? = null

    init {
        loadHistory()
    }

    fun loadHistory() {
        viewModelScope.launch {
            val stored = runCatching { historyRepository.loadSession(sessionId) }
                .getOrDefault(emptyList())
            _uiState.update { it.copy(messages = stored, errorMessage = null) }
        }
    }

    fun onDraftChange(text: String) {
        _uiState.update { it.copy(draftText = text) }
    }

    fun clearAttachedFile() {
        _uiState.update { it.copy(attachedFile = null) }
    }

    fun consumeNavigationEvent() {
        _uiState.update { it.copy(navigateToChatPending = false) }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun sendFileToLocalChat(
        fileName: String,
        content: String,
        instruction: String = DEFAULT_FILE_INSTRUCTION,
        sourcePath: String? = null,
        autoSend: Boolean = true,
    ) {
        val truncated = content.length > MAX_PROMPT_CHARS
        val safeContent = if (truncated) content.take(MAX_PROMPT_CHARS) else content
        val attachment = AttachedFileContext(
            fileName = fileName,
            content = safeContent,
            truncated = truncated,
            sourcePath = sourcePath,
        )
        _uiState.update {
            it.copy(
                attachedFile = attachment,
                draftText = if (autoSend) "" else instruction,
                navigateToChatPending = true,
                errorMessage = null,
            )
        }
        if (autoSend) {
            dispatchTurn(userText = instruction, attachment = attachment)
        }
    }

    fun sendFileToLocalChat(
        file: File,
        instruction: String = DEFAULT_FILE_INSTRUCTION,
        autoSend: Boolean = true,
    ) {
        viewModelScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    file.bufferedReader(Charsets.UTF_8).use { reader ->
                        val buf = CharArray(MAX_PROMPT_CHARS + 1)
                        val read = reader.read(buf)
                        if (read <= 0) "" else String(buf, 0, read)
                    }
                }.getOrElse { "" }
            }
            if (content.isBlank()) {
                _uiState.update {
                    it.copy(errorMessage = "No se pudo leer contenido de texto desde ${file.name}.")
                }
                return@launch
            }
            sendFileToLocalChat(
                fileName = file.name,
                content = content,
                instruction = instruction,
                sourcePath = file.absolutePath,
                autoSend = autoSend,
            )
        }
    }

    fun submitDraft() {
        if (_uiState.value.isGenerating) return
        val draft = _uiState.value.draftText.trim()
        val attachment = _uiState.value.attachedFile
        if (draft.isEmpty() && attachment == null) return
        val effectiveText = draft.ifEmpty { DEFAULT_FILE_INSTRUCTION }
        _uiState.update { it.copy(draftText = "", attachedFile = null, errorMessage = null) }
        dispatchTurn(userText = effectiveText, attachment = attachment)
    }

    fun cancelGeneration() {
        generationJob?.cancel()
    }

    fun retryMessage(assistantMessageId: String) {
        if (_uiState.value.isGenerating) return
        val current = _uiState.value.messages
        val assistantIdx = current.indexOfFirst { it.id == assistantMessageId }
        if (assistantIdx <= 0) return
        val previousUser = current
            .subList(0, assistantIdx)
            .lastOrNull { it.role == ChatRole.USER } ?: return
        val historyBeforeTurn = current.subList(0, assistantIdx).filterNot { it.id == previousUser.id }
        val updatedList = current.filterNot { it.id == assistantMessageId }
        _uiState.update { it.copy(messages = updatedList, errorMessage = null) }
        streamAssistantReply(
            userMessage = previousUser,
            historyForPrompt = historyBeforeTurn,
        )
    }

    fun clearSession() {
        cancelGeneration()
        viewModelScope.launch {
            runCatching { historyRepository.clearSession(sessionId) }
            _uiState.update {
                it.copy(
                    messages = emptyList(),
                    draftText = "",
                    attachedFile = null,
                    isGenerating = false,
                    errorMessage = null,
                )
            }
        }
    }

    private fun dispatchTurn(userText: String, attachment: AttachedFileContext?) {
        val historySnapshot = _uiState.value.messages
        val userMsg = EcosystemChatMessage(
            role = ChatRole.USER,
            text = userText,
            attachment = attachment,
            timestampMs = System.currentTimeMillis(),
        )
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg,
                attachedFile = null,
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            runCatching { historyRepository.upsertMessage(sessionId, userMsg) }
        }
        streamAssistantReply(userMessage = userMsg, historyForPrompt = historySnapshot)
    }

    private fun streamAssistantReply(
        userMessage: EcosystemChatMessage,
        historyForPrompt: List<EcosystemChatMessage>,
    ) {
        generationJob?.cancel()
        val assistantId = UUID.randomUUID().toString()
        val placeholder = EcosystemChatMessage(
            id = assistantId,
            role = ChatRole.ASSISTANT,
            text = "",
            timestampMs = System.currentTimeMillis(),
            isStreaming = true,
            isError = false,
        )
        _uiState.update {
            it.copy(
                messages = it.messages + placeholder,
                isGenerating = true,
                errorMessage = null,
            )
        }

        val prompt = buildPrompt(userMessage.text, userMessage.attachment)
        generationJob = viewModelScope.launch {
            val acc = StringBuilder()
            try {
                historyRepository.upsertMessage(sessionId, placeholder)
                llmEngine.streamResponse(prompt = prompt, history = historyForPrompt)
                    .collect { chunk ->
                        if (chunk.isEmpty()) return@collect
                        acc.append(chunk)
                        val partial = acc.toString()
                        _uiState.update { state ->
                            state.copy(
                                messages = state.messages.map { msg ->
                                    if (msg.id == assistantId) {
                                        msg.copy(text = partial, isStreaming = true, isError = false)
                                    } else msg
                                },
                            )
                        }
                    }
                val finalMsg = placeholder.copy(
                    text = acc.toString().ifBlank { "Sin respuesta del modelo local." },
                    isStreaming = false,
                    isError = false,
                    timestampMs = System.currentTimeMillis(),
                )
                historyRepository.upsertMessage(sessionId, finalMsg)
                _uiState.update { state ->
                    state.copy(
                        isGenerating = false,
                        messages = state.messages.map { if (it.id == assistantId) finalMsg else it },
                    )
                }
            } catch (_: CancellationException) {
                val partialText = acc.toString().ifBlank { "Generación detenida." }
                val stoppedMsg = placeholder.copy(
                    text = partialText,
                    isStreaming = false,
                    isError = false,
                    timestampMs = System.currentTimeMillis(),
                )
                withContext(NonCancellable) {
                    runCatching { historyRepository.upsertMessage(sessionId, stoppedMsg) }
                }
                _uiState.update { state ->
                    state.copy(
                        isGenerating = false,
                        messages = state.messages.map { if (it.id == assistantId) stoppedMsg else it },
                    )
                }
            } catch (t: Throwable) {
                val errText = t.message?.takeIf { it.isNotBlank() }
                    ?: "Error al ejecutar el modelo local."
                val errMsg = placeholder.copy(
                    text = errText,
                    isStreaming = false,
                    isError = true,
                    timestampMs = System.currentTimeMillis(),
                )
                withContext(NonCancellable) {
                    runCatching { historyRepository.upsertMessage(sessionId, errMsg) }
                }
                _uiState.update { state ->
                    state.copy(
                        isGenerating = false,
                        errorMessage = errText,
                        messages = state.messages.map { if (it.id == assistantId) errMsg else it },
                    )
                }
            }
        }
    }

    private fun buildPrompt(instruction: String, attachment: AttachedFileContext?): String {
        if (attachment == null) return instruction
        val truncNote = if (attachment.truncated) {
            "\n[Nota: el archivo fue truncado a los primeros $MAX_PROMPT_CHARS caracteres.]"
        } else ""
        return buildString {
            appendLine("Archivo adjunto: ${attachment.fileName}$truncNote")
            appendLine("```")
            appendLine(attachment.content)
            appendLine("```")
            appendLine()
            appendLine("Instrucción del usuario: $instruction")
        }
    }

    companion object {
        const val MAX_PROMPT_CHARS = 6_000
        const val DEFAULT_FILE_INSTRUCTION = "Analiza este archivo y resume sus puntos clave."
    }
}
