package com.example.data.model

import androidx.compose.runtime.Immutable
import java.io.File
import java.text.Normalizer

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

object TextProcessing {
    val commonSpanishStopWords = setOf(
        "para", "como", "este", "esta", "pero", "porque", "sobre", "cuando", "donde", "tiene",
        "puedo", "puede", "hola", "gracias", "base", "quiero", "dime", "cual", "entre", "desde",
        "todo", "documento", "hacer", "favor", "unos", "unas", "esto", "esos", "esas", "algo",
    )

    // Regex precompiladas: antes se compilaban en cada llamada → GC + CPU
    private val RX_DIACRITICS = Regex("\\p{Mn}+")
    private val RX_WHITESPACE = Regex("\\s+")
    private val RX_NON_ALNUM = Regex("[^a-z0-9]+")
    private val RX_TOKEN = Regex("[A-Za-z]+|[0-9]|[^\\sA-Za-z0-9]")
    private val RX_HASHTAG = Regex("#[\\p{L}\\p{N}_]+")
    private val RX_CODE_FENCE = Regex("```[^\\n]*\\n([\\s\\S]*?)```")
    private val RX_CODE_BLOCK = Regex("```[\\s\\S]*?```")
    private val RX_MD_IMAGE = Regex("!\\[([^]]*)]\\([^)]+\\)")
    private val RX_MD_MARKS = Regex("[*#`>]")

    fun stripAccents(input: CharSequence): String =
        Normalizer.normalize(input, Normalizer.Form.NFD).replace(RX_DIACRITICS, "")

    fun normalizeForSearch(input: CharSequence): String =
        stripAccents(input).lowercase().replace(RX_WHITESPACE, " ")

    fun extractKeywords(text: String): Set<String> {
        val stripped = stripAccents(text.lowercase())
        val out = HashSet<String>(8)
        for (word in stripped.split(RX_NON_ALNUM)) {
            if (word.length <= 3) continue
            val noS = if (word.endsWith('s')) word.substring(0, word.length - 1) else word
            val norm = if (noS.length > 4 && noS.endsWith('e')) noS.substring(0, noS.length - 1) else noS
            out.add(norm)
        }
        return out
    }

    /**
     * OPTIMIZADO: sin Regex. Estimación equivalente a la anterior:
     * cada token (letras / dígito / signo) cuenta 1 + (len-1)/7.
     */
    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        var total = 0
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                i++; continue
            }
            if ((c in 'A'..'Z') || (c in 'a'..'z')) {
                var len = 1
                i++
                while (i < n) {
                    val d = text[i]
                    if ((d in 'A'..'Z') || (d in 'a'..'z')) { len++; i++ } else break
                }
                total += 1 + (len - 1) / 7
            } else if (c in '0'..'9') {
                i++
                total += 1
            } else {
                i++
                total += 1
            }
        }
        return total
    }

    /**
     * OPTIMIZADO: sin joinToString() en el while → O(n), no O(n²).
     */
    fun trimPromptTokens(prompt: String, maxTokens: Int = 70): String {
        if (prompt.isBlank()) return ""
        val parts = ArrayList<String>(8)
        val seen = HashSet<String>(8)
        var start = 0
        val n = prompt.length
        while (start <= n) {
            val end = prompt.indexOf(',', start).let { if (it < 0) n else it }
            var s = start
            while (s < end && prompt[s].isWhitespace()) s++
            var e = end
            while (e > s && prompt[e - 1].isWhitespace()) e--
            if (e > s) {
                val part = prompt.substring(s, e)
                if (seen.add(part)) parts.add(part)
            }
            if (end >= n) break
            start = end + 1
        }
        if (parts.isEmpty()) return ""

        // Estima tokens incrementalmente y corta desde el final si excede
        var total = 0
        var cut = parts.size
        for (i in parts.indices) {
            val t = estimateTokens(parts[i])
            val sep = if (i > 0) 1 else 0
            if (total + sep + t > maxTokens) { cut = i; break }
            total += sep + t
        }
        if (cut <= 1) cut = maxOf(1, minOf(cut, parts.size))

        val sb = StringBuilder(parts.size * 16)
        for (i in 0 until cut) {
            if (i > 0) sb.append(", ")
            sb.append(parts[i])
        }
        return sb.toString()
    }

    fun extractTags(texts: List<String>): List<String> {
        if (texts.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>(8)
        for (text in texts) {
            for (m in RX_HASHTAG.findAll(text)) out.add(m.value.lowercase())
        }
        return out.toList()
    }

    fun extractCodeBlocks(markdown: String): String {
        if (markdown.indexOf("```") < 0) return ""
        val sb = StringBuilder()
        for (m in RX_CODE_FENCE.findAll(markdown)) {
            if (sb.isNotEmpty()) sb.append("\n\n")
            sb.append(m.groupValues[1])
        }
        return sb.toString().trimEnd()
    }

    fun stripMarkdownForSpeech(markdown: String): String {
        val upTo = markdown.indexOf("📄").let { if (it < 0) markdown else markdown.substring(0, it) }
        var s = upTo.replace(RX_CODE_BLOCK, " bloque de código ")
        s = s.replace(RX_MD_IMAGE, " ")
        s = s.replace(RX_MD_MARKS, "")
        return s.trim()
    }
}