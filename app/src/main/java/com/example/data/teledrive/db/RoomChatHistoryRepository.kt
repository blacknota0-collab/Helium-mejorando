package com.example.data.teledrive.db

import com.example.ui.viewmodel.AttachedFileContext
import com.example.ui.viewmodel.ChatHistoryRepository
import com.example.ui.viewmodel.ChatRole
import com.example.ui.viewmodel.EcosystemChatMessage

class RoomChatHistoryRepository(
    private val dao: ChatMessageDao,
) : ChatHistoryRepository {

    override suspend fun loadSession(sessionId: String): List<EcosystemChatMessage> {
        return dao.getMessagesBySession(sessionId).map { it.toDomain() }
    }

    override suspend fun upsertMessage(sessionId: String, message: EcosystemChatMessage) {
        dao.upsertMessage(message.toEntity(sessionId))
    }

    override suspend fun clearSession(sessionId: String) {
        dao.deleteSession(sessionId)
    }

    private fun ChatMessageEntity.toDomain(): EcosystemChatMessage {
        val parsedRole = runCatching { ChatRole.valueOf(role) }.getOrDefault(ChatRole.USER)
        val attachment = if (!attachmentFileName.isNullOrBlank() && attachmentContent != null) {
            AttachedFileContext(
                fileName = attachmentFileName,
                content = attachmentContent,
                truncated = attachmentTruncated,
                sourcePath = attachmentSourcePath,
            )
        } else null
        return EcosystemChatMessage(
            id = id,
            role = parsedRole,
            text = text,
            attachment = attachment,
            timestampMs = timestampMs,
            isStreaming = false,
            isError = isError,
        )
    }

    private fun EcosystemChatMessage.toEntity(sessionId: String): ChatMessageEntity {
        return ChatMessageEntity(
            id = id,
            sessionId = sessionId,
            role = role.name,
            text = text,
            attachmentFileName = attachment?.fileName,
            attachmentContent = attachment?.content,
            attachmentTruncated = attachment?.truncated ?: false,
            attachmentSourcePath = attachment?.sourcePath,
            timestampMs = timestampMs,
            isStreaming = isStreaming,
            isError = isError,
        )
    }
}
