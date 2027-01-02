package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.graphics.scale
import androidx.lifecycle.viewModelScope
import com.example.data.image.ImageGalleryTools
import com.example.data.image.QueuedImageJob
import com.example.data.model.TextProcessing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.random.Random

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
