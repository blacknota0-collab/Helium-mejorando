package com.example.data.model


import androidx.compose.runtime.Immutable
import java.io.File

enum class ModelSlot(val label: String, val shortLabel: String, val fileName: String) {
    FAST("Rápido (E2B)", "E2B", "modelo_rapido.litertlm"),
    PRO("Potente / Visión (E4B)", "E4B", "modelo_potente.litertlm"),
}

enum class ModelMode(val label: String, val shortLabel: String) {
    AUTO("Automático", "Auto"),
    FAST("Rápido (E2B)", "E2B"),
    PRO("Potente (E4B)", "E4B"),
}

@Immutable
data class Agent(
    val name: String,
    val instructions: String,
    val temperature: Double = 0.7,
    val colorIndex: Int = 0,
    val avatarEmoji: String = "",
    val modelMode: ModelMode = ModelMode.AUTO,
    val id: String = "",
    val isCustom: Boolean = false,
    val isSavedFromRandom: Boolean = false,
    val createdAt: Long = 0L,
)

@Immutable
data class Group(
    val name: String,
    val memberNames: List<String>,
)

@Immutable
data class ContactItem(
    val name: String,
    val file: File,
    val members: List<Agent>,
    val isGroup: Boolean = false,
    val lastMessage: String = "",
    val lastModified: Long = 0L,
    val isPinned: Boolean = false,
    val tag: String = "",
    val isStudyMode: Boolean = false,
    val isArchived: Boolean = false,
) {
    val isCustomAgent: Boolean get() = !isGroup && members.size == 1
    val isAssistant: Boolean get() = !isGroup && members.isEmpty() && name == "Asistente"
}

@Immutable
data class ChatMessage(
    val id: String,
    val text: String,
    val isUser: Boolean,
    val author: String = "IA",
    val timestamp: Long = 0L,
    val imageFileName: String = "",
    val modelTag: String = "",
    val tokensPerSec: Float = 0f,
)

enum class PdfImportMode {
    TEXT_ONLY,
    TEXT_AND_FIGURES,
}

@Immutable
data class GlobalSearchResult(
    val contact: ContactItem,
    val snippet: String,
    val matchStart: Int,
    val matchEnd: Int,
    val messageIndex: Int,
)

@Immutable
data class Skill(
    val name: String,
    val guide: String,
)

@Immutable
data class DocumentInfo(
    val file: File,
    val name: String,
    val folder: String,
    val ownerAgent: String,
    val sizeBytes: Long,
    val lastModified: Long,
)

@Immutable
data class TaskEntry(
    val index: Int,
    val contactName: String,
    val promptPreview: String,
    val completedSteps: Int,
    val totalSteps: Int,
)

@Immutable
data class ArchivedChat(
    val fileName: String,
    val contactName: String,
    val isGroup: Boolean,
    val title: String,
)

@Immutable
data class QuizQuestion(
    val text: String,
    val options: List<String>,
    val correctIndex: Int,
    val evidence: String = "",
)

@Immutable
data class SavedQuiz(
    val timestamp: Long,
    val questions: List<QuizQuestion>,
)

@Immutable
data class FavoriteItem(
    val text: String,
    val contactName: String,
    val timestamp: Long,
    val tag: String = "",
)

@Immutable
data class QuickTemplate(
    val name: String,
    val prompt: String,
    val isBuiltIn: Boolean = false,
)

@Immutable
data class StoryEntry(
    val file: File,
    val title: String,
    val lastModified: Long,
    val content: String,
)

@Immutable
data class PendingSessionInfo(
    val type: String,
    val label: String,
)

@Immutable
data class GenerationMetric(
    val timestamp: Long,
    val slotLabel: String,
    val routingReason: String,
    val durationMs: Long,
    val ttftMs: Long,
    val chars: Int,
    val approxTokensPerSec: Float,
)

@Immutable
data class StorageStats(
    val modelBytes: Long,
    val fastModelBytes: Long,
    val proModelBytes: Long,
    val photosBytes: Long,
    val docsBytes: Long,
    val cacheBytes: Long,
    val unusedPhotosCount: Int,
    val imageGalleryBytes: Long = 0L,
    val trashBytes: Long = 0L,
    val vaultBytes: Long = 0L,
    val qnnCacheBytes: Long = 0L,
    val tmpBytes: Long = 0L,
)

@Immutable
data class UsageStats(
    val totalChats: Int,
    val totalMessages: Int,
    val totalDocs: Int,
    val totalSkills: Int,
    val totalNotes: Int,
    val savedQuizzes: Int,
    val pendingMistakes: Int,
    val totalFavorites: Int,
)

@Immutable
data class AppSettings(
    val aboutUser: String = "",
    val briefReplies: Boolean = false,
    val autoFreeMemory: Boolean = true,
    val idleReleaseMinutes: Int = 5,
    val autoPowerSaver: Boolean = true,
    val themeMode: Int = 0,
    val fontScale: Float = 1f,
    val compactMode: Boolean = false,
    val largeButtons: Boolean = false,
    val accentIndex: Int = 0,
    val splitPaneMode: Int = 0,
    val backupFolderUri: String? = null,
    val lastBackupSignature: String? = null,
    val smartRouting: Boolean = true,
    val proContextTokens: Int = 16384,
    val fastContextTokens: Int = 4096,
    val proMinFreeRamMb: Int = 2200,
    val fastModelDisplayName: String = "",
    val proModelDisplayName: String = "",
    val thermalPauseTempC: Float = 41.0f,
    val ttsSpeed: Float = 1.0f,
    val ocrFullPdf: Boolean = false,
    val memoryFacts: List<String> = emptyList(),
)
