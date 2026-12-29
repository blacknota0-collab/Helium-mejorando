package com.example.data.image

import androidx.compose.runtime.Immutable
import java.io.File

enum class ImageBackendType(val cliType: String, val badgeLabel: String) {
    SD15_NPU("sd15npu", "NPU · QNN"),
    SD15_CPU("sd15cpu", "CPU · MNN"),
}

@Immutable
data class LocalImageModel(
    val id: String,
    val name: String,
    val dir: File,
    val backend: ImageBackendType,
    val sizeBytes: Long,
    val hasImg2Img: Boolean,
    val patchResolutions: List<String>,
)

@Immutable
data class GeneratedImageRecord(
    val id: String,
    val file: File,
    val prompt: String,
    val negativePrompt: String,
    val modelName: String,
    val seed: Long,
    val steps: Int,
    val cfg: Float,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val timestamp: Long,
    val albumId: String? = null,
    val isInVault: Boolean = false,
    val parentRecordId: String? = null,
    val deletedAt: Long? = null,
    val autoTags: List<String> = emptyList(),
)

@Immutable
data class ImageAlbum(
    val id: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Immutable
data class ImageVaultConfig(
    val pinHash: String? = null,
    val useDeviceLock: Boolean = true,
) {
    val isConfigured: Boolean get() = !pinHash.isNullOrBlank()
}

data class ImageGenerationRequest(
    val model: LocalImageModel,
    val prompt: String,
    val negativePrompt: String,
    val width: Int = 512,
    val height: Int = 512,
    val steps: Int = 20,
    val cfg: Float = 7.5f,
    val seed: Long = -1L,
    val showDiffusionProcess: Boolean = true,
    val showDiffusionStride: Int = 2,
    val inputImagePng: ByteArray? = null,
    val denoiseStrength: Float = 0.65f,
    val parentRecordId: String? = null,
    val albumId: String? = null,
)

@Immutable
data class QueuedImageJob(
    val id: String,
    val modelId: String,
    val modelName: String,
    val prompt: String,
    val negativePrompt: String,
    val width: Int,
    val height: Int,
    val steps: Int,
    val cfg: Float,
    val seed: Long,
    val label: String = "",
    val matrixGroupId: String? = null,
    val matrixColumns: Int = 0,
    val matrixTitle: String = "",
    val parentRecordId: String? = null,
)

@Immutable
data class ThermalSnapshot(
    val statusLevel: Int = 0,
    val batteryTempC: Float? = null,
    val shouldPause: Boolean = false,
    val label: String = "Normal",
    val isCharging: Boolean = false,
    val batteryLevelPct: Int? = null,
    val thermalHeadroom: Float? = null,
)

@Immutable
data class ImageRuntimeStatus(
    val isBinaryPresent: Boolean,
    val qnnLibsCount: Int,
    val isServerRunning: Boolean,
    val loadedModelId: String?,
    val lastError: String? = null,
)

@Immutable
data class ImagePreset(
    val id: String,
    val name: String,
    val modelId: String?,
    val prompt: String,
    val negativePrompt: String,
    val styles: Set<String> = emptySet(),
    val steps: Int = 20,
    val cfg: Float = 7.5f,
    val width: Int = 512,
    val height: Int = 512,
    val seed: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Immutable
data class SavedSeedEntry(
    val id: String,
    val name: String,
    val seed: Long,
    val modelName: String,
    val promptSnippet: String,
    val previewFilePath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Immutable
data class ModelProfileMeta(
    val modelId: String,
    val notes: String = "",
    val recommendedSteps: Int? = null,
    val recommendedCfg: Float? = null,
    val avgSecPerStep: Float? = null,
    val sampleCount: Int = 0,
    val lastDurationMs: Long? = null,
    val previewFilePath: String? = null,
)

@Immutable
data class PromptSnapshot(
    val prompt: String,
    val negativePrompt: String,
)

@Immutable
data class ImageStudioState(
    val models: List<LocalImageModel> = emptyList(),
    val selectedModelId: String? = null,
    val gallery: List<GeneratedImageRecord> = emptyList(),
    val trash: List<GeneratedImageRecord> = emptyList(),
    val albums: List<ImageAlbum> = emptyList(),
    val vaultConfig: ImageVaultConfig = ImageVaultConfig(),
    val vaultUnlocked: Boolean = false,
    val activeAlbumFilter: String? = null,
    val showVaultOnly: Boolean = false,
    val gallerySearchQuery: String = "",
    val galleryTagFilter: String? = null,
    val stripMetadataOnShare: Boolean = true,
    val pendingParentRecordId: String? = null,
    val lastTrashedBatch: List<GeneratedImageRecord> = emptyList(),
    val presets: List<ImagePreset> = emptyList(),
    val savedSeeds: List<SavedSeedEntry> = emptyList(),
    val modelProfiles: Map<String, ModelProfileMeta> = emptyMap(),
    val runtime: ImageRuntimeStatus = ImageRuntimeStatus(
        isBinaryPresent = false,
        qnnLibsCount = 0,
        isServerRunning = false,
        loadedModelId = null,
    ),
    val prompt: String = "",
    val negativePrompt: String = DEFAULT_IMAGE_NEGATIVE_PROMPT,
    val originalIdeaEs: String = "",
    val selectedStyles: Set<String> = emptySet(),
    val steps: Int = 20,
    val cfg: Float = 7.5f,
    val seedText: String = "",
    val seedLocked: Boolean = false,
    val width: Int = 512,
    val height: Int = 512,
    val batchCount: Int = 1,
    val showLivePreview: Boolean = true,
    val promptUndoStack: List<PromptSnapshot> = emptyList(),
    val promptRedoStack: List<PromptSnapshot> = emptyList(),
    val pendingQueue: List<QueuedImageJob> = emptyList(),
    val batchCurrentIndex: Int = 0,
    val batchTotalCount: Int = 0,
    val isThermalPaused: Boolean = false,
    val autoThermalGuard: Boolean = true,
    val thermalSnapshot: ThermalSnapshot = ThermalSnapshot(),
    val isGenerating: Boolean = false,
    val isImportingModel: Boolean = false,
    val importStatusText: String = "",
    val progressStep: Int = 0,
    val progressTotalSteps: Int = 0,
    val statusText: String = "",
    val livePreviewBytes: ByteArray? = null,
    val latestResult: GeneratedImageRecord? = null,
    val errorText: String? = null,
)

const val DEFAULT_IMAGE_NEGATIVE_PROMPT =
    "text, watermark, logo, lowres, blurry, bad anatomy, bad hands, extra fingers, deformed, ugly"

/**
 * Converts Base64-decoded image payloads from xororz/local-dream v2.8.1 SSE streams.
 * The backend sends raw packed RGB24 (width * height * 3) bytes instead of PNG files.
 *
 * OPTIMIZADO para reducir RAM/GC:
 * - Reutiliza un buffer IntArray (scratch) entre frames de preview del mismo tamaño.
 * - Evita crear listas temporales en el caso habitual (widthHint/heightHint válidos).
 * - El Bitmap creado se recicla siempre tras comprimir a PNG.
 */
object ImagePixelCodec {

    // Buffer reutilizable para decodificación de previews. Se crece solo cuando hace falta.
    // No es thread-safe; el motor SSE llama desde un único hilo de lectura.
    @Volatile private var scratchPixels: IntArray? = null

    fun isEncodedImage(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val isPng = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        if (isPng) return true
        val isJpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        if (isJpeg) return true
        val isWebp = bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
        return isWebp
    }

    fun toBitmap(
        raw: ByteArray,
        widthHint: Int = 0,
        heightHint: Int = 0,
        channelsHint: Int = 3,
    ): android.graphics.Bitmap? {
        if (raw.isEmpty()) return null
        if (isEncodedImage(raw)) {
            return runCatching { android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.size) }.getOrNull()
        }

        val ch = if (channelsHint == 3 || channelsHint == 4 || channelsHint == 1) channelsHint else 3

        // Camino rápido: hints válidos y coinciden con el tamaño real.
        if (widthHint > 0 && heightHint > 0) {
            val expected = widthHint * heightHint * ch
            if (expected == raw.size) {
                return decodePackedPixels(raw, widthHint, heightHint, ch)
            }
        }

        // Fallback: intentar canales 3 y 4 (1 ya cubierto por ch). Evita list allocations.
        if (raw.size % 3 == 0) {
            val pixels = raw.size / 3
            val side = isqrt(pixels)
            if (side > 0 && side * side == pixels) {
                return decodePackedPixels(raw, side, side, 3)
            }
        }
        if (ch != 4 && raw.size % 4 == 0) {
            val pixels = raw.size / 4
            val side = isqrt(pixels)
            if (side > 0 && side * side == pixels) {
                return decodePackedPixels(raw, side, side, 4)
            }
        }
        return null
    }

    private fun isqrt(n: Int): Int {
        if (n <= 0) return 0
        var x = n
        var y = (x + 1) ushr 1
        while (y < x) {
            x = y
            y = (x + n / x) ushr 1
        }
        return x
    }

    private fun acquireScratch(pixelCount: Int): IntArray {
        val current = scratchPixels
        if (current != null && current.size >= pixelCount) return current
        val fresh = IntArray(pixelCount)
        scratchPixels = fresh
        return fresh
    }

    private fun decodePackedPixels(
        raw: ByteArray,
        width: Int,
        height: Int,
        channels: Int,
    ): android.graphics.Bitmap? = runCatching {
        val pixelCount = width * height
        val argb = acquireScratch(pixelCount)
        when (channels) {
            3 -> {
                var i = 0
                var p = 0
                val maxBytes = raw.size - 2
                while (p < pixelCount && i < maxBytes) {
                    val r = raw[i].toInt() and 0xFF
                    val g = raw[i + 1].toInt() and 0xFF
                    val b = raw[i + 2].toInt() and 0xFF
                    argb[p++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    i += 3
                }
            }
            4 -> {
                var i = 0
                var p = 0
                val maxBytes = raw.size - 3
                while (p < pixelCount && i < maxBytes) {
                    val r = raw[i].toInt() and 0xFF
                    val g = raw[i + 1].toInt() and 0xFF
                    val b = raw[i + 2].toInt() and 0xFF
                    val a = raw[i + 3].toInt() and 0xFF
                    argb[p++] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    i += 4
                }
            }
            else -> {
                var p = 0
                while (p < pixelCount && p < raw.size) {
                    val v = raw[p].toInt() and 0xFF
                    argb[p] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                    p++
                }
            }
        }
        // createBitmap copia el IntArray internamente; el scratch queda libre para reusar.
        android.graphics.Bitmap.createBitmap(argb, width, height, android.graphics.Bitmap.Config.ARGB_8888)
    }.getOrNull()

    fun toPngBytes(
        raw: ByteArray,
        widthHint: Int = 0,
        heightHint: Int = 0,
        channelsHint: Int = 3,
    ): ByteArray? {
        if (isEncodedImage(raw)) return raw
        val bmp = toBitmap(raw, widthHint, heightHint, channelsHint) ?: return null
        return try {
            java.io.ByteArrayOutputStream().use { out ->
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
        } finally {
            bmp.recycle()
        }
    }

    /** Llamar al terminar la generación para liberar el buffer reutilizable. */
    fun releaseScratch() {
        scratchPixels = null
    }
}