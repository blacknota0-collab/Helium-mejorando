package com.example.data.teledrive

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.FileUtils
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.data.security.AppSecurityGuard
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

/**
 * Reflection extractor for TDLib `Messages` objects returned by `GetChatHistory` / `SearchChatMessages`.
 * Keeps `TdLibClientManager` modular and avoids compile-time dependency on `tdlib.aar`.
 */
internal object TdLibMessageExtractor {

    /** Returns parsed media/file items plus the oldest `messageId` (for pagination). */
    fun extractFiles(chatId: Long, messagesObj: Any): Pair<List<ExplorerFileItem>, Long> {
        val messagesArray = getField(messagesObj, "messages") as? Array<*> ?: return emptyList<ExplorerFileItem>() to 0L
        val items = mutableListOf<ExplorerFileItem>()
        var oldestMessageId = 0L

        for (rawMsg in messagesArray) {
            val msg = rawMsg ?: continue
            val msgId = (getField(msg, "id") as? Long) ?: continue
            if (oldestMessageId == 0L || msgId < oldestMessageId) oldestMessageId = msgId

            val dateSec = (getField(msg, "date") as? Int)?.toLong() ?: 0L
            val content = getField(msg, "content") ?: continue
            val parsed = extractFromContent(chatId, msgId, dateSec * 1000L, content) ?: continue
            items += parsed
        }
        return items to oldestMessageId
    }

    private fun extractFromContent(
        chatId: Long,
        msgId: Long,
        dateMs: Long,
        content: Any,
    ): ExplorerFileItem? {
        return when (content.javaClass.name) {
            "org.drinkless.tdlib.TdApi\$MessageDocument" -> {
                val doc = getField(content, "document") ?: return null
                val fileObj = getField(doc, "document") ?: return null
                val fileName = (getField(doc, "fileName") as? String)?.trim().orEmpty().ifEmpty { "archivo_$msgId" }
                val mime = (getField(doc, "mimeType") as? String)?.trim().orEmpty().ifEmpty { guessMime(fileName) }
                val caption = extractCaption(content)
                val thumb = getField(doc, "thumbnail")?.let { getField(it, "file") }
                buildItem(chatId, msgId, dateMs, fileObj, fileName, mime, caption, thumb)
            }
            "org.drinkless.tdlib.TdApi\$MessageVideo" -> {
                val vid = getField(content, "video") ?: return null
                val fileObj = getField(vid, "video") ?: return null
                val fileName = (getField(vid, "fileName") as? String)?.trim().orEmpty().ifEmpty { "video_$msgId.mp4" }
                val mime = (getField(vid, "mimeType") as? String)?.trim().orEmpty().ifEmpty { "video/mp4" }
                val caption = extractCaption(content)
                val thumb = getField(vid, "thumbnail")?.let { getField(it, "file") }
                buildItem(chatId, msgId, dateMs, fileObj, fileName, mime, caption, thumb)
            }
            "org.drinkless.tdlib.TdApi\$MessageAudio" -> {
                val audio = getField(content, "audio") ?: return null
                val fileObj = getField(audio, "audio") ?: return null
                val rawName = (getField(audio, "fileName") as? String)?.trim().orEmpty()
                val title = (getField(audio, "title") as? String)?.trim().orEmpty()
                val fileName = rawName.ifEmpty { if (title.isNotEmpty()) "$title.mp3" else "audio_$msgId.mp3" }
                val mime = (getField(audio, "mimeType") as? String)?.trim().orEmpty().ifEmpty { "audio/mpeg" }
                val caption = extractCaption(content)
                val thumb = getField(audio, "albumCoverThumbnail")?.let { getField(it, "file") }
                buildItem(chatId, msgId, dateMs, fileObj, fileName, mime, caption, thumb)
            }
            "org.drinkless.tdlib.TdApi\$MessageAnimation" -> {
                val anim = getField(content, "animation") ?: return null
                val fileObj = getField(anim, "animation") ?: return null
                val fileName = (getField(anim, "fileName") as? String)?.trim().orEmpty().ifEmpty { "anim_$msgId.mp4" }
                val mime = (getField(anim, "mimeType") as? String)?.trim().orEmpty().ifEmpty { "video/mp4" }
                val caption = extractCaption(content)
                val thumb = getField(anim, "thumbnail")?.let { getField(it, "file") }
                buildItem(chatId, msgId, dateMs, fileObj, fileName, mime, caption, thumb)
            }
            "org.drinkless.tdlib.TdApi\$MessageVoiceNote" -> {
                val voice = getField(content, "voiceNote") ?: return null
                val fileObj = getField(voice, "voice") ?: return null
                val mime = (getField(voice, "mimeType") as? String)?.trim().orEmpty().ifEmpty { "audio/ogg" }
                val caption = extractCaption(content)
                buildItem(chatId, msgId, dateMs, fileObj, "nota_voz_$msgId.ogg", mime, caption, null)
            }
            "org.drinkless.tdlib.TdApi\$MessagePhoto" -> {
                val photo = getField(content, "photo") ?: return null
                val sizes = getField(photo, "sizes") as? Array<*> ?: return null
                if (sizes.isEmpty()) return null
                val bestSize = sizes.filterNotNull().maxByOrNull { s ->
                    ((getField(s, "width") as? Int) ?: 0) * ((getField(s, "height") as? Int) ?: 0)
                } ?: return null
                val thumbSize = sizes.filterNotNull().minByOrNull { s ->
                    ((getField(s, "width") as? Int) ?: Int.MAX_VALUE)
                }
                val fileObj = getField(bestSize, "photo") ?: return null
                val thumbObj = thumbSize?.let { getField(it, "photo") }
                val caption = extractCaption(content)
                buildItem(chatId, msgId, dateMs, fileObj, "foto_$msgId.jpg", "image/jpeg", caption, thumbObj)
            }
            else -> null
        }
    }

    private fun buildItem(
        chatId: Long,
        msgId: Long,
        dateMs: Long,
        fileObj: Any,
        fileName: String,
        mime: String,
        caption: String,
        thumbFileObj: Any?,
    ): ExplorerFileItem {
        val fileId = (getField(fileObj, "id") as? Int) ?: 0
        val size = ((getField(fileObj, "size") as? Long) ?: 0L)
            .takeIf { it > 0L } ?: ((getField(fileObj, "expectedSize") as? Long) ?: 0L)
        val local = getField(fileObj, "local")
        val localPath = (local?.let { getField(it, "path") } as? String).orEmpty()
        val isDownloaded = ((local?.let { getField(it, "isDownloadingCompleted") } as? Boolean) == true) &&
            localPath.isNotBlank() && File(localPath).exists()

        val thumbId = (thumbFileObj?.let { getField(it, "id") } as? Int) ?: 0
        val thumbLocal = thumbFileObj?.let { getField(it, "local") }
        val thumbPath = (thumbLocal?.let { getField(it, "path") } as? String).orEmpty()
            .takeIf { it.isNotBlank() && File(it).exists() }.orEmpty()

        val folderPath = TeleDriveCaptionTags.parseFolderPath(caption)
        val cleanName = TeleDriveFileStager.sanitizeFileName(fileName)
        return ExplorerFileItem(
            id = "td_${chatId}_$msgId",
            source = ExplorerSource.TELEDRIVE,
            chatId = chatId,
            messageId = msgId,
            fileId = fileId,
            fileName = cleanName,
            mimeType = mime,
            sizeBytes = size,
            dateMs = dateMs,
            caption = TeleDriveCaptionTags.stripTag(caption),
            folderPath = folderPath,
            category = ExplorerFileCategory.classify(cleanName, mime),
            localPath = if (isDownloaded) localPath else "",
            isDownloaded = isDownloaded,
            thumbnailFileId = thumbId,
            thumbnailLocalPath = thumbPath,
            originLabel = "TeleDrive",
            isDangerousExtension = AppSecurityGuard.isDangerousMimeOrExtension(cleanName, mime),
        )
    }

    private fun extractCaption(content: Any): String {
        val ft = getField(content, "caption") ?: return ""
        return (getField(ft, "text") as? String).orEmpty()
    }

    private fun getField(obj: Any, name: String): Any? {
        return runCatching { obj.javaClass.getField(name).get(obj) }.getOrNull()
    }

    internal fun guessMime(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isEmpty()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "rar" -> "application/vnd.rar"
            "7z" -> "application/x-7z-compressed"
            "webp" -> "image/webp"
            "md" -> "text/markdown"
            else -> "application/octet-stream"
        }
    }
}

/**
 * Scans strictly app-owned media & document folders (zero broad storage permissions).
 * Never surfaces vault files, encryption keys, or raw TDLib SQLite databases.
 */
object LocalAppFilesScanner {
    fun scan(context: Context): List<ExplorerFileItem> {
        val appCtx = context.applicationContext
        val roots = listOf(
            File(appCtx.filesDir, "generated_images") to "Imágenes IA",
            File(appCtx.filesDir, "fotos") to "Fotos del chat",
            File(appCtx.filesDir, "docs") to "Documentos del chat",
            File(appCtx.filesDir, "teledrive_exports") to "Descargas TeleDrive",
            File(appCtx.filesDir, "teledrive_tdlib/documents") to "Caché TD · Docs",
            File(appCtx.filesDir, "teledrive_tdlib/videos") to "Caché TD · Videos",
            File(appCtx.filesDir, "teledrive_tdlib/photos") to "Caché TD · Fotos",
            File(appCtx.filesDir, "teledrive_tdlib/music") to "Caché TD · Audio",
            File(appCtx.filesDir, "teledrive_tdlib/animations") to "Caché TD · Animaciones",
        )

        val result = mutableListOf<ExplorerFileItem>()
        val albums = File(appCtx.filesDir, "albums").listFiles()?.filter { it.isDirectory }
            ?.map { it to "Álbum · ${it.name}" }.orEmpty()
        for ((dir, label) in roots + albums) {
            if (!dir.exists() || !dir.isDirectory) continue
            dir.listFiles()?.forEach { file ->
                if (!file.isFile || file.length() <= 0L) return@forEach
                if (!AppSecurityGuard.isStrictChild(dir, file)) return@forEach
                if (AppSecurityGuard.isSensitiveInternalFile(file.name)) return@forEach
                val mime = TdLibMessageExtractor.guessMime(file.name)
                result += ExplorerFileItem(
                    id = "local_${file.absolutePath.hashCode()}",
                    source = ExplorerSource.APP_LOCAL,
                    fileName = file.name,
                    mimeType = mime,
                    sizeBytes = file.length(),
                    dateMs = file.lastModified(),
                    category = ExplorerFileCategory.classify(file.name, mime),
                    localPath = file.absolutePath,
                    isDownloaded = true,
                    thumbnailLocalPath = if (mime.startsWith("image/")) file.absolutePath else "",
                    originLabel = label,
                    isDangerousExtension = AppSecurityGuard.isDangerousMimeOrExtension(file.name, mime),
                )
            }
        }
        return result.sortedByDescending { it.dateMs }.distinctBy { it.fileName to it.sizeBytes }
    }
}

/**
 * Safely opens or shares local files via `FileProvider`.
 * Copies TDLib cache files into `filesDir/teledrive_exports/` first so raw DB folders are never exposed.
 */
object TeleDriveFileOpener {
    private const val EXPORTS_DIR = "teledrive_exports"

    fun ensureShareableFile(context: Context, item: ExplorerFileItem): Result<File> = runCatching {
        val src = File(item.localPath)
        require(src.exists() && src.isFile) { "Primero descarga el archivo al dispositivo." }

        val appCtx = context.applicationContext
        val safePrefixes = listOf(
            File(appCtx.filesDir, "generated_images").canonicalPath,
            File(appCtx.filesDir, "docs").canonicalPath,
            File(appCtx.filesDir, "fotos").canonicalPath,
            File(appCtx.filesDir, EXPORTS_DIR).canonicalPath,
            File(appCtx.cacheDir, "teledrive_staging").canonicalPath,
        )
        val srcCanonical = src.canonicalPath
        if (safePrefixes.any { srcCanonical.startsWith(it + File.separator) }) {
            return@runCatching src
        }

        val exportDir = File(appCtx.filesDir, EXPORTS_DIR).apply { mkdirs() }
        val cleanName = TeleDriveFileStager.sanitizeFileName(item.fileName)
        val dest = File(exportDir, cleanName)
        require(AppSecurityGuard.isStrictChild(exportDir, dest)) {
            "Ruta de exportación bloqueada por seguridad."
        }
        // Kernel-level zero-heap copy on Android 10+ (API 29+)
        FileInputStream(src).use { input ->
            FileOutputStream(dest).use { output ->
                FileUtils.copy(input, output)
                output.flush()
            }
        }
        dest
    }

    fun openExternal(context: Context, item: ExplorerFileItem): Result<Unit> = runCatching {
        if (item.isDangerousExtension || AppSecurityGuard.isDangerousMimeOrExtension(item.fileName, item.mimeType)) {
            error("Por seguridad, no se abren ejecutables ni scripts directamente. Usa «Compartir» si confías en el archivo.")
        }
        val file = ensureShareableFile(context, item).getOrThrow()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, item.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Abrir con…").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            error("No hay ninguna aplicación instalada para abrir este tipo de archivo.")
        }
    }

    fun share(context: Context, item: ExplorerFileItem): Result<Unit> = runCatching {
        val file = ensureShareableFile(context, item).getOrThrow()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, item.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartir archivo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
