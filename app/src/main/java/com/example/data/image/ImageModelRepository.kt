package com.example.data.image

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.icu.text.Collator
import android.os.Environment
import android.os.FileUtils
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.Os
import com.example.data.util.AppUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

class ImageModelRepository(private val context: Context) {

    val modelsRootDir: File by lazy { File(context.filesDir, "image_models").apply { mkdirs() } }
    val galleryDir: File by lazy { File(context.filesDir, "generated_images").apply { mkdirs() } }
    private val indexFile: File by lazy { File(galleryDir, "index.json") }

    private companion object {
        const val COPY_BUFFER = 64 * 1024
        const val MAX_MODEL_ZIP_ENTRIES = 500
        const val MAX_MODEL_ZIP_BYTES = 12L * 1024L * 1024L * 1024L
        val RX_SANITIZE_SLUG = Regex("[^a-z0-9_\\-]+")
        val RX_QNN_SUFFIX = Regex("_qnn\\d+\\.\\d+_8gen\\d+", RegexOption.IGNORE_CASE)
        val RX_GEN_SUFFIX = Regex("_8gen\\d+", RegexOption.IGNORE_CASE)
        val RX_SEPARATORS = Regex("[_\\-]+")
    }

    private fun writeAtomically(file: File, content: String) =
        com.example.data.util.AppUtils.writeAtomically(file, content)

    private fun queryDisplayName(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull().orEmpty()

    private fun sanitizeSlug(raw: String): String {
        val base = raw.removeSuffix(".zip")
            .lowercase()
            .replace(RX_SANITIZE_SLUG, "_")
            .trim('_', '-')
            .take(48)
        return base.ifBlank { "modelo_${System.currentTimeMillis() / 1000}" }
    }

    private fun prettifyName(raw: String): String =
        raw.removeSuffix(".zip")
            .replace(RX_QNN_SUFFIX, "")
            .replace(RX_GEN_SUFFIX, "")
            .replace(RX_SEPARATORS, " ")
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            .ifBlank { "Modelo SD" }

    fun listModels(): List<LocalImageModel> {
        val dirs = modelsRootDir.listFiles().orEmpty().filter { it.isDirectory }
        val collator = runCatching {
            Collator.getInstance().apply { strength = Collator.SECONDARY }
        }.getOrNull()
        return dirs.mapNotNull { dir -> inspectModelDir(dir) }
            .sortedWith { a, b ->
                collator?.compare(a.name, b.name) ?: a.name.compareTo(b.name, ignoreCase = true)
            }
    }

    private fun inspectModelDir(dir: File): LocalImageModel? {
        val files = dir.listFiles().orEmpty().filter { it.isFile }
        if (files.isEmpty()) return null
        val names = files.map { it.name.lowercase() }.toSet()
        val hasUnetBin = names.any { it.contains("unet") && it.endsWith(".bin") }
        val hasUnetMnn = names.any { it.contains("unet") && it.endsWith(".mnn") }
        val hasAnyBinOrMnn = names.any { it.endsWith(".bin") || it.endsWith(".mnn") }
        if (!hasAnyBinOrMnn) return null

        val backend = if (hasUnetBin || (!hasUnetMnn && names.any { it.endsWith(".bin") })) {
            ImageBackendType.SD15_NPU
        } else {
            ImageBackendType.SD15_CPU
        }
        val hasImg2Img = names.any { it.contains("vae_encoder") }
        val patches = files
            .filter { it.extension.equals("patch", ignoreCase = true) }
            .map { it.nameWithoutExtension }
            .sorted()
        val totalBytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val metaName = File(dir, ".display_name").takeIf { it.exists() }
            ?.let { runCatching { it.readText().trim() }.getOrNull() }
            ?.takeIf { it.isNotBlank() }

        return LocalImageModel(
            id = dir.name,
            name = metaName ?: prettifyName(dir.name),
            dir = dir,
            backend = backend,
            sizeBytes = totalBytes,
            hasImg2Img = hasImg2Img,
            patchResolutions = patches,
        )
    }

    suspend fun importModelZip(
        uri: Uri,
        onProgress: (String) -> Unit,
    ): LocalImageModel = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(uri).ifBlank { "modelo_sd.zip" }
        val slug = sanitizeSlug(displayName)
        var targetDir = File(modelsRootDir, slug)
        if (targetDir.exists()) {
            targetDir = File(modelsRootDir, "${slug}_${System.currentTimeMillis() % 10000}")
        }
        val stagingDir = File(modelsRootDir, ".importing_${System.currentTimeMillis()}").apply { mkdirs() }
        val canonicalStaging = stagingDir.canonicalPath + File.separator

        try {
            val zipSizeBytes = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getLong(0) else 0L
                } ?: 0L
            }.getOrDefault(0L)
            if (zipSizeBytes > 0L && !AppUtils.hasEnoughStorage(modelsRootDir, zipSizeBytes)) {
                val free = AppUtils.formatBytes(AppUtils.availableStorageBytes(modelsRootDir).coerceAtLeast(0L))
                error("Espacio insuficiente para importar el modelo ($free libres). Libera almacenamiento e inténtalo de nuevo.")
            }

            onProgress("Abriendo archivo .zip…")
            val input = context.contentResolver.openInputStream(uri)
                ?: error("No se pudo abrir el archivo seleccionado")

            val buffer = ByteArray(COPY_BUFFER)
            var fileCount = 0
            var totalBytes = 0L
            var nextSpaceCheckBytes = 64L * 1024L * 1024L

            input.use { raw ->
                ZipInputStream(BufferedInputStream(raw, COPY_BUFFER)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val entryName = entry.name.replace('\\', '/')
                        if (entryName.contains('\u0000') || entryName.split('/').any { it == ".." }) {
                            error("Ruta no permitida dentro del .zip: $entryName")
                        }
                        if (!entry.isDirectory && !entryName.startsWith("__MACOSX/")) {
                            check(fileCount < MAX_MODEL_ZIP_ENTRIES) {
                                "El .zip contiene demasiados archivos ($MAX_MODEL_ZIP_ENTRIES máx.)."
                            }
                            val outFile = File(stagingDir, entryName)
                            val canonicalOut = outFile.canonicalPath
                            if (!canonicalOut.startsWith(canonicalStaging)) {
                                error("Ruta no permitida dentro del .zip: $entryName")
                            }
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { rawFos ->
                                if (entry.size > 0L && entry.size <= MAX_MODEL_ZIP_BYTES) {
                                    // Preallocate contiguous blocks on UFS 4.0 to avoid fragmentation & mid-write ENOSPC
                                    runCatching { Os.posix_fallocate(rawFos.fd, 0L, entry.size) }
                                }
                                rawFos.buffered(COPY_BUFFER).use { fos ->
                                    var read: Int
                                    while (zis.read(buffer).also { read = it } != -1) {
                                        fos.write(buffer, 0, read)
                                        totalBytes += read
                                        check(totalBytes <= MAX_MODEL_ZIP_BYTES) {
                                            "El contenido descomprimido del .zip supera el límite seguro permitido."
                                        }
                                        if (totalBytes >= nextSpaceCheckBytes) {
                                            nextSpaceCheckBytes = totalBytes + 64L * 1024L * 1024L
                                            if (!AppUtils.hasEnoughStorage(modelsRootDir, 0L)) {
                                                error("El almacenamiento se está llenando; importación cancelada para proteger el sistema.")
                                            }
                                        }
                                    }
                                }
                            }
                            fileCount++
                            if (fileCount % 2 == 0) {
                                onProgress("Extrayendo ${entryName.substringAfterLast('/')} (${totalBytes / 1_048_576} MB)…")
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            if (fileCount == 0) error("El .zip está vacío o dañado")

            var contentRoot = stagingDir
            while (true) {
                val children = contentRoot.listFiles().orEmpty()
                if (children.size == 1 && children[0].isDirectory) {
                    contentRoot = children[0]
                } else {
                    break
                }
            }

            onProgress("Validando archivos del modelo…")
            val inspected = inspectModelDir(contentRoot)
                ?: error("No se encontraron archivos compatibles (.bin / .mnn) dentro del .zip")

            File(contentRoot, ".display_name").writeText(prettifyName(displayName))
            if (contentRoot != stagingDir) {
                if (!contentRoot.renameTo(targetDir)) {
                    contentRoot.copyRecursively(targetDir, overwrite = true)
                }
                stagingDir.deleteRecursively()
            } else {
                if (!stagingDir.renameTo(targetDir)) {
                    stagingDir.copyRecursively(targetDir, overwrite = true)
                    stagingDir.deleteRecursively()
                }
            }

            inspectModelDir(targetDir) ?: inspected.copy(id = targetDir.name, dir = targetDir)
        } catch (e: Throwable) {
            stagingDir.deleteRecursively()
            throw e
        }
    }

    fun deleteModel(model: LocalImageModel) {
        model.dir.deleteRecursively()
    }

    fun modelsTotalBytes(): Long =
        modelsRootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun galleryTotalBytes(): Long =
        galleryDir.walkTopDown().filter { it.isFile && it.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp") }
            .sumOf { it.length() }

    private fun loadAllRecordsInternal(purgeExpiredTrash: Boolean = true): List<GeneratedImageRecord> {
        val now = System.currentTimeMillis()
        val records = mutableListOf<GeneratedImageRecord>()
        val indexedFiles = mutableSetOf<String>()
        var purgedAny = false
        val galleryCanonical = galleryDir.canonicalPath + File.separator
        if (indexFile.exists()) {
            val arr = runCatching { JSONArray(indexFile.readText()) }.getOrNull() ?: JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val fileName = obj.optString("file")
                if (fileName.isBlank() || fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) {
                    purgedAny = true
                    continue
                }
                val file = File(galleryDir, fileName)
                val safePath = runCatching { file.canonicalPath.startsWith(galleryCanonical) }.getOrDefault(false)
                if (!safePath || !file.exists()) {
                    purgedAny = true
                    continue
                }
                val deletedAt = if (obj.has("deletedAt") && !obj.isNull("deletedAt")) obj.optLong("deletedAt") else null
                if (purgeExpiredTrash && deletedAt != null && now - deletedAt >= ImageGalleryTools.TRASH_RETENTION_MS) {
                    file.delete()
                    purgedAny = true
                    continue
                }
                val w = obj.optInt("width", 512)
                val h = obj.optInt("height", 512)
                if (file.extension.equals("png", true)) {
                    repairRawRgbFileIfNeeded(file, w, h)
                }
                indexedFiles.add(file.name)
                val tagsArr = obj.optJSONArray("autoTags")
                val parsedTags = mutableListOf<String>()
                if (tagsArr != null) {
                    for (t in 0 until tagsArr.length()) {
                        tagsArr.optString(t).takeIf { it.isNotBlank() }?.let(parsedTags::add)
                    }
                }
                val prompt = obj.optString("prompt")
                val modelName = obj.optString("modelName")
                val finalTags = parsedTags.ifEmpty {
                    ImageGalleryTools.extractAutoTags(prompt, modelName, w, h)
                }
                records += GeneratedImageRecord(
                    id = obj.optString("id", file.nameWithoutExtension),
                    file = file,
                    prompt = prompt,
                    negativePrompt = obj.optString("negativePrompt"),
                    modelName = modelName,
                    seed = obj.optLong("seed", -1L),
                    steps = obj.optInt("steps", 20),
                    cfg = obj.optDouble("cfg", 7.5).toFloat(),
                    width = w,
                    height = h,
                    durationMs = obj.optLong("durationMs", 0L),
                    timestamp = obj.optLong("timestamp", file.lastModified()),
                    albumId = if (obj.has("albumId") && !obj.isNull("albumId")) obj.optString("albumId").takeIf { it.isNotBlank() } else null,
                    isInVault = obj.optBoolean("isInVault", false),
                    parentRecordId = if (obj.has("parentRecordId") && !obj.isNull("parentRecordId")) obj.optString("parentRecordId").takeIf { it.isNotBlank() } else null,
                    deletedAt = deletedAt,
                    autoTags = finalTags,
                )
            }
        }
        galleryDir.listFiles().orEmpty()
            .filter { it.isFile && it.extension.lowercase() in setOf("png", "webp") && it.name !in indexedFiles }
            .forEach { file ->
                if (file.extension.equals("png", true)) repairRawRgbFileIfNeeded(file, 512, 512)
                records += GeneratedImageRecord(
                    id = file.nameWithoutExtension,
                    file = file,
                    prompt = "",
                    negativePrompt = "",
                    modelName = "Local SD",
                    seed = -1L,
                    steps = 20,
                    cfg = 7.5f,
                    width = 512,
                    height = 512,
                    durationMs = 0L,
                    timestamp = file.lastModified(),
                )
            }
        if (purgedAny) persistGalleryIndex(records)
        return records.sortedByDescending { it.timestamp }
    }

    fun loadGallery(): List<GeneratedImageRecord> =
        loadAllRecordsInternal(purgeExpiredTrash = true).filter { it.deletedAt == null }

    fun loadTrash(): List<GeneratedImageRecord> =
        loadAllRecordsInternal(purgeExpiredTrash = true)
            .filter { it.deletedAt != null }
            .sortedByDescending { it.deletedAt ?: 0L }

    private fun hasEncodedHeader(file: File): Boolean = runCatching {
        if (file.length() < 12L) return@runCatching false
        val header = ByteArray(12)
        val read = file.inputStream().use { it.read(header) }
        read >= 12 && ImagePixelCodec.isEncodedImage(header)
    }.getOrDefault(false)

    private fun repairRawRgbFileIfNeeded(file: File, width: Int, height: Int) {
        runCatching {
            if (file.length() == 0L || hasEncodedHeader(file)) return
            val raw = file.readBytes()
            if (raw.isEmpty() || ImagePixelCodec.isEncodedImage(raw)) return
            val png = ImagePixelCodec.toPngBytes(raw, width, height, 3) ?: return
            val tmp = File(file.parentFile, "${file.name}.repair.tmp")
            tmp.writeBytes(png)
            if (!tmp.renameTo(file)) {
                file.writeBytes(png)
                tmp.delete()
            }
        }
    }

    /**
     * Evita releer el índice completo dos veces: carga una vez, agrega, persiste.
     */
    fun saveGeneratedImage(
        pngBytes: ByteArray,
        request: ImageGenerationRequest,
        seed: Long,
        width: Int,
        height: Int,
        durationMs: Long,
    ): GeneratedImageRecord {
        galleryDir.mkdirs()
        val now = System.currentTimeMillis()
        val fileName = "img_${now}.png"
        val file = File(galleryDir, fileName)
        val params = PngMetadataCodec.formatParameters(
            prompt = request.prompt,
            negativePrompt = request.negativePrompt,
            steps = request.steps,
            cfg = request.cfg,
            seed = seed,
            width = width,
            height = height,
            modelName = request.model.name,
        )
        val bytesToWrite = if (PngMetadataCodec.isPng(pngBytes)) {
            PngMetadataCodec.embedParameters(pngBytes, params)
        } else {
            pngBytes
        }
        val tmp = File(galleryDir, "$fileName.tmp")
        tmp.writeBytes(bytesToWrite)
        if (!tmp.renameTo(file)) {
            file.writeBytes(bytesToWrite)
            tmp.delete()
        }
        val record = GeneratedImageRecord(
            id = "img_$now",
            file = file,
            prompt = request.prompt,
            negativePrompt = request.negativePrompt,
            modelName = request.model.name,
            seed = seed,
            steps = request.steps,
            cfg = request.cfg,
            width = width,
            height = height,
            durationMs = durationMs,
            timestamp = now,
            albumId = request.albumId,
            parentRecordId = request.parentRecordId,
            autoTags = ImageGalleryTools.extractAutoTags(request.prompt, request.model.name, width, height),
        )
        // Una sola lectura del índice; luego persistimos
        val existing = loadAllRecordsInternal(purgeExpiredTrash = true)
            .filterNot { it.id == record.id }
        persistGalleryIndex(listOf(record) + existing)
        return record
    }

    fun softDeleteImages(records: List<GeneratedImageRecord>): Long {
        if (records.isEmpty()) return 0L
        val ids = records.mapTo(mutableSetOf()) { it.id }
        val now = System.currentTimeMillis()
        val updated = loadAllRecordsInternal(purgeExpiredTrash = true).map { rec ->
            if (rec.id in ids) rec.copy(deletedAt = now) else rec
        }
        persistGalleryIndex(updated)
        return now
    }

    fun restoreImages(recordIds: Set<String>) {
        if (recordIds.isEmpty()) return
        val updated = loadAllRecordsInternal(purgeExpiredTrash = false).map { rec ->
            if (rec.id in recordIds) rec.copy(deletedAt = null) else rec
        }
        persistGalleryIndex(updated)
    }

    fun emptyTrash() {
        val all = loadAllRecordsInternal(purgeExpiredTrash = false)
        all.filter { it.deletedAt != null }.forEach { it.file.delete() }
        persistGalleryIndex(all.filter { it.deletedAt == null })
    }

    fun deleteGeneratedImage(record: GeneratedImageRecord) {
        deleteGeneratedImages(listOf(record))
    }

    fun deleteGeneratedImages(records: List<GeneratedImageRecord>) {
        if (records.isEmpty()) return
        val ids = records.mapTo(mutableSetOf()) { it.id }
        records.forEach { it.file.delete() }
        val remaining = loadAllRecordsInternal(purgeExpiredTrash = false).filterNot { it.id in ids }
        persistGalleryIndex(remaining)
    }

    fun assignAlbum(recordIds: Set<String>, albumId: String?) {
        if (recordIds.isEmpty()) return
        val updated = loadAllRecordsInternal(purgeExpiredTrash = false).map { rec ->
            if (rec.id in recordIds) rec.copy(albumId = albumId) else rec
        }
        persistGalleryIndex(updated)
    }

    fun clearAlbumReferences(albumId: String) {
        val updated = loadAllRecordsInternal(purgeExpiredTrash = false).map { rec ->
            if (rec.albumId == albumId) rec.copy(albumId = null) else rec
        }
        persistGalleryIndex(updated)
    }

    fun setVaultFlag(recordIds: Set<String>, inVault: Boolean) {
        if (recordIds.isEmpty()) return
        val updated = loadAllRecordsInternal(purgeExpiredTrash = false).map { rec ->
            if (rec.id in recordIds) rec.copy(isInVault = inVault) else rec
        }
        persistGalleryIndex(updated)
    }

    fun compressPngGalleryToWebP(quality: Int = 88): Pair<Int, Long> {
        var converted = 0
        var savedBytes = 0L
        val all = loadAllRecordsInternal(purgeExpiredTrash = false)
        val updated = all.map { rec ->
            if (rec.deletedAt != null || !rec.file.extension.equals("png", true) || !rec.file.exists()) {
                return@map rec
            }
            val origSize = rec.file.length()
            val bmp = ImageEditCodec.decodeFile(rec.file) ?: return@map rec
            val webpBytes = runCatching {
                ImageEditCodec.exportCompressed(bmp, ExportImageFormat.WEBP, quality)
            }.getOrNull()
            bmp.recycle()
            if (webpBytes == null || webpBytes.size >= origSize * 0.92) return@map rec
            val webpFile = File(rec.file.parentFile, "${rec.file.nameWithoutExtension}.webp")
            webpFile.writeBytes(webpBytes)
            rec.file.delete()
            converted++
            savedBytes += (origSize - webpBytes.size).coerceAtLeast(0L)
            rec.copy(file = webpFile)
        }
        if (converted > 0) persistGalleryIndex(updated)
        return converted to savedBytes
    }

    private fun persistGalleryIndex(items: List<GeneratedImageRecord>) {
        val arr = JSONArray()
        items.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("file", r.file.name)
                    .put("prompt", r.prompt)
                    .put("negativePrompt", r.negativePrompt)
                    .put("modelName", r.modelName)
                    .put("seed", r.seed)
                    .put("steps", r.steps)
                    .put("cfg", r.cfg.toDouble())
                    .put("width", r.width)
                    .put("height", r.height)
                    .put("durationMs", r.durationMs)
                    .put("timestamp", r.timestamp)
                    .put("albumId", r.albumId ?: JSONObject.NULL)
                    .put("isInVault", r.isInVault)
                    .put("parentRecordId", r.parentRecordId ?: JSONObject.NULL)
                    .put("deletedAt", r.deletedAt ?: JSONObject.NULL)
                    .put("autoTags", JSONArray(r.autoTags)),
            )
        }
        writeAtomically(indexFile, arr.toString())
    }

    suspend fun saveToDeviceGallery(record: GeneratedImageRecord): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "ChatLocal_${record.timestamp}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ChatLocal")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("No se pudo crear el archivo en Galería")
            resolver.openOutputStream(uri)?.use { out ->
                record.file.inputStream().use { input ->
                    FileUtils.copy(input, out)
                }
            } ?: error("No se pudo escribir la imagen")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        }
    }

    suspend fun saveMultipleToDeviceGallery(records: List<GeneratedImageRecord>): Pair<Int, Int> =
        withContext(Dispatchers.IO) {
            var saved = 0
            var failed = 0
            for (record in records) {
                if (saveToDeviceGallery(record).isSuccess) saved++ else failed++
            }
            saved to failed
        }
}
