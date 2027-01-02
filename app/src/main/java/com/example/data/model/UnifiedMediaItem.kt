package com.example.data.model

import androidx.compose.runtime.Immutable
import java.io.File

/** Origen del ítem en el módulo unificado «Espacio». */
enum class SpaceSource {
    LOCAL,
    TELEDRIVE,
}

/** Filtro de tipo de contenido en Espacio. */
enum class SpaceItemType {
    TODO,
    FOTOS,
    MUSICA,
    VIDEO,
    DOCS,
    CARPETAS,
}

/**
 * Modelo unificado de archivo/media para la vista Espacio
 * (Local + TeleDrive + Docs).
 */
@Immutable
data class UnifiedMediaItem(
    val id: String,
    val name: String,
    val path: String,
    val source: SpaceSource,
    val type: SpaceItemType,
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L,
    val mimeType: String = "",
    val localFile: File? = null,
    val teleDriveRemoteId: String? = null,
    val thumbnailPath: String? = null,
    val isFolder: Boolean = false,
) {
    val isAudio: Boolean get() = type == SpaceItemType.MUSICA
    val isVideo: Boolean get() = type == SpaceItemType.VIDEO
    val isImage: Boolean get() = type == SpaceItemType.FOTOS
    val isDocument: Boolean get() = type == SpaceItemType.DOCS
}
