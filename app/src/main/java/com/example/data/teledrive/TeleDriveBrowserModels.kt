package com.example.data.teledrive

import java.util.Locale

enum class ExplorerSource(val label: String) {
    TELEDRIVE("TeleDrive"),
    APP_LOCAL("App local"),
}

enum class ExplorerSort(val label: String) {
    DATE_DESC("Recientes"),
    NAME_ASC("Nombre A–Z"),
    SIZE_DESC("Mayor tamaño"),
}

enum class ExplorerFileCategory(val label: String) {
    ALL("Todo"),
    PHOTO("Fotos"),
    VIDEO("Videos"),
    AUDIO("Audio"),
    DOCUMENT("Docs"),
    CODE("Código"),
    ARCHIVE("ZIP/RAR"),
    OTHER("Otros"),
    ;

    companion object {
        fun classify(fileName: String, mimeType: String): ExplorerFileCategory {
            val resolvedMime = TeleDriveMimeCatalog.resolveMime(fileName, mimeType)
            return when {
                TeleDriveMimeCatalog.isImage(fileName, resolvedMime) -> PHOTO
                TeleDriveMimeCatalog.isVideo(fileName, resolvedMime) -> VIDEO
                TeleDriveMimeCatalog.isAudio(fileName, resolvedMime) -> AUDIO
                TeleDriveMimeCatalog.isArchive(fileName, resolvedMime) -> ARCHIVE
                TeleDriveMimeCatalog.isDocument(fileName, resolvedMime) -> DOCUMENT
                TeleDriveMimeCatalog.isCodeOrText(fileName, resolvedMime) -> CODE
                else -> OTHER
            }
        }
    }
}

/** Unified file item displayed in the native Material 3 explorer for both TeleDrive and local app files. */
data class ExplorerFileItem(
    val id: String,
    val source: ExplorerSource,
    val chatId: Long = 0L,
    val messageId: Long = 0L,
    val fileId: Int = 0,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateMs: Long,
    val caption: String = "",
    val folderPath: String = "",
    val category: ExplorerFileCategory,
    val localPath: String = "",
    val isDownloaded: Boolean = false,
    val thumbnailFileId: Int = 0,
    val thumbnailLocalPath: String = "",
    val originLabel: String = "",
    val isDangerousExtension: Boolean = false,
)

/** Parses and strips `[TD:Carpeta/Subcarpeta]` tags written by TeleDrive uploads. */
object TeleDriveCaptionTags {
    private val folderTagRegex = Regex("^\\[TD:([^\\]]{1,240})]\\s*")

    fun parseFolderPath(caption: String): String {
        val match = folderTagRegex.find(caption.trim()) ?: return ""
        return TeleDrivePaths.normalizePath(match.groupValues[1])
    }

    fun stripTag(caption: String): String {
        return caption.trim().replaceFirst(folderTagRegex, "").trim()
    }
}

/**
 * Offline-first file matcher supporting name search and exact extension filtering.
 * Examples:
 * - `"factura"` -> matches name/caption/origin containing `factura`
 * - `".jpg"` or `"*.jpg"` -> matches strictly files ending in `.jpg`
 * - `".jpg .png"` -> matches files ending in `.jpg` OR `.png`
 * - `"respaldo .zip"` -> matches files containing `respaldo` AND ending in `.zip`
 * - `"exe"` -> matches files containing `exe` in name OR having extension `.exe`
 */
object TeleDriveSearchMatcher {
    val quickExtensions: List<String> = listOf(
        ".mp4", ".mp3", ".jpg", ".png", ".pdf", ".docx", ".txt", ".kt", ".zip", ".rar", ".7z", ".apk",
    )

    fun matches(item: ExplorerFileItem, rawQuery: String): Boolean {
        val trimmed = rawQuery.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return true

        val tokens = trimmed.split(Regex("[\\s,;]+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true

        val extTokens = mutableListOf<String>()
        val textTokens = mutableListOf<String>()
        for (token in tokens) {
            when {
                token.startsWith("*.") && token.length > 2 -> extTokens += token.removePrefix("*.")
                token.startsWith(".") && token.length > 1 -> extTokens += token.removePrefix(".")
                else -> textTokens += token
            }
        }

        val itemExt = item.fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)
        if (extTokens.isNotEmpty() && itemExt !in extTokens) {
            return false
        }

        if (textTokens.isEmpty()) return true
        val haystack = buildString {
            append(item.fileName.lowercase(Locale.ROOT)).append(' ')
            append(item.caption.lowercase(Locale.ROOT)).append(' ')
            append(item.originLabel.lowercase(Locale.ROOT)).append(' ')
            append(item.folderPath.lowercase(Locale.ROOT))
        }
        return textTokens.all { tok ->
            haystack.contains(tok) || itemExt == tok
        }
    }
}

