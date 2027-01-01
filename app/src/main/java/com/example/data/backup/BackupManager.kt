package com.example.data.backup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.FileUtils
import android.provider.DocumentsContract
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.net.toUri
import com.example.data.model.AppSettings
import com.example.data.repository.LocalStoreRepository
import com.example.data.util.AppUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min

class BackupManager(
    private val context: Context,
    private val repo: LocalStoreRepository,
) {
    private companion object {
        const val MAX_RESTORE_BYTES = 1_500_000_000L // 1.5 GB safety cap
        const val MAX_SINGLE_ENTRY_BYTES = 512L * 1024L * 1024L // 512 MB per-file ZIP bomb cap
        const val MAX_RESTORE_ENTRIES = 15_000
        const val A4_WIDTH = 595
        const val A4_HEIGHT = 842
        const val PDF_MARGIN = 40f
        const val PDF_CONTENT_W = 515
        const val PDF_BOTTOM_LIMIT = 795f
        const val COPY_BUFFER = 64 * 1024
    }

    private fun buildProfileJson(settings: AppSettings): JSONObject = JSONObject()
        .put("sobre", settings.aboutUser)
        .put("breve", settings.briefReplies)
        .put("liberar", settings.autoFreeMemory)
        .put("idle_release_min", settings.idleReleaseMinutes.coerceIn(2, 30))
        .put("ahorro", settings.autoPowerSaver)
        .put("tema", settings.themeMode)
        .put("color", settings.accentIndex)
        .put("letra", settings.fontScale.toDouble())
        .put("compacto", settings.compactMode)
        .put("lado", settings.splitPaneMode)
        .put("smart_routing", settings.smartRouting)
        .put("pro_ctx_tokens", settings.proContextTokens)
        .put("fast_ctx_tokens", settings.fastContextTokens)
        .put("pro_min_ram_mb", settings.proMinFreeRamMb)
        .put("thermal_pause_c", settings.thermalPauseTempC.toDouble())
        .put("tts_speed", settings.ttsSpeed.toDouble())
        .put("ocr_full_pdf", settings.ocrFullPdf)
        .put("memory_facts", JSONArray(settings.memoryFacts))

    /**
     * Copia streaming con buffer fijo y reutilizable para evitar asignaciones por archivo.
     * Usa `InputStream.copyTo` internamente que ya usa buffer interno de 8KB, pero aquí
     * controlamos el tamaño y evitamos `buffered()` redundante.
     */
    private fun writeZipBackup(out: OutputStream, settings: AppSettings, files: List<File>) {
        ZipOutputStream(out.buffered(COPY_BUFFER)).use { zip ->
            zip.setLevel(Deflater.BEST_COMPRESSION)
            zip.putNextEntry(ZipEntry("perfil.json"))
            zip.write(buildProfileJson(settings).toString().toByteArray())
            zip.closeEntry()

            val buffer = ByteArray(COPY_BUFFER)
            files.forEach { file ->
                val rel = file.relativeTo(repo.filesDir).path.replace('\\', '/').trimStart('/')
                zip.putNextEntry(ZipEntry(rel))
                file.inputStream().use { input ->
                    var read: Int
                    while (input.read(buffer).also { read = it } > 0) {
                        zip.write(buffer, 0, read)
                    }
                }
                zip.closeEntry()
            }
        }
    }

    /**
     * Copia un archivo usando `FileUtils.copy` (kernel-level, sin pasar por heap, API 29+).
     */
    private fun copyFileBuffered(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        src.inputStream().use { input ->
            dst.outputStream().use { output ->
                FileUtils.copy(input, output)
            }
        }
    }

    private fun copyRecursiveBuffered(src: File, dst: File) {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { child ->
                copyRecursiveBuffered(child, File(dst, child.name))
            }
        } else if (src.isFile) {
            copyFileBuffered(src, dst)
        }
    }

    suspend fun exportBackupToUri(uri: Uri, settings: AppSettings): Int = withContext(Dispatchers.IO) {
        val files = repo.allBackupFiles()
        val estimatedBytes = files.sumOf { it.length() }
        check(AppUtils.hasEnoughStorage(repo.cacheDir, estimatedBytes / 2L, reserveBytes = 64L * 1024L * 1024L)) {
            "Espacio libre insuficiente para preparar la copia de seguridad"
        }
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            writeZipBackup(out, settings, files)
        } ?: error("No se pudo escribir el archivo ZIP")
        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        repo.appendBackupLog("$timestamp · ✅ Exportado (${files.size} archivos)")
        files.size
    }

    suspend fun createBackup(settings: AppSettings, force: Boolean): String? = withContext(Dispatchers.IO) {
        val folderUriStr = settings.backupFolderUri ?: return@withContext if (force) "Primero elige una carpeta de copias" else null
        val files = repo.allBackupFiles()
        if (files.isEmpty() && settings.aboutUser.isBlank()) return@withContext null
        val estimatedBytes = files.sumOf { it.length() }
        if (!AppUtils.hasEnoughStorage(repo.cacheDir, estimatedBytes / 2L, reserveBytes = 64L * 1024L * 1024L)) {
            return@withContext if (force) "Espacio libre insuficiente para crear la copia" else null
        }

        val signature = files.joinToString { "${it.name}:${it.length()}:${it.lastModified()}" }.hashCode().toString() +
            settings.aboutUser + settings.briefReplies + settings.themeMode + settings.accentIndex +
            settings.fontScale + settings.smartRouting + settings.memoryFacts.joinToString("|")
        if (!force && signature == settings.lastBackupSignature) return@withContext null

        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val logEntry = try {
            val treeUri = folderUriStr.toUri()
            val rootDoc = DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri),
            )
            val newDoc = DocumentsContract.createDocument(
                context.contentResolver,
                rootDoc,
                "application/zip",
                "ChatLocal_$timestamp.zip",
            ) ?: error("No se pudo crear el archivo ZIP")

            context.contentResolver.openOutputStream(newDoc)?.use { out ->
                writeZipBackup(out, settings, files)
            } ?: error("No se pudo escribir el archivo ZIP")

            pruneOldBackups(treeUri)
            repo.setBackupSignature(signature)
            "$timestamp · ✅ ${files.size} archivos"
        } catch (e: Exception) {
            "$timestamp · ❌ ${e.message ?: "Error al respaldar"}"
        }
        repo.appendBackupLog(logEntry)
        logEntry
    }

    private fun pruneOldBackups(treeUri: Uri) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri),
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        val backups = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1)
                if (name.startsWith("ChatLocal_") && name.endsWith(".zip")) {
                    backups += name to cursor.getString(0)
                }
            }
        }
        backups.sortedByDescending { it.first }.drop(10).forEach { (_, docId) ->
            runCatching {
                DocumentsContract.deleteDocument(
                    context.contentResolver,
                    DocumentsContract.buildDocumentUriUsingTree(treeUri, docId),
                )
            }
        }
    }

    suspend fun restoreBackup(uri: Uri): AppSettings = withContext(Dispatchers.IO) {
        val tmpDir = File(repo.cacheDir, "restore_tmp").apply { deleteRecursively(); mkdirs() }
        val rollbackDir = File(repo.cacheDir, "restore_rollback").apply { deleteRecursively(); mkdirs() }
        val tmpCanonical = tmpDir.canonicalPath
        var extractedBytes = 0L
        var extractedEntries = 0
        val buffer = ByteArray(COPY_BUFFER)
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ZipInputStream(stream.buffered(COPY_BUFFER)).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory) continue
                        check(++extractedEntries <= MAX_RESTORE_ENTRIES) { "Demasiados archivos en la copia ZIP" }

                        val normalized = entry.name.replace('\\', '/')
                        if (normalized.contains('\u0000') || normalized.endsWith('/')) continue
                        val parts = normalized.split('/')
                        val noTraversal = parts.none { it.isBlank() || it == ".." || it == "." }
                        val isAllowed = noTraversal && (
                            normalized == "perfil.json" ||
                                normalized in repo.backupSingleFiles ||
                                (parts.size in 2..3 && parts[0] in repo.backupFolders)
                            )
                        if (!isAllowed) continue

                        val target = File(tmpDir, normalized)
                        if (!target.canonicalPath.startsWith(tmpCanonical + File.separator)) continue
                        target.parentFile?.mkdirs()
                        var entryBytes = 0L
                        target.outputStream().buffered(COPY_BUFFER).use { out ->
                            while (true) {
                                val read = zip.read(buffer)
                                if (read <= 0) break
                                entryBytes += read
                                extractedBytes += read
                                check(entryBytes <= MAX_SINGLE_ENTRY_BYTES) { "Un archivo dentro del ZIP supera el límite seguro" }
                                check(extractedBytes <= MAX_RESTORE_BYTES) { "La copia ZIP supera el tamaño seguro permitido" }
                                out.write(buffer, 0, read)
                            }
                        }
                    }
                }
            } ?: error("No se pudo abrir la copia")

            val profileFile = File(tmpDir, "perfil.json")
            check(profileFile.exists()) { "El archivo no es una copia válida de Chat Local" }
            val profileJson = JSONObject(profileFile.readText())

            val names = repo.backupFolders + repo.backupSingleFiles
            names.forEach { name ->
                val existing = File(repo.filesDir, name)
                if (existing.exists()) {
                    copyRecursiveBuffered(existing, File(rollbackDir, name))
                }
            }

            try {
                names.forEach { name -> File(repo.filesDir, name).deleteRecursively() }
                names.forEach { name ->
                    val src = File(tmpDir, name)
                    if (src.exists()) copyRecursiveBuffered(src, File(repo.filesDir, name))
                }
                repo.backupFolders.forEach { File(repo.filesDir, it).mkdirs() }
            } catch (copyErr: Exception) {
                names.forEach { name ->
                    val target = File(repo.filesDir, name)
                    val backup = File(rollbackDir, name)
                    target.deleteRecursively()
                    if (backup.exists()) copyRecursiveBuffered(backup, target)
                }
                throw copyErr
            }

            val factsArr = profileJson.optJSONArray("memory_facts")
            val restoredFacts = if (factsArr != null) {
                (0 until factsArr.length()).mapNotNull { factsArr.optString(it).takeIf(String::isNotBlank) }
            } else repo.loadSettings().memoryFacts

            val current = repo.loadSettings()
            val updated = current.copy(
                aboutUser = profileJson.optString("sobre", current.aboutUser),
                briefReplies = profileJson.optBoolean("breve", current.briefReplies),
                autoFreeMemory = profileJson.optBoolean("liberar", current.autoFreeMemory),
                idleReleaseMinutes = profileJson.optInt("idle_release_min", current.idleReleaseMinutes).coerceIn(2, 30),
                autoPowerSaver = profileJson.optBoolean("ahorro", current.autoPowerSaver),
                themeMode = profileJson.optInt("tema", current.themeMode).coerceIn(0, 2),
                accentIndex = profileJson.optInt("color", current.accentIndex).coerceIn(0, 3),
                fontScale = profileJson.optDouble("letra", current.fontScale.toDouble()).toFloat().coerceIn(0.85f, 1.35f),
                compactMode = profileJson.optBoolean("compacto", current.compactMode),
                splitPaneMode = profileJson.optInt("lado", current.splitPaneMode).coerceIn(0, 2),
                smartRouting = profileJson.optBoolean("smart_routing", current.smartRouting),
                proContextTokens = profileJson.optInt("pro_ctx_tokens", current.proContextTokens),
                fastContextTokens = profileJson.optInt("fast_ctx_tokens", current.fastContextTokens),
                proMinFreeRamMb = profileJson.optInt("pro_min_ram_mb", current.proMinFreeRamMb),
                thermalPauseTempC = profileJson.optDouble("thermal_pause_c", current.thermalPauseTempC.toDouble()).toFloat().coerceIn(38f, 45f),
                ttsSpeed = profileJson.optDouble("tts_speed", current.ttsSpeed.toDouble()).toFloat().coerceIn(0.75f, 1.75f),
                ocrFullPdf = profileJson.optBoolean("ocr_full_pdf", current.ocrFullPdf),
                memoryFacts = restoredFacts,
            )
            repo.updateSettings(updated)
            updated
        } finally {
            tmpDir.deleteRecursively()
            rollbackDir.deleteRecursively()
        }
    }

    suspend fun exportContent(
        uri: Uri,
        content: String,
        asPdf: Boolean,
        imageBaseDir: File? = null,
    ) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            if (!asPdf) {
                out.write(content.toByteArray())
            } else {
                writeStructuredPdf(content = content, imageBaseDir = imageBaseDir, out = out)
            }
        } ?: error("No se pudo guardar el archivo exportado")
    }

    private fun writeStructuredPdf(content: String, imageBaseDir: File?, out: OutputStream) {
        val pdfDoc = PdfDocument()
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 30, 38)
            textSize = 10.5f
        }
        val h1Paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(12, 18, 24)
            textSize = 17.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val h2Paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 74, 62)
            textSize = 13.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val h3Paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 42, 52)
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 8.5f
            textAlign = Paint.Align.CENTER
        }
        val dividerPaint = Paint().apply {
            color = Color.rgb(210, 218, 224)
            strokeWidth = 0.8f
        }

        val imageRegex = Regex("^!\\[[^]]*]\\(([^)]+)\\)$")
        val baseCanonical = imageBaseDir?.canonicalPath
        // Reutilizamos el buffer de decode de bounds (evita allocaciones repetidas)
        val decodeOpts = BitmapFactory.Options()

        var pageNumber = 0
        var page: PdfDocument.Page? = null
        var y = PDF_MARGIN

        fun finishCurrentPage() {
            val active = page ?: return
            active.canvas.drawText("Página $pageNumber", A4_WIDTH / 2f, A4_HEIGHT - 20f, footerPaint)
            pdfDoc.finishPage(active)
            page = null
        }

        fun ensurePage(): PdfDocument.Page {
            page?.let { return it }
            pageNumber++
            val created = pdfDoc.startPage(PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, pageNumber).create())
            page = created
            y = PDF_MARGIN
            return created
        }

        fun drawStaticText(text: String, paint: TextPaint, spaceBefore: Float, spaceAfter: Float, drawRule: Boolean = false) {
            if (text.isBlank()) {
                y += 8f
                return
            }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, PDF_CONTENT_W).build()
            if (y > PDF_MARGIN) y += spaceBefore
            var startLine = 0
            while (startLine < layout.lineCount) {
                var active = ensurePage()
                val available = PDF_BOTTOM_LIMIT - y
                if (available < 20f) {
                    finishCurrentPage()
                    active = ensurePage()
                }
                val topPx = layout.getLineTop(startLine)
                var endLine = startLine
                while (endLine < layout.lineCount && (layout.getLineBottom(endLine) - topPx) <= (PDF_BOTTOM_LIMIT - y)) {
                    endLine++
                }
                if (endLine == startLine) endLine++
                val sliceHeight = layout.getLineBottom(endLine - 1) - topPx
                active.canvas.save()
                active.canvas.translate(PDF_MARGIN, y - topPx)
                active.canvas.clipRect(0, topPx, PDF_CONTENT_W, layout.getLineBottom(endLine - 1))
                layout.draw(active.canvas)
                active.canvas.restore()
                y += sliceHeight
                if (drawRule && endLine == layout.lineCount) {
                    active.canvas.drawLine(PDF_MARGIN, y + 3f, PDF_MARGIN + PDF_CONTENT_W, y + 3f, dividerPaint)
                    y += 6f
                }
                startLine = endLine
                if (startLine < layout.lineCount) {
                    finishCurrentPage()
                }
            }
            y += spaceAfter
        }

        fun drawFigure(relativePath: String) {
            if (imageBaseDir == null || baseCanonical == null) return
            val target = File(imageBaseDir, relativePath)
            val safe = runCatching { target.canonicalPath.startsWith(baseCanonical + File.separator) }.getOrDefault(false)
            if (!safe || !target.exists() || !target.isFile) return

            // Reutiliza el mismo Options para el decode de bounds
            decodeOpts.inJustDecodeBounds = true
            decodeOpts.inSampleSize = 1
            BitmapFactory.decodeFile(target.absolutePath, decodeOpts)
            if (decodeOpts.outWidth <= 0 || decodeOpts.outHeight <= 0) return

            var sample = 1
            while (max(decodeOpts.outWidth, decodeOpts.outHeight) / (sample * 2) >= 1024) sample *= 2
            decodeOpts.inJustDecodeBounds = false
            decodeOpts.inSampleSize = sample
            val bmp = BitmapFactory.decodeFile(target.absolutePath, decodeOpts) ?: return
            try {
                val maxW = PDF_CONTENT_W.toFloat()
                val maxH = (PDF_BOTTOM_LIMIT - PDF_MARGIN - 40f)
                val scale = min(maxW / bmp.width, maxH / bmp.height).coerceAtMost(1f)
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale

                if (y + drawH > PDF_BOTTOM_LIMIT && y > PDF_MARGIN + 20f) {
                    finishCurrentPage()
                }
                val active = ensurePage()
                val left = PDF_MARGIN + (maxW - drawW) / 2f
                val dest = Rect(left.toInt(), y.toInt(), (left + drawW).toInt(), (y + drawH).toInt())
                active.canvas.drawBitmap(bmp, null, dest, null)
                y += drawH + 12f
            } finally {
                bmp.recycle()
            }
        }

        try {
            val lines = content.replace("\r\n", "\n").split('\n')
            lines.forEach { rawLine ->
                val trimmed = rawLine.trim()
                if (trimmed.startsWith("<!--") && trimmed.endsWith("-->")) return@forEach
                val imgMatch = imageRegex.find(trimmed)
                when {
                    imgMatch != null -> drawFigure(imgMatch.groupValues[1].trim())
                    trimmed.startsWith("# ") -> drawStaticText(trimmed.removePrefix("# ").trim(), h1Paint, 10f, 8f)
                    trimmed.startsWith("## ") -> drawStaticText(trimmed.removePrefix("## ").trim(), h2Paint, 14f, 6f, drawRule = true)
                    trimmed.startsWith("### ") -> drawStaticText(trimmed.removePrefix("### ").trim(), h3Paint, 10f, 4f)
                    trimmed.isEmpty() -> y += 6f
                    else -> drawStaticText(rawLine, bodyPaint, 0f, 3f)
                }
            }
            if (page == null) ensurePage()
            finishCurrentPage()
            pdfDoc.writeTo(out)
        } finally {
            pdfDoc.close()
        }
    }
}
