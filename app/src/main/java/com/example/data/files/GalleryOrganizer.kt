package com.example.data.files

import android.content.Context
import com.example.data.teledrive.TeleDriveFileStager
import java.io.File

/** Renombra o mueve a un álbum. Los archivos que usa el chat o TDLib se copian, no se mueven. */
object GalleryOrganizer {
    fun organize(context: Context, path: String, newName: String, album: String): Result<Unit> = runCatching {
        val source = File(path)
        val albums = File(context.filesDir, "albums")
        val exports = File(context.filesDir, "teledrive_exports")
        val movable = listOf(albums, exports).any { source.canonicalPath.startsWith(it.canonicalPath + File.separator) }
        val dir = when {
            album.isNotBlank() -> File(albums, TeleDriveFileStager.sanitizeFileName(album))
            movable -> source.parentFile!!
            else -> File(albums, "Copias")
        }
        dir.mkdirs()
        var name = TeleDriveFileStager.sanitizeFileName(newName.trim())
        val extension = source.extension
        if (extension.isNotEmpty() && !name.endsWith(".$extension", ignoreCase = true)) name += ".$extension"
        val target = File(dir, name)
        require(!target.exists()) { "Ya existe un archivo con ese nombre." }
        if (movable) require(source.renameTo(target)) { "No se pudo mover." } else source.copyTo(target)
        Unit
    }
}
