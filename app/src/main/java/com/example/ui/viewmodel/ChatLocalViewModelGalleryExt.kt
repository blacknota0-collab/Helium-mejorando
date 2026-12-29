package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.graphics.scale
import androidx.lifecycle.viewModelScope
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageAlbum
import com.example.data.image.ImageGalleryTools
import com.example.data.image.ImageVaultConfig
import com.example.data.image.PngMetadataCodec
import com.example.data.image.QueuedImageJob
import com.example.data.model.TextProcessing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.random.Random

/**
 * Tanda 4 extensions on ChatLocalViewModel:
 * - Local Albums CRUD & assignment
 * - 30-day Trash restore / undo / empty
 * - Private Vault (SHA-256 PIN + device credential option)
 * - Gallery PNG -> WebP batch compressor
 * - Embedded PNG metadata reader (Share/Import)
 * - Local Vision (E2B/E4B) Image -> SD 1.5 prompt
 * - Storyboard batch builder & Visual Study Card formatter
 */

// Límite duro para leer un PNG al importar metadata. Evita OOM si el usuario
// elige un PNG gigante (foto de cámara sin recomprimir, > 20 MB).
private const val MAX_PNG_METADATA_READ_BYTES = 20 * 1024 * 1024 // 20 MB

// Tamaño máximo de la imagen redimensionada antes de pasarla al modelo de visión.
// Con 768px el modelo recibe suficiente detalle y el bitmap ocupa ~0.9 MB en RGB_565.
private const val VISION_MAX_DIM = 768

// ---------- Albums ----------
fun ChatLocalViewModel.createImageAlbum(name: String) {
    val clean = name.trim().take(36)
    if (clean.isEmpty()) return
    viewModelScope.launch {
        val next = withContext(Dispatchers.IO) {
            val cur = imageStore.loadAlbums()
            val added = ImageAlbum(id = "alb_${System.currentTimeMillis()}", name = clean)
            val updated = (cur + added).sortedBy { it.name.lowercase() }
            imageStore.saveAlbums(updated)
            updated
        }
        _uiState.update { it.copy(imageStudio = it.imageStudio.copy(albums = next)) }
        emitToast("Álbum «$clean» creado")
    }
}

fun ChatLocalViewModel.deleteImageAlbum(albumId: String) {
    viewModelScope.launch {
        val (albums, gallery) = withContext(Dispatchers.IO) {
            val updated = imageStore.loadAlbums().filterNot { it.id == albumId }
            imageStore.saveAlbums(updated)
            imageRepo.clearAlbumReferences(albumId)
            updated to imageRepo.loadGallery()
        }
        _uiState.update { cur ->
            val s = cur.imageStudio
            cur.copy(
                imageStudio = s.copy(
                    albums = albums,
                    gallery = gallery,
                    activeAlbumFilter = s.activeAlbumFilter?.takeUnless { it == albumId },
                ),
            )
        }
        emitToast("Álbum eliminado (imágenes conservadas)")
    }
}

fun ChatLocalViewModel.assignImagesToAlbum(recordIds: Set<String>, albumId: String?) {
    if (recordIds.isEmpty()) return
    viewModelScope.launch {
        val gallery = withContext(Dispatchers.IO) {
            imageRepo.assignAlbum(recordIds, albumId)
            imageRepo.loadGallery()
        }
        _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(gallery = gallery)) }
        emitToast(if (albumId == null) "Quitadas de álbum" else "Movidas al álbum")
    }
}

// ---------- 30-day Trash & Undo ----------
fun ChatLocalViewModel.undoLastTrash() {
    val batch = _uiState.value.imageStudio.lastTrashedBatch
    if (batch.isEmpty()) return
    restoreTrashedImages(batch.mapTo(mutableSetOf()) { it.id })
}

fun ChatLocalViewModel.restoreTrashedImages(recordIds: Set<String>) {
    if (recordIds.isEmpty()) return
    viewModelScope.launch {
        val (gallery, trash) = withContext(Dispatchers.IO) {
            imageRepo.restoreImages(recordIds)
            imageRepo.loadGallery() to imageRepo.loadTrash()
        }
        _uiState.update { cur ->
            cur.copy(
                imageStudio = cur.imageStudio.copy(
                    gallery = gallery,
                    trash = trash,
                    lastTrashedBatch = emptyList(),
                ),
            )
        }
        emitToast(if (recordIds.size == 1) "Imagen restaurada" else "${recordIds.size} imágenes restauradas")
    }
}

fun ChatLocalViewModel.emptyImageTrash() {
    viewModelScope.launch {
        withContext(Dispatchers.IO) { imageRepo.emptyTrash() }
        _uiState.update { cur ->
            cur.copy(
                imageStudio = cur.imageStudio.copy(
                    trash = emptyList(),
                    lastTrashedBatch = emptyList(),
                ),
            )
        }
        emitToast("Papelera vaciada")
    }
}

// ---------- Private Vault ----------
fun ChatLocalViewModel.setupVaultPin(pin: String, useDeviceLock: Boolean) {
    if (pin.length < 4) {
        emitToast("Usa un PIN de al menos 4 dígitos")
        return
    }
    viewModelScope.launch {
        val cfg = ImageVaultConfig(pinHash = ImageGalleryTools.hashPin(pin), useDeviceLock = useDeviceLock)
        withContext(Dispatchers.IO) { imageStore.saveVaultConfig(cfg) }
        _uiState.update { cur ->
            cur.copy(imageStudio = cur.imageStudio.copy(vaultConfig = cfg, vaultUnlocked = true))
        }
        emitToast("Bóveda privada activada")
    }
}

fun ChatLocalViewModel.unlockVaultWithPin(pin: String): Boolean {
    val ok = ImageGalleryTools.verifyPin(pin, _uiState.value.imageStudio.vaultConfig.pinHash)
    if (ok) {
        _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(vaultUnlocked = true, showVaultOnly = true)) }
        emitToast("Bóveda desbloqueada")
    } else {
        emitToast("PIN incorrecto")
    }
    return ok
}

fun ChatLocalViewModel.markVaultUnlockedFromDevice() {
    _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(vaultUnlocked = true, showVaultOnly = true)) }
    emitToast("Bóveda desbloqueada")
}

fun ChatLocalViewModel.lockVault() {
    _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(vaultUnlocked = false, showVaultOnly = false)) }
    emitToast("Bóveda bloqueada")
}

fun ChatLocalViewModel.setImagesInVault(recordIds: Set<String>, inVault: Boolean) {
    if (recordIds.isEmpty()) return
    viewModelScope.launch {
        val gallery = withContext(Dispatchers.IO) {
            imageRepo.setVaultFlag(recordIds, inVault)
            imageRepo.loadGallery()
        }
        _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(gallery = gallery)) }
        emitToast(
            when {
                inVault && recordIds.size == 1 -> "Movida a Bóveda privada"
                inVault -> "${recordIds.size} movidas a Bóveda privada"
                recordIds.size == 1 -> "Quitada de Bóveda"
                else -> "${recordIds.size} quitadas de Bóveda"
            },
        )
    }
}

// ---------- Gallery PNG -> WebP Compressor ----------
fun ChatLocalViewModel.compressGalleryToWebP() {
    viewModelScope.launch {
        emitToast("Optimizando PNG a WebP…")
        val (count, savedBytes) = withContext(Dispatchers.IO) {
            imageRepo.compressPngGalleryToWebP(quality = 88)
        }
        if (count > 0) {
            val gallery = withContext(Dispatchers.IO) { imageRepo.loadGallery() }
            _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(gallery = gallery)) }
            val savedMb = savedBytes / (1024f * 1024f)
            emitToast("Optimizadas $count imágenes (${"%.1f".format(savedMb)} MB ahorrados)")
        } else {
            emitToast("No hay PNG pendientes por comprimir")
        }
    }
}

// ---------- Import / Read Embedded PNG Metadata ----------
fun ChatLocalViewModel.importPromptFromPngUri(uri: Uri) {
    val app = getApplication<Application>()
    viewModelScope.launch {
        val parsed = withContext(Dispatchers.IO) {
            runCatching {
                // Leemos con un tope duro para evitar OOM si el PNG es gigante.
                val bytes = app.contentResolver.openInputStream(uri)?.use { stream ->
                    readUpTo(stream, MAX_PNG_METADATA_READ_BYTES)
                } ?: return@runCatching null
                if (bytes.isEmpty()) return@runCatching null
                val raw = PngMetadataCodec.readParameters(bytes) ?: return@runCatching null
                PngMetadataCodec.parseParameters(raw)
            }.getOrNull()
        }
        if (parsed == null || parsed.prompt.isBlank()) {
            emitToast("Ese PNG no contiene metadatos de generación")
            return@launch
        }
        pushPromptUndoSnapshot()
        _uiState.update { cur ->
            val s = cur.imageStudio
            val matchedModel = parsed.modelName?.let { mn ->
                s.models.firstOrNull { it.name.equals(mn, ignoreCase = true) || mn.lowercase() in it.name.lowercase() }?.id
            } ?: s.selectedModelId
            cur.copy(
                imageStudio = s.copy(
                    prompt = parsed.prompt,
                    negativePrompt = parsed.negativePrompt.ifBlank { s.negativePrompt },
                    steps = parsed.steps ?: s.steps,
                    cfg = parsed.cfg ?: s.cfg,
                    seedText = parsed.seed?.takeIf { it >= 0 }?.toString() ?: s.seedText,
                    seedLocked = parsed.seed != null && parsed.seed >= 0,
                    selectedModelId = matchedModel,
                    errorText = null,
                ),
            )
        }
        emitToast("Prompt y ajustes importados del PNG")
    }
}

/**
 * Lee hasta `max` bytes de un InputStream sin cargar más allá.
 * Devuelve un ByteArray vacío si el stream es nulo o no hay datos.
 */
private fun readUpTo(stream: InputStream, max: Int): ByteArray {
    val buffer = java.io.ByteArrayOutputStream(minOf(max, 4096))
    val chunk = ByteArray(8192)
    var total = 0
    while (true) {
        val n = stream.read(chunk)
        if (n <= 0) break
        val take = minOf(n, max - total)
        if (take > 0) {
            buffer.write(chunk, 0, take)
            total += take
        }
        if (total >= max) break
    }
    return buffer.toByteArray()
}

// ---------- Local Vision (E2B / E4B) Image -> Prompt ----------
fun ChatLocalViewModel.describeImageToStudioPrompt(uri: Uri) {
    if (!engine.isModelPresent) {
        emitToast("Primero carga un modelo Gemma multimodal en Tú → Modelos")
        return
    }
    val app = getApplication<Application>()
    viewModelScope.launch {
        emitToast("Analizando imagen con Gemma local…")
        imageEngine.stopServer()
        val tempImg = withContext(Dispatchers.IO) {
            runCatching {
                // Decode sampled directo a ~768px con RGB_565: evita decodificar
                // la foto de cámara a full res (4000×3000 = 12 MB en ARGB_8888)
                // y luego redimensionarla. Con sampleSize + RGB_565, pico ~0.9 MB.
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= VISION_MAX_DIM) {
                    sample *= 2
                }
                val decoded = BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.RGB_565
                    },
                ) ?: return@runCatching null

                // Ya viene con tamaño ≤ ~VISION_MAX_DIM*2. Si sigue siendo más grande
                // que VISION_MAX_DIM, reescalamos (raro, solo si inSampleSize no fue suficiente).
                val maxSide = maxOf(decoded.width, decoded.height)
                val scaled = if (maxSide > VISION_MAX_DIM) {
                    val scale = VISION_MAX_DIM.toFloat() / maxSide
                    val w = (decoded.width * scale).toInt().coerceAtLeast(1)
                    val h = (decoded.height * scale).toInt().coerceAtLeast(1)
                    decoded.scale(w, h)
                } else decoded

                val outFile = File(app.cacheDir, "vision_prompt_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                }
                if (scaled != decoded) scaled.recycle()
                decoded.recycle()
                outFile
            }.getOrNull()
        }
        if (tempImg == null) {
            emitToast("No se pudo leer la imagen seleccionada")
            return@launch
        }
        val slot = if (engine.isProPresent) com.example.data.model.ModelSlot.PRO else com.example.data.model.ModelSlot.FAST
        val maxTok = if (slot == com.example.data.model.ModelSlot.PRO) {
            _uiState.value.settings.proContextTokens
        } else {
            _uiState.value.settings.fastContextTokens
        }
        try {
            pushPromptUndoSnapshot()
            val raw = engine.runSingleTurn(
                slot = slot,
                maxTokens = maxTok,
                prompt = "Describe this image as a concise Stable Diffusion 1.5 prompt. Output ONE line of short English tags separated by commas (subject, clothing, hair, accessories, pose, lighting, background, style). Maximum 28 tags. No explanations.",
                systemInstruction = "You are a precise image-to-prompt tagger. Reply only with comma-separated English SD tags.",
                temperature = 0.25,
                imageFile = tempImg,
                onChunk = {},
                onStatus = {},
            )
            val cleaned = TextProcessing.trimPromptTokens(
                (raw.lines().firstOrNull { it.contains(',') } ?: raw)
                    .substringAfter(':')
                    .trim(' ', '"', '*', '.'),
            )
            if (cleaned.isNotBlank()) {
                _uiState.update { cur ->
                    cur.copy(imageStudio = cur.imageStudio.copy(prompt = cleaned, errorText = null))
                }
                emitToast("Prompt extraído de la imagen")
            } else {
                emitToast("El modelo no devolvió etiquetas")
            }
        } catch (e: Throwable) {
            emitToast("Error de visión local: ${e.message?.take(90) ?: "no compatible"}")
        } finally {
            runCatching { tempImg.delete() }
        }
    }
}

// ---------- Storyboard & Visual Study Card ----------
fun ChatLocalViewModel.launchStoryboard(storyText: String, styleSuffix: String, keepSameSeed: Boolean) {
    val studio = _uiState.value.imageStudio
    val model = studio.models.firstOrNull { it.id == studio.selectedModelId }
    if (model == null) {
        emitToast("Primero importa un modelo .zip compatible")
        return
    }
    val scenes = ImageGalleryTools.splitStoryIntoScenes(storyText, styleSuffix)
    if (scenes.isEmpty()) {
        emitToast("Escribe o pega al menos una frase para el storyboard")
        return
    }
    val stamp = System.currentTimeMillis()
    val sharedSeed = if (keepSameSeed) {
        studio.seedText.toLongOrNull() ?: Random.nextLong(100_000L, 9_999_999L)
    } else null

    val jobs = scenes.mapIndexed { idx, prompt ->
        val seed = sharedSeed ?: Random.nextLong(1, Int.MAX_VALUE.toLong())
        QueuedImageJob(
            id = "story_${stamp}_$idx",
            modelId = model.id,
            modelName = model.name,
            prompt = prompt,
            negativePrompt = studio.negativePrompt.trim(),
            width = studio.width,
            height = studio.height,
            steps = studio.steps,
            cfg = studio.cfg,
            seed = seed,
            label = "Escena ${idx + 1}/${scenes.size}",
            matrixGroupId = "storyboard_$stamp",
            matrixColumns = if (scenes.size <= 2) scenes.size else 2,
            matrixTitle = "Storyboard (${scenes.size} escenas)",
        )
    }
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(pendingQueue = cur.imageStudio.pendingQueue + jobs, errorText = null))
    }
    emitToast("Storyboard en cola (${jobs.size} escenas + hoja)")
    if (!studio.isGenerating) processImageQueue()
}

fun ChatLocalViewModel.applyStudyCardPrompt(topic: String, detail: String) {
    pushPromptUndoSnapshot()
    val prompt = ImageGalleryTools.buildStudyCardPrompt(topic, detail)
    _uiState.update { cur ->
        cur.copy(imageStudio = cur.imageStudio.copy(prompt = prompt, errorText = null))
    }
    emitToast("Prompt de ficha visual listo")
}
