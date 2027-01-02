package com.example.ui.viewmodel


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

import android.app.Application
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.example.data.image.ImageAlbum
import com.example.data.image.ImageGalleryTools
import com.example.data.image.ImageVaultConfig
import com.example.data.image.PngMetadataCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream

// Límite duro para leer un PNG al importar metadata. Evita OOM si el usuario
// elige un PNG gigante (foto de cámara sin recomprimir, > 20 MB).
internal const val MAX_PNG_METADATA_READ_BYTES = 20 * 1024 * 1024 // 20 MB

// Tamaño máximo de la imagen redimensionada antes de pasarla al modelo de visión.
// Con 768px el modelo recibe suficiente detalle y el bitmap ocupa ~0.9 MB en RGB_565.
internal const val VISION_MAX_DIM = 768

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
internal fun readUpTo(stream: InputStream, max: Int): ByteArray {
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
