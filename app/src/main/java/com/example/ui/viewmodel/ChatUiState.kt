package com.example.ui.viewmodel

import android.net.Uri
import com.example.data.ai.DeviceMemoryInfo
import com.example.data.docs.ImportedMarkdown
import com.example.data.image.ImageStudioState
import com.example.data.model.Agent
import com.example.data.model.AppSettings
import com.example.data.model.ArchivedChat
import com.example.data.model.ChatMessage
import com.example.data.model.ConceptMapData
import com.example.data.model.ContactItem
import com.example.data.model.DocumentInfo
import com.example.data.model.FavoriteItem
import com.example.data.model.GlobalSearchResult
import com.example.data.model.Group
import com.example.data.model.ModelMode
import com.example.data.model.ModelSlot
import com.example.data.model.PendingSessionInfo
import com.example.data.model.QuickTemplate
import com.example.data.model.QuizQuestion
import com.example.data.model.SavedQuiz
import com.example.data.model.Skill
import com.example.data.model.StorageStats
import com.example.data.model.StoryEntry
import com.example.data.model.TaskEntry
import com.example.data.model.UsageStats
import com.example.data.model.SpaceItemType
import com.example.data.model.SpaceSource
import java.io.File

enum class MainTab { CHATS, GROUPS, TOOLS, LIBRARY, PROFILE }

sealed interface ToolOverlay {
    data class Busy(
        val title: String,
        val message: String,
        val cancellable: Boolean = true,
        val progress: Float? = null,
    ) : ToolOverlay
    data class TextViewer(val title: String, val content: String, val saveableAsNote: Boolean = true) : ToolOverlay
    data class DocumentViewer(val doc: DocumentInfo) : ToolOverlay
    data class ConceptMapViewer(val map: ConceptMapData) : ToolOverlay
    data class ProcedureStepper(val title: String, val steps: List<String>, val index: Int = 0) : ToolOverlay
    data class QuizRun(
        val questions: List<QuizQuestion>,
        val index: Int,
        val score: Int,
        val saveable: Boolean,
        val isRushHour: Boolean,
        val optionOrder: List<Int>,
        val reviewSelectedOption: Int? = null, // null = answering, -1 = timeout, >=0 = answered
        val elapsedMs: Long = 0L,
        val whyExplanation: String? = null,
    ) : ToolOverlay
    data class QuizResult(
        val score: Int,
        val total: Int,
        val saveable: Boolean,
        val questions: List<QuizQuestion>,
        val elapsedSec: Long?,
    ) : ToolOverlay
    data class SavedQuizzesList(val quizzes: List<SavedQuiz>) : ToolOverlay
    data class FlashcardsRun(val queue: List<QuizQuestion>, val revealed: Boolean = false) : ToolOverlay
    data class TrainerRun(
        val material: String,
        val completed: List<String>,
        val scenario: String,
        val lastAnswer: String = "",
        val feedback: String? = null,
    ) : ToolOverlay
    data class StoriesList(val stories: List<StoryEntry>) : ToolOverlay
    data class StoryPlay(val story: StoryEntry) : ToolOverlay
    data class NotesList(val notes: List<String>, val activeTag: String = "") : ToolOverlay
    data class FavoritesList(val favorites: List<FavoriteItem>, val query: String = "") : ToolOverlay
    data class ArchivedList(val isGroup: Boolean, val items: List<ArchivedChat>) : ToolOverlay
    data class TasksList(val tasks: List<TaskEntry>) : ToolOverlay

    /**
     * Resultado de una consulta sobre un documento.
     *
     * Antes guardábamos `docText: String` con el texto COMPLETO del documento
     * (1-5 MB para libros). Mientras el overlay estaba abierto, ese texto se
     * retenía en RAM. Ahora solo guardamos `docPath`, la ruta absoluta del
     * archivo (~100 bytes), y el texto se lee on-demand cuando hace falta
     * (al pulsar "Preguntar" en el follow-up).
     */
    data class DocQAResult(
        val docName: String,
        val docPath: String,
        val question: String,
        val answer: String,
        val sourceExcerpts: String,
    ) : ToolOverlay
    data class PromptStudio(val positive: String = "", val negative: String = defaultNegativePrompt) : ToolOverlay
    data object ImageStudio : ToolOverlay
    data object VideoStudio : ToolOverlay
    data object SafeSearch : ToolOverlay
    data object TeleDrive : ToolOverlay
    data object FileManager : ToolOverlay
    data object NeriPlayer : ToolOverlay
    data object MediaGallery : ToolOverlay
    data object CloudAiVault : ToolOverlay
    data class UnifiedSpace(
        val source: SpaceSource = SpaceSource.LOCAL,
        val filter: SpaceItemType = SpaceItemType.TODO,
    ) : ToolOverlay
    data class LocalFileChat(
        val fileName: String? = null,
        val content: String? = null,
        val sourcePath: String? = null,
        val autoSend: Boolean = true,
    ) : ToolOverlay
    data class ModelStatus(val info: DeviceMemoryInfo, val speedResult: String? = null) : ToolOverlay
    data class StorageCleaner(val stats: StorageStats) : ToolOverlay
    data class SharedTextAction(val text: String) : ToolOverlay
    data class SourcePicker(val title: String, val purpose: SourcePurpose) : ToolOverlay
    data class DocPicker(val title: String, val purpose: DocPurpose) : ToolOverlay
}

enum class SourcePurpose { QUIZ, DOC_QA, MIND_MAP }
enum class DocPurpose { TRAINER, RUSH_HOUR, SUMMARY, COMPARE_FIRST, COMPARE_SECOND, PROCEDURE }

private const val defaultNegativePrompt =
    "text, watermark, lowres, blurry, bad anatomy, bad hands, extra fingers, deformed"

sealed interface UiEvent {
    data class Toast(val message: String) : UiEvent
    data class OpenLocalDream(val packageName: String = "io.github.xororz.localdream") : UiEvent
    data class ShareText(val text: String) : UiEvent
    data class ShareImage(val file: File, val text: String = "") : UiEvent
    data class NotifyFinished(val contactName: String, val success: Boolean, val stopped: Boolean) : UiEvent
    data object RequestVoiceInput : UiEvent
}

data class PendingPhotoSend(val contact: ContactItem, val file: File)
data class PendingPdfImport(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val totalPages: Int = 1,
)
data class PendingExport(val baseName: String, val content: String, val imageBaseDir: File? = null)

data class MainUiState(
    val activeTab: MainTab = MainTab.CHATS,
    val settings: AppSettings = AppSettings(),
    val contacts: List<ContactItem> = emptyList(),
    val agents: List<Agent> = emptyList(),
    val customCatalogAgents: List<Agent> = emptyList(),
    val groups: List<Group> = emptyList(),
    val skills: List<Skill> = emptyList(),
    val documents: List<DocumentInfo> = emptyList(),
    val tasks: List<TaskEntry> = emptyList(),
    val templates: List<QuickTemplate> = emptyList(),
    val archivedChats: List<ArchivedChat> = emptyList(),
    val favoritesCount: Int = 0,
    val mistakesCount: Int = 0,
    val pendingSessions: List<PendingSessionInfo> = emptyList(),
    val backupLogs: List<String> = emptyList(),
    val usageStats: UsageStats = UsageStats(0, 0, 0, 0, 0, 0, 0, 0),
    val modelStatusText: String = "Toca Tú → Modelos para elegir un archivo .litertlm",
    val isModelPresent: Boolean = false,
    val isFastModelPresent: Boolean = false,
    val isProModelPresent: Boolean = false,
    val isModelLoaded: Boolean = false,
    val loadedSlot: ModelSlot? = null,
    val modelSizeMb: Long = 0L,
    val fastModelSizeMb: Long = 0L,
    val proModelSizeMb: Long = 0L,
    val lastRoutingReason: String = "",
    val openChatModelMode: ModelMode = ModelMode.AUTO,
    val homeSearchQuery: String = "",
    val activeTagFilter: String = "",
    val globalSearchResults: List<GlobalSearchResult> = emptyList(),
    // Chat screen
    val openContact: ContactItem? = null,
    val messages: List<ChatMessage> = emptyList(),
    val draftText: String = "",
    val quotedMessage: String = "",
    val streamingContactPath: String? = null,
    val streamingAuthor: String = "IA",
    val lastDurationSec: Long = 0L,
    val isBusy: Boolean = false,
    val groupStepProgress: Pair<Int, Int>? = null, // current to total
    // In-chat search & multi-select
    val isSearchingChat: Boolean = false,
    val chatSearchQuery: String = "",
    val chatSearchActiveIdx: Int = 0,
    val selectedMessageIds: Set<String> = emptySet(),
    val initialJumpFromGlobal: Pair<String, Int>? = null,
    val pinnedChatNote: String = "",
    val generationMetrics: List<com.example.data.model.GenerationMetric> = emptyList(),
    // Overlays & modals
    val toolOverlay: ToolOverlay? = null,
    val pendingMarkdownImport: ImportedMarkdown? = null,
    val pendingPdfImport: PendingPdfImport? = null,
    val pendingPhotoSend: PendingPhotoSend? = null,
    val pendingReminder: Pair<ContactItem, String>? = null,
    val pendingCompareDocA: DocumentInfo? = null,
    val pendingExportContent: PendingExport? = null,
    val handsFreeContactPath: String? = null,
    val deviceMemoryInfo: DeviceMemoryInfo? = null,
    val imageStudio: ImageStudioState = ImageStudioState(),
    val imageEngineLogs: List<String> = emptyList(),
    val imageEnginePort: Int = 8082,
    val imageEngineQnnBytes: Long = 0L,
)