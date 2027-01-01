package com.example.data.teledrive

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.video.AdAndResourceBlocker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

data class StagedFileResult(
    val file: File,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val isDangerousExtension: Boolean,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoDurationSec: Int = 0,
)

/**
 * Safely stages content URIs into `cacheDir/teledrive_staging/` using 8 KB streaming buffers
 * (never loads whole files into RAM), computes SHA-256 in a single pass for upload deduplication,
 * sanitizes filenames against path traversal, rejects oversized files, and flags dangerous executables.
 */
object TeleDriveFileStager {

    const val MAX_UPLOAD_BYTES: Long = 2L * 1024L * 1024L * 1024L // Telegram standard 2 GB cap
    private const val STAGING_DIR_NAME = "teledrive_staging"
    private const val BUFFER_BYTES = 8 * 1024
    private const val DEFAULT_ORPHAN_MAX_AGE_MS = 6 * 60 * 60_000L

    private val invalidNameCharsRegex = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    suspend fun stageUri(
        context: Context,
        uri: Uri,
        maxBytes: Long = MAX_UPLOAD_BYTES,
    ): Result<StagedFileResult> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.applicationContext.contentResolver
            val (rawName, reportedSize) = queryDisplayNameAndSize(resolver, uri)
            if (reportedSize > maxBytes) {
                error("El archivo supera el límite seguro de ${TeleDriveValidators.formatBytes(maxBytes)}.")
            }

            val rawMime = resolver.getType(uri)?.trim().orEmpty()
            val cleanBaseName = sanitizeFileName(rawName)
            val cleanName = TeleDriveMimeCatalog.truncatePreservingExtension(
                TeleDriveMimeCatalog.ensureExtension(cleanBaseName, rawMime),
                maxLength = 120,
            )
            val mimeType = TeleDriveMimeCatalog.resolveMime(cleanName, rawMime)
            val stagingDir = File(context.applicationContext.cacheDir, STAGING_DIR_NAME).apply { mkdirs() }
            val jobDir = File(stagingDir, UUID.randomUUID().toString().take(8)).apply { mkdirs() }
            ensureInsideDir(stagingDir, jobDir)
            val targetFile = File(jobDir, cleanName)
            ensureInsideDir(jobDir, targetFile)

            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            try {
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(BUFFER_BYTES)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            totalBytes += read.toLong()
                            if (totalBytes > maxBytes) {
                                error("El archivo supera el límite seguro de ${TeleDriveValidators.formatBytes(maxBytes)}.")
                            }
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                } ?: error("No se pudo leer el archivo seleccionado.")
            } catch (t: Throwable) {
                targetFile.delete()
                if (jobDir.listFiles().isNullOrEmpty()) jobDir.delete()
                throw t
            }

            val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }
            val dangerous = AdAndResourceBlocker.isDangerousExtension("https://local.invalid/$cleanName")

            var vWidth = 0
            var vHeight = 0
            var vDurSec = 0
            if (TeleDriveMimeCatalog.isVideo(cleanName, mimeType)) {
                val retriever = MediaMetadataRetriever()
                runCatching {
                    retriever.setDataSource(targetFile.absolutePath)
                    val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    if (rotation == 90 || rotation == 270) {
                        vWidth = rawH
                        vHeight = rawW
                    } else {
                        vWidth = rawW
                        vHeight = rawH
                    }
                    val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    vDurSec = (durMs / 1000L).toInt().coerceAtLeast(0)
                }
                runCatching { retriever.release() }
            }

            StagedFileResult(
                file = targetFile,
                displayName = cleanName,
                mimeType = mimeType,
                sizeBytes = totalBytes,
                sha256 = sha256Hex,
                isDangerousExtension = dangerous,
                videoWidth = vWidth,
                videoHeight = vHeight,
                videoDurationSec = vDurSec,
            )
        }
    }

    /** Deletes a staged temporary file only if it strictly lives inside `cacheDir/teledrive_staging`. */
    fun deleteStagedFileSafely(context: Context, path: String): Boolean {
        if (path.isBlank()) return false
        val stagingDir = File(context.applicationContext.cacheDir, STAGING_DIR_NAME)
        val file = File(path)
        return runCatching {
            val baseCanonical = stagingDir.canonicalPath + File.separator
            val fileCanonical = file.canonicalPath
            if (fileCanonical.startsWith(baseCanonical) && file.exists()) {
                val ok = file.delete()
                val parent = file.parentFile
                if (parent != null && parent.canonicalPath.startsWith(baseCanonical) && parent.listFiles().isNullOrEmpty()) {
                    parent.delete()
                }
                ok
            } else {
                false
            }
        }.getOrDefault(false)
    }

    /** Removes stale temporary staged files older than [maxAgeMs] to prevent cache bloat. */
    fun cleanupOrphanStagingFiles(
        context: Context,
        maxAgeMs: Long = DEFAULT_ORPHAN_MAX_AGE_MS,
    ): Int {
        val stagingDir = File(context.applicationContext.cacheDir, STAGING_DIR_NAME)
        if (!stagingDir.exists()) return 0
        val cutoff = System.currentTimeMillis() - maxAgeMs
        var deleted = 0
        stagingDir.listFiles()?.forEach { entry ->
            if (entry.isFile && entry.lastModified() < cutoff && entry.delete()) {
                deleted++
            } else if (entry.isDirectory && entry.lastModified() < cutoff) {
                entry.listFiles()?.forEach { child ->
                    if (child.isFile && child.lastModified() < cutoff && child.delete()) deleted++
                }
                if (entry.listFiles().isNullOrEmpty()) entry.delete()
            }
        }
        return deleted
    }

    /** Pure-Kotlin filename sanitizer safe against traversal, null bytes, control chars, and long names (preserving extension). */
    fun sanitizeFileName(rawName: String?): String {
        val base = rawName.orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace("\u0000", "")
            .replace("..", "_")
            .replace(invalidNameCharsRegex, "_")
            .trim()
            .trim('.')
        val truncated = TeleDriveMimeCatalog.truncatePreservingExtension(base, maxLength = 120)
        return truncated.ifEmpty { "archivo_${System.currentTimeMillis()}" }
    }

    fun isDangerousFileName(name: String): Boolean {
        val clean = sanitizeFileName(name).lowercase(Locale.US)
        return AdAndResourceBlocker.isDangerousExtension("https://local.invalid/$clean")
    }

    private fun ensureInsideDir(dir: File, child: File) {
        val dirCanonical = dir.canonicalPath + File.separator
        val childCanonical = child.canonicalPath
        require(childCanonical.startsWith(dirCanonical)) {
            "Ruta temporal bloqueada por seguridad."
        }
    }

    private fun queryDisplayNameAndSize(
        resolver: android.content.ContentResolver,
        uri: Uri,
    ): Pair<String, Long> {
        var name = "archivo"
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                    }
                }
        }
        return name to size
    }
}
