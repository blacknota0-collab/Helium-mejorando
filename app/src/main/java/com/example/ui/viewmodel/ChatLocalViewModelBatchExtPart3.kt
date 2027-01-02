package com.example.ui.viewmodel

import android.graphics.Bitmap
import androidx.lifecycle.viewModelScope
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageEditCodec
import com.example.data.image.ImageGenerationRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal suspend fun ChatLocalViewModel.createAndSaveContactSheetInternal(
    items: List<Pair<GeneratedImageRecord, String>>,
    columns: Int,
    title: String,
): GeneratedImageRecord? = withContext(Dispatchers.IO) {
    val decoded = mutableListOf<Pair<Bitmap, String>>()
    try {
        items.take(12).forEach { (rec, label) ->
    // Antes: decodeFile a full res (ARGB_8888). Con 12 imágenes de 512×512
    // = 12 MB en RAM. Ahora: decodeFileSampled con maxDim = 384 (los tiles
    // se redimensionan a 360px de todos modos) + RGB_565 → ~4x menos RAM.
    ImageEditCodec.decodeFileSampled(rec.file, maxDimension = 384)?.let { bmp ->
        decoded += bmp to label
    }
}
        if (decoded.size < 2) return@withContext null
        val sheet = ImageEditCodec.buildContactSheet(
            tiles = decoded,
            columns = columns,
            tileSize = 360,
            title = title,
        )
        val png = ImageEditCodec.encodePng(sheet)
        val first = items.first().first
        val fallbackModel = _uiState.value.imageStudio.models.firstOrNull() ?: return@withContext null
        val req = ImageGenerationRequest(
            model = fallbackModel,
            prompt = title.ifBlank { "Hoja de contactos (${items.size})" },
            negativePrompt = "",
            width = sheet.width,
            height = sheet.height,
            steps = first.steps,
            cfg = first.cfg,
            seed = first.seed,
        )
        val saved = imageRepo.saveGeneratedImage(png, req, first.seed, sheet.width, sheet.height, 0L)
        sheet.recycle()
        saved
    } catch (_: Throwable) {
        null
    } finally {
        decoded.forEach { it.first.recycle() }
    }
}

fun ChatLocalViewModel.createContactSheetFromRecords(records: List<GeneratedImageRecord>) {
    if (records.size < 2) {
        emitToast("Selecciona al menos 2 imágenes para crear la hoja")
        return
    }
    viewModelScope.launch {
        val labeled = records.take(9).map { rec ->
            rec to "CFG ${"%.1f".format(rec.cfg)} · ${rec.steps}p · s${rec.seed}"
        }
        val saved = createAndSaveContactSheetInternal(
            items = labeled,
            columns = 0,
            title = "Hoja de contactos (${labeled.size})",
        )
        if (saved != null) {
            val gallery = withContext(Dispatchers.IO) { imageRepo.loadGallery() }
            _uiState.update { cur -> cur.copy(imageStudio = cur.imageStudio.copy(gallery = gallery, latestResult = saved)) }
            emitToast("Hoja de contactos guardada en Galería")
        } else {
            emitToast("No se pudo crear la hoja (verifica tener un modelo importado)")
        }
    }
}
