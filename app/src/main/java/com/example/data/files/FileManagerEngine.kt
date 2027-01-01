package com.example.data.files

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.FileUtils
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import com.example.data.security.AppSecurityGuard
import com.example.data.teledrive.TdLibMessageExtractor
import com.example.data.teledrive.TeleDriveFileStager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Full-featured, zero-broad-permission file manager backend:
 * - Safely browses & manages app-owned folders (`mis_archivos`, `generated_images`, `fotos`, `docs`, `teledrive_exports`)
 * - Never surfaces internal SQLite DBs, Keystore vaults, or symlinks escaping root
 * - Supports Cut/Copy/Paste (native `FileUtils.copy`), Rename, Delete, Create Folder,
 *   ZIP Compress & hardened ZIP Extract, AES-256-GCM Encrypt/Decrypt (Keystore StrongBox/TEE),
 *   zero-permission MediaStore Save to Gallery / Downloads, SAF external folder mounts, and Bookmarks.
 */
object FileManagerEngine {

    private const val PREFS_NAME = "chatlocal_file_manager"
    private const val KEY_BOOKMARKS = "bookmarks_json"
    private const val KEY_SAF_MOUNTS = "saf_mounts_json"
    private const val KEY_SHOW_HIDDEN = "show_hidden"

    private const val USER_ROOT_NAME = "mis_archivos"
    private const val ENC_KEY_ALIAS = "chatlocal_fm_aes_key"
    private const val ENC_EXT = ".tdenc"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val MAX_EXTRACT_BYTES = 512L * 1024L * 1024L
    private const val MAX_EXTRACT_ENTRIES = 5_000
    private const val COPY_BUFFER = 16 * 1024

    private val virtualRootDirs = listOf(
        USER_ROOT_NAME to "Mis archivos",
        "teledrive_exports" to "Descargas TeleDrive",
        "generated_images" to "Imágenes IA",
        "fotos" to "Fotos del chat",
        "docs" to "Documentos del chat",
    )

    fun userRootDir(context: Context): File =
        File(context.applicationContext.filesDir, USER_ROOT_NAME).apply { mkdirs() }

    private fun allowedLocalRoots(context: Context): List<File> {
        val f = context.applicationContext.filesDir
        return virtualRootDirs.map { File(f, it.first).apply { mkdirs() } }
    }

    fun isInsideAllowedLocalRoot(context: Context, file: File): Boolean {
        return allowedLocalRoots(context).any { root ->
            val rootCanon = root.canonicalPath
            val fileCanon = runCatching { file.canonicalPath }.getOrNull() ?: return@any false
            fileCanon == rootCanon || fileCanon.startsWith(rootCanon + File.separator)
        }
    }

    fun getStorageSummary(context: Context): FmStorageSummary {
        val filesDir = context.applicationContext.filesDir
        val stat = runCatching { StatFs(filesDir.path) }.getOrNull()
        val free = stat?.availableBytes ?: 0L
        val total = stat?.totalBytes ?: 0L
        val appUsed = allowedLocalRoots(context).sumOf { dirSize(it, maxDepth = 3) }
        return FmStorageSummary(freeBytes = free, totalBytes = total, appUsedBytes = appUsed)
    }

    private fun dirSize(dir: File, maxDepth: Int): Long {
        if (!dir.exists() || maxDepth < 0) return 0L
        var sum = 0L
        dir.listFiles()?.forEach { child ->
            sum += if (child.isDirectory) dirSize(child, maxDepth - 1) else child.length()
        }
        return sum
    }

    /** Lists the minimalist virtual root of the app ("Mis archivos", "Descargas TeleDrive", etc.). */
    fun listVirtualRoot(context: Context, showHidden: Boolean): List<ManagedEntry> {
        val base = context.applicationContext.filesDir
        return virtualRootDirs.map { (folderName, display) ->
            val dir = File(base, folderName).apply { mkdirs() }
            val count = dir.listFiles()?.count { f ->
                val hidden = f.name.startsWith(".")
                (showHidden || !hidden) &&
                    !AppSecurityGuard.isSensitiveInternalFile(if (showHidden) f.name.removePrefix(".") else f.name) &&
                    AppSecurityGuard.isStrictChild(dir, f)
            } ?: 0
            ManagedEntry(
                id = "root_$folderName",
                name = display,
                path = dir.absolutePath,
                parentPath = "",
                isDirectory = true,
                sizeBytes = 0L,
                dateMs = dir.lastModified(),
                childCount = count,
                originLabel = "Memoria de la app",
                readOnly = false,
            )
        }
    }

    /** Lists entries inside a concrete app-owned folder, honoring `showHidden`. */
    fun listLocalDirectory(
        context: Context,
        dirPath: String,
        showHidden: Boolean,
    ): List<ManagedEntry> {
        if (dirPath.isBlank()) return listVirtualRoot(context, showHidden)
        val dir = File(dirPath)
        if (!dir.exists() || !dir.isDirectory || !isInsideAllowedLocalRoot(context, dir)) {
            return listVirtualRoot(context, showHidden)
        }
        val items = mutableListOf<ManagedEntry>()
        dir.listFiles()?.forEach { f ->
            if (!AppSecurityGuard.isStrictChild(dir, f)) return@forEach
            val hidden = f.name.startsWith(".")
            if (hidden && !showHidden) return@forEach
            val checkName = if (showHidden) f.name.removePrefix(".") else f.name
            if (f.isFile && !f.name.endsWith(ENC_EXT, ignoreCase = true) && AppSecurityGuard.isSensitiveInternalFile(checkName)) {
                return@forEach
            }
            val mime = if (f.isDirectory) "resource/folder" else TdLibMessageExtractor.guessMime(f.name)
            val count = if (f.isDirectory) {
                f.listFiles()?.count { c -> (showHidden || !c.name.startsWith(".")) } ?: 0
            } else 0
            items += ManagedEntry(
                id = "local_${f.absolutePath}",
                name = f.name,
                path = f.absolutePath,
                parentPath = dir.absolutePath,
                isDirectory = f.isDirectory,
                sizeBytes = if (f.isDirectory) 0L else f.length(),
                dateMs = f.lastModified(),
                mimeType = mime,
                isHidden = hidden,
                isEncrypted = f.isFile && f.name.endsWith(ENC_EXT, ignoreCase = true),
                thumbnailPath = if (f.isFile && mime.startsWith("image/")) f.absolutePath else "",
                childCount = count,
                originLabel = resolveFriendlyOrigin(context, f),
            )
        }
        return items
    }

    /** Recursively collects all safe app-owned files for Recent, Images, Videos, Audio, Documents, Archives, Downloads. */
    fun collectAllLocalFiles(context: Context, showHidden: Boolean): List<ManagedEntry> {
        val result = mutableListOf<ManagedEntry>()
        for (root in allowedLocalRoots(context)) {
            walkSafe(context, root, root, showHidden, maxDepth = 4, out = result)
        }
        return result
    }

    private fun walkSafe(
        context: Context,
        root: File,
        dir: File,
        showHidden: Boolean,
        maxDepth: Int,
        out: MutableList<ManagedEntry>,
    ) {
        if (maxDepth < 0 || !dir.exists() || !dir.isDirectory) return
        dir.listFiles()?.forEach { f ->
            if (!AppSecurityGuard.isStrictChild(root, f)) return@forEach
            val hidden = f.name.startsWith(".")
            if (hidden && !showHidden) return@forEach
            if (f.isDirectory) {
                walkSafe(context, root, f, showHidden, maxDepth - 1, out)
            } else if (f.isFile && f.length() > 0L) {
                val checkName = if (showHidden) f.name.removePrefix(".") else f.name
                if (!f.name.endsWith(ENC_EXT, ignoreCase = true) && AppSecurityGuard.isSensitiveInternalFile(checkName)) {
                    return@forEach
                }
                val mime = TdLibMessageExtractor.guessMime(f.name)
                out += ManagedEntry(
                    id = "local_${f.absolutePath}",
                    name = f.name,
                    path = f.absolutePath,
                    parentPath = dir.absolutePath,
                    isDirectory = false,
                    sizeBytes = f.length(),
                    dateMs = f.lastModified(),
                    mimeType = mime,
                    isHidden = hidden,
                    isEncrypted = f.name.endsWith(ENC_EXT, ignoreCase = true),
                    thumbnailPath = if (mime.startsWith("image/")) f.absolutePath else "",
                    originLabel = resolveFriendlyOrigin(context, f),
                )
            }
        }
    }

    fun resolveFriendlyOrigin(context: Context, file: File): String {
        val base = context.applicationContext.filesDir.canonicalPath
        val canon = runCatching { file.canonicalPath }.getOrDefault("")
        for ((folder, label) in virtualRootDirs) {
            if (canon.startsWith("$base/$folder")) return label
        }
        return "Memoria de la app"
    }

    suspend fun createFolder(context: Context, parentPath: String, rawName: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseDir = if (parentPath.isBlank()) userRootDir(context) else File(parentPath)
                require(isInsideAllowedLocalRoot(context, baseDir)) { "Ubicación no permitida." }
                val clean = TeleDriveFileStager.sanitizeFileName(rawName)
                require(clean.isNotBlank()) { "Escribe un nombre válido." }
                val target = File(baseDir, clean)
                require(AppSecurityGuard.isStrictChild(baseDir, target)) { "Nombre no permitido." }
                if (target.exists()) error("Ya existe una carpeta o archivo con ese nombre.")
                check(target.mkdirs()) { "No se pudo crear la carpeta." }
                target
            }
        }

    suspend fun renameEntry(context: Context, entry: ManagedEntry, rawNewName: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val src = File(entry.path)
                require(src.exists() && isInsideAllowedLocalRoot(context, src)) { "Archivo no disponible." }
                val parent = src.parentFile ?: error("Carpeta padre inválida.")
                val clean = TeleDriveFileStager.sanitizeFileName(rawNewName)
                val dest = File(parent, clean)
                require(AppSecurityGuard.isStrictChild(parent, dest)) { "Nombre no permitido." }
                if (dest.exists()) error("Ya existe otro elemento con ese nombre.")
                check(src.renameTo(dest)) { "No se pudo renombrar." }
                dest
            }
        }

    suspend fun deleteEntries(context: Context, entries: List<ManagedEntry>): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                var removed = 0
                entries.forEach { entry ->
                    if (entry.safUri != null) {
                        if (runCatching { DocumentsContract.deleteDocument(context.contentResolver, entry.safUri) }.getOrDefault(false)) {
                            removed++
                        }
                        return@forEach
                    }
                    val f = File(entry.path)
                    if (f.exists() && isInsideAllowedLocalRoot(context, f)) {
                        val isVirtualRoot = allowedLocalRoots(context).any { it.canonicalPath == f.canonicalPath }
                        if (isVirtualRoot) {
                            f.listFiles()?.forEach { child -> if (child.deleteRecursively()) removed++ }
                        } else if (f.deleteRecursively()) {
                            removed++
                        }
                    }
                }
                removed
            }
        }

    suspend fun pasteClipboard(
        context: Context,
        clipboard: FmClipboard,
        targetDirPath: String,
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val destDir = if (targetDirPath.isBlank()) userRootDir(context) else File(targetDirPath)
            require(destDir.exists() && destDir.isDirectory && isInsideAllowedLocalRoot(context, destDir)) {
                "Elige una carpeta local válida para pegar."
            }
            var count = 0
            for (entry in clipboard.entries) {
                val src = File(entry.path)
                if (!src.exists() || !isInsideAllowedLocalRoot(context, src)) continue
                val dest = uniqueTarget(destDir, src.name)
                if (!AppSecurityGuard.isStrictChild(destDir, dest)) continue
                if (src.isDirectory && dest.canonicalPath.startsWith(src.canonicalPath + File.separator)) {
                    continue
                }
                if (clipboard.mode == FmClipboardMode.CUT && src.renameTo(dest)) {
                    count++
                } else {
                    copyRecursiveNative(src, dest)
                    if (clipboard.mode == FmClipboardMode.CUT) src.deleteRecursively()
                    count++
                }
            }
            count
        }
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (candidate.exists() && i < 500) {
            candidate = File(dir, "${base}_($i)$ext")
            i++
        }
        return candidate
    }

    private fun copyRecursiveNative(src: File, dst: File) {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { child -> copyRecursiveNative(child, File(dst, child.name)) }
        } else {
            dst.parentFile?.mkdirs()
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    FileUtils.copy(input, output)
                    output.flush()
                }
            }
        }
    }

    suspend fun compressToZip(
        context: Context,
        entries: List<ManagedEntry>,
        targetDirPath: String,
        rawZipName: String,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val destDir = if (targetDirPath.isBlank()) userRootDir(context) else File(targetDirPath)
            require(isInsideAllowedLocalRoot(context, destDir)) { "Carpeta destino inválida." }
            val baseName = TeleDriveFileStager.sanitizeFileName(rawZipName).removeSuffix(".zip")
            val zipFile = uniqueTarget(destDir, "${baseName.ifBlank { "archivo" }}.zip")
            require(AppSecurityGuard.isStrictChild(destDir, zipFile)) { "Nombre ZIP inválido." }

            val buf = ByteArray(COPY_BUFFER)
            ZipOutputStream(FileOutputStream(zipFile).buffered(COPY_BUFFER)).use { zos ->
                entries.forEach { entry ->
                    val src = File(entry.path)
                    if (!src.exists() || !isInsideAllowedLocalRoot(context, src)) return@forEach
                    addFileToZip(zos, src, src.name, buf)
                }
            }
            zipFile
        }
    }

    private fun addFileToZip(zos: ZipOutputStream, file: File, entryName: String, buf: ByteArray) {
        if (file.isDirectory) {
            val children = file.listFiles().orEmpty()
            if (children.isEmpty()) {
                zos.putNextEntry(ZipEntry("$entryName/"))
                zos.closeEntry()
            } else {
                children.forEach { child -> addFileToZip(zos, child, "$entryName/${child.name}", buf) }
            }
        } else {
            zos.putNextEntry(ZipEntry(entryName))
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    zos.write(buf, 0, read)
                }
            }
            zos.closeEntry()
        }
    }

    suspend fun extractZip(context: Context, entry: ManagedEntry): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(entry.path)
            require(src.exists() && isInsideAllowedLocalRoot(context, src)) { "Archivo ZIP no disponible." }
            val parent = src.parentFile ?: userRootDir(context)
            val folderName = TeleDriveFileStager.sanitizeFileName(src.nameWithoutExtension)
            val outDir = uniqueTarget(parent, folderName.ifBlank { "extraido" }).apply { mkdirs() }
            require(AppSecurityGuard.isStrictChild(parent, outDir)) { "Carpeta de salida inválida." }

            val buf = ByteArray(COPY_BUFFER)
            var totalBytes = 0L
            var totalEntries = 0
            ZipInputStream(FileInputStream(src).buffered(COPY_BUFFER)).use { zis ->
                while (true) {
                    val ze = zis.nextEntry ?: break
                    if (ze.isDirectory) continue
                    check(++totalEntries <= MAX_EXTRACT_ENTRIES) { "Demasiados archivos dentro del ZIP." }
                    val norm = ze.name.replace('\\', '/')
                    if (norm.contains('\u0000') || norm.endsWith('/')) continue
                    val parts = norm.split('/')
                    if (parts.any { it.isBlank() || it == ".." || it == "." }) continue
                    val target = File(outDir, norm)
                    if (!AppSecurityGuard.isStrictChild(outDir, target)) continue
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { out ->
                        while (true) {
                            val read = zis.read(buf)
                            if (read <= 0) break
                            totalBytes += read
                            check(totalBytes <= MAX_EXTRACT_BYTES) { "El ZIP supera el límite seguro de 512 MB." }
                            out.write(buf, 0, read)
                        }
                        out.flush()
                    }
                }
            }
            outDir
        }
    }

    /** Encrypts a local file to `.tdenc` using Android Keystore AES-256-GCM (StrongBox when available). */
    suspend fun toggleEncryptFile(context: Context, entry: ManagedEntry): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(entry.path)
            require(src.exists() && src.isFile && isInsideAllowedLocalRoot(context, src)) {
                "Solo puedes cifrar archivos locales."
            }
            val parent = src.parentFile ?: userRootDir(context)
            val key = getOrCreateFmKey(context)
            if (!entry.isEncrypted) {
                val dest = uniqueTarget(parent, "${src.name}$ENC_EXT")
                val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
                FileInputStream(src).use { input ->
                    FileOutputStream(dest).use { output ->
                        output.write(cipher.iv)
                        val buf = ByteArray(COPY_BUFFER)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            cipher.update(buf, 0, r)?.let { output.write(it) }
                        }
                        output.write(cipher.doFinal())
                        output.flush()
                        runCatching { output.fd.sync() }
                    }
                }
                src.delete()
                dest
            } else {
                val rawName = src.name.removeSuffix(ENC_EXT).ifBlank { "archivo_descifrado" }
                val dest = uniqueTarget(parent, TeleDriveFileStager.sanitizeFileName(rawName))
                FileInputStream(src).use { input ->
                    val iv = ByteArray(GCM_IV_BYTES)
                    check(input.read(iv) == GCM_IV_BYTES) { "Archivo cifrado inválido." }
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                        init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                    }
                    FileOutputStream(dest).use { output ->
                        val buf = ByteArray(COPY_BUFFER)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            cipher.update(buf, 0, r)?.let { output.write(it) }
                        }
                        output.write(cipher.doFinal())
                        output.flush()
                        runCatching { output.fd.sync() }
                    }
                }
                src.delete()
                dest
            }
        }
    }

    private fun getOrCreateFmKey(context: Context): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ENC_KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val hasStrongBox = AppSecurityGuard.hasStrongBoxHardware(context)
        if (hasStrongBox) {
            runCatching { return generateKey(strongBox = true) }
        }
        return generateKey(strongBox = false)
    }

    private fun generateKey(strongBox: Boolean): SecretKey {
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(
            ENC_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
        if (strongBox) builder.setIsStrongBoxBacked(true)
        gen.init(builder.build())
        return gen.generateKey()
    }

    /** Zero-permission save to device Gallery (MediaStore Images/Video, API 29+). */
    suspend fun saveToGallery(context: Context, entry: ManagedEntry): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(entry.path)
            require(src.exists() && src.isFile) { "Primero descarga el archivo." }
            val isVideo = entry.mimeType.startsWith("video/", ignoreCase = true)
            val isImage = entry.mimeType.startsWith("image/", ignoreCase = true)
            require(isImage || isVideo) { "Solo fotos y videos se guardan en la galería." }
            val collection = if (isVideo) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, TeleDriveFileStager.sanitizeFileName(entry.name))
                put(MediaStore.MediaColumns.MIME_TYPE, entry.mimeType)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    if (isVideo) "${Environment.DIRECTORY_MOVIES}/ChatLocal" else "${Environment.DIRECTORY_PICTURES}/ChatLocal",
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(collection, values) ?: error("No se pudo crear el archivo en la galería.")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(src).use { input -> FileUtils.copy(input, out) }
                } ?: error("No se pudo escribir en la galería.")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
            "Guardado en Galería/ChatLocal: ${entry.name}"
        }
    }

    /** Zero-permission save to device Downloads folder (MediaStore.Downloads, API 29+). */
    suspend fun saveToDownloads(context: Context, entry: ManagedEntry): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(entry.path)
            require(src.exists() && src.isFile) { "Primero descarga el archivo." }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, TeleDriveFileStager.sanitizeFileName(entry.name))
                put(MediaStore.MediaColumns.MIME_TYPE, entry.mimeType.ifBlank { "application/octet-stream" })
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ChatLocal")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("No se pudo crear el archivo en Descargas.")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(src).use { input -> FileUtils.copy(input, out) }
                } ?: error("No se pudo escribir en Descargas.")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
            "Guardado en Descargas/ChatLocal: ${entry.name}"
        }
    }

    suspend fun importUriIntoFolder(context: Context, uri: Uri, targetDirPath: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(!AppSecurityGuard.isOwnFileProviderUri(context, uri)) { "Origen no permitido." }
                val destDir = if (targetDirPath.isBlank()) userRootDir(context) else File(targetDirPath)
                require(isInsideAllowedLocalRoot(context, destDir)) { "Elige una carpeta local válida." }
                var display = "archivo_${System.currentTimeMillis()}"
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { display = it }
                    }
                }
                val dest = uniqueTarget(destDir, TeleDriveFileStager.sanitizeFileName(display))
                require(AppSecurityGuard.isStrictChild(destDir, dest)) { "Ruta inválida." }
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { out ->
                        FileUtils.copy(input, out)
                        out.flush()
                    }
                } ?: error("No se pudo leer el archivo.")
                dest
            }
        }

    fun listSafDirectory(context: Context, treeUri: Uri, showHidden: Boolean): List<ManagedEntry> {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val out = mutableListOf<ManagedEntry>()
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: id
                    val hidden = name.startsWith(".")
                    if (hidden && !showHidden) continue
                    val mime = cursor.getString(2) ?: "application/octet-stream"
                    val size = if (cursor.isNull(3)) 0L else cursor.getLong(3)
                    val date = if (cursor.isNull(4)) 0L else cursor.getLong(4)
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    out += ManagedEntry(
                        id = "saf_${docUri}",
                        name = name,
                        path = docUri.toString(),
                        parentPath = treeUri.toString(),
                        isDirectory = isDir,
                        sizeBytes = size,
                        dateMs = date,
                        mimeType = mime,
                        isHidden = hidden,
                        safUri = docUri,
                        originLabel = "Externo",
                    )
                }
            }
        }
        return out
    }

    fun shareEntries(context: Context, entries: List<ManagedEntry>): Result<Unit> = runCatching {
        val uris = ArrayList<Uri>()
        for (entry in entries) {
            if (entry.safUri != null) {
                uris += entry.safUri
            } else if (!entry.isDirectory && entry.path.isNotBlank()) {
                val f = File(entry.path)
                if (f.exists() && isInsideAllowedLocalRoot(context, f)) {
                    uris += FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                }
            }
        }
        require(uris.isNotEmpty()) { "Selecciona al menos un archivo local descargado." }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = entries.first().mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(Intent.createChooser(intent, "Compartir").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openEntryExternal(context: Context, entry: ManagedEntry): Result<Unit> = runCatching {
        require(!entry.isDirectory) { "Pulsa la carpeta para abrirla." }
        if (AppSecurityGuard.isDangerousMimeOrExtension(entry.name, entry.mimeType)) {
            error("Por seguridad, no se abren ejecutables ni scripts directamente. Usa «Compartir» si confías en el archivo.")
        }
        val uri = entry.safUri ?: run {
            val f = File(entry.path)
            require(f.exists() && isInsideAllowedLocalRoot(context, f)) { "Archivo no disponible localmente." }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, entry.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Abrir con…").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    suspend fun computeSha256(file: File): String = withContext(Dispatchers.IO) {
        runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(COPY_BUFFER)
                while (true) {
                    val r = input.read(buf)
                    if (r <= 0) break
                    digest.update(buf, 0, r)
                }
            }
            digest.digest().take(16).joinToString("") { "%02x".format(it) } + "…"
        }.getOrDefault("No disponible")
    }

    // --- Bookmarks, SAF mounts & preferences ---
    fun loadShowHidden(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_SHOW_HIDDEN, false)

    fun saveShowHidden(context: Context, show: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putBoolean(KEY_SHOW_HIDDEN, show) }
    }

    fun loadBookmarks(context: Context): List<FmBookmark> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_BOOKMARKS, "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                FmBookmark(
                    label = o.optString("label"),
                    path = o.optString("path"),
                    isSaf = o.optBoolean("isSaf"),
                    isCloud = o.optBoolean("isCloud"),
                    chatId = o.optLong("chatId"),
                ).takeIf { it.label.isNotBlank() && it.path.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    fun toggleBookmark(context: Context, bookmark: FmBookmark): List<FmBookmark> {
        val current = loadBookmarks(context).toMutableList()
        val idx = current.indexOfFirst { it.path == bookmark.path }
        if (idx >= 0) current.removeAt(idx) else current.add(0, bookmark)
        val arr = JSONArray()
        current.take(40).forEach { b ->
            arr.put(
                JSONObject()
                    .put("label", b.label)
                    .put("path", b.path)
                    .put("isSaf", b.isSaf)
                    .put("isCloud", b.isCloud)
                    .put("chatId", b.chatId),
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putString(KEY_BOOKMARKS, arr.toString()) }
        return current
    }

    fun loadSafMounts(context: Context): List<FmSafMount> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_SAF_MOUNTS, "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                FmSafMount(o.optString("uri"), o.optString("label")).takeIf { it.uriString.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    fun addSafMount(context: Context, uri: Uri): List<FmSafMount> {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        val label = uri.lastPathSegment?.substringAfter(':')?.substringAfterLast('/').orEmpty().ifBlank { "Carpeta externa" }
        val current = loadSafMounts(context).filterNot { it.uriString == uri.toString() }.toMutableList()
        current.add(0, FmSafMount(uri.toString(), label))
        val arr = JSONArray()
        current.take(10).forEach { m -> arr.put(JSONObject().put("uri", m.uriString).put("label", m.displayName)) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putString(KEY_SAF_MOUNTS, arr.toString()) }
        return current
    }

    fun resolveSafTreeUri(uriStr: String): Uri? = runCatching { uriStr.toUri() }.getOrNull()
}
