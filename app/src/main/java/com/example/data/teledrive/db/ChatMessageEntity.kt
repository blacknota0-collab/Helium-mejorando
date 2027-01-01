package com.example.data.teledrive.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "chat_messages",
    indices = [
        Index(value = ["sessionId", "timestampMs"]),
    ],
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val text: String,
    val attachmentFileName: String? = null,
    val attachmentContent: String? = null,
    val attachmentTruncated: Boolean = false,
    val attachmentSourcePath: String? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
)
