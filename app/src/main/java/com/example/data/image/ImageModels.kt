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
    val livePreviewVersion: Int = 0,
    val latestResult: GeneratedImageRecord? = null,
    val errorText: String? = null,
)

const val DEFAULT_IMAGE_NEGATIVE_PROMPT =
    "text, watermark, logo, lowres, blurry, bad anatomy, bad hands, extra fingers, deformed, ugly"
