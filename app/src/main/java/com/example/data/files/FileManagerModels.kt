package com.example.data.files

import android.net.Uri

enum class FileSection(val label: String) {
    APP_STORAGE("Memoria de la app"),
    TELEDRIVE_CLOUD("TeleDrive (Nube)"),
    RECENT("Recientes"),
    IMAGES("Imágenes"),
    VIDEOS("Videos"),
    AUDIO("Música"),
    DOCUMENTS("Documentos"),
    ARCHIVES("Comprimidos"),
    DOWNLOADS("Descargas"),
    BOOKMARKS("Favoritos"),
    TRASH("Papelera"),
    EXTERNAL_SAF("Almacenamiento externo"),
}

enum class FmSortField(val label: String) {
    NAME("Nombre"),
    DATE("Fecha"),
    SIZE("Tamaño"),
    TYPE("Tipo"),
}

enum class FmClipboardMode { COPY, CUT }

data class ManagedEntry(
    val id: String,
    val name: String,
    val path: String,
    val parentPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val dateMs: Long = 0L,
    val mimeType: String = if (isDirectory) "resource/folder" else "application/octet-stream",
    val isHidden: Boolean = name.startsWith("."),
    val isEncrypted: Boolean = name.endsWith(".tdenc", ignoreCase = true),
    val isCloud: Boolean = false,
    val isDownloaded: Boolean = !isCloud,
    val chatId: Long = 0L,
    val messageId: Long = 0L,
    val fileId: Int = 0,
    val thumbnailPath: String = "",
    val childCount: Int = 0,
    val safUri: Uri? = null,
    val originLabel: String = "",
    val readOnly: Boolean = false,
)

data class FmClipboard(
    val mode: FmClipboardMode,
    val entries: List<ManagedEntry>,
)

data class FmBookmark(
    val label: String,
    val path: String,
    val isSaf: Boolean = false,
    val isCloud: Boolean = false,
    val chatId: Long = 0L,
)

data class FmSafMount(
    val uriString: String,
    val displayName: String,
)

data class FmStorageSummary(
    val freeBytes: Long,
    val totalBytes: Long,
    val appUsedBytes: Long,
)
