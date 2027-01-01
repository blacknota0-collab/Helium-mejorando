package com.example.ui.screens.imagestudio

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.image.ExportImageFormat
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageEditCodec
import com.example.data.image.ImageGalleryTools
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Tamaño de decodificación para el visor principal. 1024px cubre pantallas xxhdpi
// con margen para zoom 2.4x sin pixelar demasiado. Con RGB_565, un bitmap
// 1024×1024 pasa de ~4 MB (ARGB_8888) a ~2 MB.
private const val PRO_VIEWER_DECODE_PX = 1024
// Tamaño de decodificación para los thumbs del árbol de evolución (56dp → 120px).
private const val LINEAGE_THUMB_DECODE_PX = 120

private const val SHARPEN_AGSL_SHADER = """
    uniform shader image;
    uniform float amount;
    half4 main(float2 coord) {
        half4 c = image.eval(coord);
        half4 n = image.eval(coord + float2(0.0, -1.0));
        half4 s = image.eval(coord + float2(0.0,  1.0));
        half4 e = image.eval(coord + float2( 1.0, 0.0));
        half4 w = image.eval(coord + float2(-1.0, 0.0));
        half3 sharp = c.rgb * (1.0 + 4.0 * amount) - (n.rgb + s.rgb + e.rgb + w.rgb) * amount;
        return half4(clamp(sharp, half3(0.0), half3(1.0)), c.a);
    }
"""

/**
 * Upgraded zoomable viewer with:
 * - Pinch-to-zoom & pan (double-tap reset)
 * - Prev/Next navigation across gallery
 * - Before/After split slider comparison
 * - 2× Upscale, Hires Fix, Quick Photo Editor, Wallpaper
 */
@Composable
fun ProImageDetailDialog(
    record: GeneratedImageRecord,
    gallery: List<GeneratedImageRecord>,
    hasVaeEncoderModel: Boolean,
    onSelectRecord: (GeneratedImageRecord) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onReusePrompt: () -> Unit,
    onUpscale2x: () -> Unit,
    onHiresFix: () -> Unit,
    onApplyWallpaper: () -> Unit,
    onOpenQuickEditor: () -> Unit,
    onMoveToAlbum: () -> Unit,
    onToggleVault: () -> Unit,
    onSendToChat: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val extra = LocalChatColors.current
    val fmt = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.forLanguageTag("es")) }

    // Memoizado por record.id + gallery. Antes `indexOfFirst` era O(n) en cada
    // recomposición del dialog (y el dialog se recompone con zoom, pan, slider, etc.).
    val currentIdx = remember(record.id, gallery) {
        gallery.indexOfFirst { it.id == record.id }
    }
    val prevRecord = remember(currentIdx, gallery) {
        if (currentIdx > 0) gallery[currentIdx - 1] else null
    }
    val nextRecord = remember(currentIdx, gallery) {
        if (currentIdx >= 0 && currentIdx < gallery.lastIndex) gallery[currentIdx + 1] else null
    }
    val compareCandidate = remember(nextRecord, prevRecord) { nextRecord ?: prevRecord }

    var zoom by remember(record.id) { mutableFloatStateOf(1f) }
    var pan by remember(record.id) { mutableStateOf(Offset.Zero) }
    var viewerSize by remember(record.id) { mutableStateOf(IntSize.Zero) }
    var compareMode by remember(record.id) { mutableStateOf(false) }
    var splitRatio by remember(record.id) { mutableFloatStateOf(0.5f) }

    // `resolveLineage` hace associateBy + filter O(n). Memoizado por record + gallery.
    val (ancestors, children) = remember(record, gallery) {
        ImageGalleryTools.resolveLineage(record, gallery)
    }
    // Memoizamos la concatenación (antes se creaba una lista nueva cada recomposición).
    val allLineage = remember(ancestors, children) { ancestors + children }
    val tags = remember(record) {
        record.autoTags.ifEmpty {
            ImageGalleryTools.extractAutoTags(record.prompt, record.modelName, record.width, record.height)
        }
    }

    // ImageRequest memoizado para las 3 AsyncImage principales (current, compareCandidate, single).
    // Antes se construía el ImageRequest en cada recomposición del dialog.
    // RGB_565 + size(1024) reduce ~50% la RAM del bitmap decodificado.
    val currentReq = remember(record.file.absolutePath, record.file.lastModified()) {
        ImageRequest.Builder(context)
            .data(record.file)
            .size(PRO_VIEWER_DECODE_PX)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .memoryCacheKey("pro_current_${record.id}_${record.file.lastModified()}")
            .crossfade(true)
            .build()
    }
    val compareReq = remember(compareCandidate?.file?.absolutePath, compareCandidate?.file?.lastModified()) {
        compareCandidate?.let { cand ->
            ImageRequest.Builder(context)
                .data(cand.file)
                .size(PRO_VIEWER_DECODE_PX)
                .bitmapConfig(Bitmap.Config.RGB_565)
                .memoryCacheKey("pro_compare_${cand.id}_${cand.file.lastModified()}")
                .crossfade(true)
                .build()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    record.modelName,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (prevRecord != null) {
                    IconButton(onClick = { onSelectRecord(prevRecord) }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Anterior")
                    }
                }
                if (nextRecord != null) {
                    IconButton(onClick = { onSelectRecord(nextRecord) }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Siguiente")
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.common_close))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                        .clipToBounds()
                        .onSizeChanged { viewerSize = it }
                        .pointerInput(record.id, compareMode) {
                            if (!compareMode) {
                                detectTapGestures(onDoubleTap = {
                                    if (zoom > 1.2f) {
                                        zoom = 1f
                                        pan = Offset.Zero
                                    } else {
                                        zoom = 2.4f
                                    }
                                })
                            }
                        }
                        .pointerInput(record.id, compareMode) {
                            if (!compareMode) {
                                detectTransformGestures { _, panChange, zoomChange, _ ->
                                    val nextZoom = (zoom * zoomChange).coerceIn(1f, 4f)
                                    zoom = nextZoom
                                    if (nextZoom > 1.01f) {
                                        val maxPanX = (viewerSize.width * (nextZoom - 1f)) / 2f
                                        val maxPanY = (viewerSize.height * (nextZoom - 1f)) / 2f
                                        pan = Offset(
                                            x = (pan.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                            y = (pan.y + panChange.y).coerceIn(-maxPanY, maxPanY),
                                        )
                                    } else {
                                        pan = Offset.Zero
                                    }
                                }
                            }
                        },
                ) {
                    if (compareMode && compareCandidate != null && compareReq != null) {
                        // Underlying "Before" image
                        AsyncImage(
                            model = compareReq,
                            contentDescription = "Comparación",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        // Clipped "Current" image overlay
                        AsyncImage(
                            model = currentReq,
                            contentDescription = record.prompt,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    clipRect(right = size.width * splitRatio) {
                                        this@drawWithContent.drawContent()
                                    }
                                },
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) { Text("Actual", color = Color.White, style = MaterialTheme.typography.labelSmall) }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) { Text("Otra", color = Color.White, style = MaterialTheme.typography.labelSmall) }
                    } else {
                        AsyncImage(
                            model = currentReq,
                            contentDescription = record.prompt,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = zoom,
                                    scaleY = zoom,
                                    translationX = pan.x,
                                    translationY = pan.y,
                                ),
                        )
                    }
                }

                if (compareMode && compareCandidate != null) {
                    Slider(
                        value = splitRatio,
                        onValueChange = { splitRatio = it },
                        colors = SliderDefaults.colors(thumbColor = extra.accent, activeTrackColor = extra.accent),
                    )
                }

                if (record.prompt.isNotBlank()) {
                    Text(record.prompt, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "${fmt.format(Date(record.timestamp))} · ${record.width}×${record.height} · ${record.steps} pasos · CFG ${"%.1f".format(record.cfg)} · semilla ${record.seed}",
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.mutedText,
                )

                // Tools row (Compare, Upscale 2x, Hires Fix, Quick Editor, Wallpaper)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (compareCandidate != null) {
                        AssistChip(
                            onClick = { compareMode = !compareMode },
                            label = { Text(if (compareMode) "Ver sola" else "Comparar") },
                            leadingIcon = { Icon(Icons.Outlined.Compare, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        )
                    }
                    AssistChip(
                        onClick = onUpscale2x,
                        label = { Text("Reescalar 2×") },
                        leadingIcon = { Icon(Icons.Outlined.AspectRatio, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    if (hasVaeEncoderModel) {
                        AssistChip(
                            onClick = onHiresFix,
                            label = { Text("Hires Fix") },
                            leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        )
                    }
                    AssistChip(
                        onClick = onOpenQuickEditor,
                        label = { Text("Ajustes / WebP") },
                        leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    AssistChip(
                        onClick = onApplyWallpaper,
                        label = { Text("Fondo") },
                        leadingIcon = { Icon(Icons.Outlined.Wallpaper, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    AssistChip(
                        onClick = onMoveToAlbum,
                        label = { Text("Álbum") },
                        leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    AssistChip(
                        onClick = onToggleVault,
                        label = { Text(if (record.isInVault) "Sacar bóveda" else "Bóveda") },
                        leadingIcon = {
                            Icon(
                                if (record.isInVault) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }

                if (tags.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        tags.forEach { tag ->
                            key(tag) {
                                Text(
                                    "#$tag",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extra.accent,
                                    modifier = Modifier
                                        .background(extra.accentSoft, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }

                // Evolution / Fork lineage strip
                if (allLineage.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Árbol de evolución (${ancestors.size} origen · ${children.size} derivadas)",
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.mutedText,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            allLineage.forEach { node ->
                                key(node.id) {
                                    val isParent = node in ancestors
                                    // ImageRequest memoizado para el thumb del lineage.
                                    val nodeReq = remember(node.file.absolutePath, node.file.lastModified()) {
                                        ImageRequest.Builder(context)
                                            .data(node.file)
                                            .size(LINEAGE_THUMB_DECODE_PX)
                                            .bitmapConfig(Bitmap.Config.RGB_565)
                                            .memoryCacheKey("lineage_${node.id}_${node.file.lastModified()}")
                                            .crossfade(true)
                                            .build()
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)),
                                    ) {
                                        IconButton(onClick = { onSelectRecord(node) }, modifier = Modifier.size(56.dp)) {
                                            AsyncImage(
                                                model = nodeReq,
                                                contentDescription = if (isParent) "Origen" else "Derivada",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                                            )
                                        }
                                        Text(
                                            if (isParent) "Origen" else "Fork",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extra.accent,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Classic action icon row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    IconButton(onClick = onSave) {
                        Icon(Icons.Outlined.Download, contentDescription = "Guardar")
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Outlined.Share, contentDescription = "Compartir")
                    }
                    IconButton(onClick = {
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("prompt", record.prompt))
                        Toast.makeText(context, "Prompt copiado", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar prompt")
                    }
                    IconButton(onClick = onSendToChat) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Enviar al chat", tint = extra.accent)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Borrar", tint = StatusError)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onReusePrompt,
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
            ) { Text(stringResource(R.string.common_reuse)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
        },
    )
}

@Composable
fun QuickImageEditorDialog(
    record: GeneratedImageRecord,
    onDismiss: () -> Unit,
    onExport: (Bitmap, ExportImageFormat, Int) -> Unit,
) {
    val extra = LocalChatColors.current
    // Memoizado por absolutePath + lastModified. Antes `remember(record.file)`
    // se invalidaba si `record.file` cambiaba de referencia (aunque fuera el mismo archivo).
    val baseBitmap = remember(record.file.absolutePath, record.file.lastModified()) {
        ImageEditCodec.decodeFile(record.file)
    }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var saturation by remember { mutableFloatStateOf(1f) }
    var sharpness by remember { mutableFloatStateOf(0f) }
    var rotation by remember { mutableIntStateOf(0) }
    var format by remember { mutableStateOf(ExportImageFormat.WEBP) }

    // On Android 13+ (API 33+), sharpness runs purely on GPU via AGSL RuntimeShader
    // with zero CPU bitmap allocations. Older APIs fall back to applyQuickAdjustments.
    val supportsAgslSharpen = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val agslShader = remember(supportsAgslSharpen) {
        if (supportsAgslSharpen) runCatching { RuntimeShader(SHARPEN_AGSL_SHADER) }.getOrNull() else null
    }
    val useGpuSharpen = agslShader != null
    val sharpPreview = remember(baseBitmap, sharpness, useGpuSharpen) {
        if (!useGpuSharpen && baseBitmap != null && sharpness > 0.02f) {
            ImageEditCodec.applyQuickAdjustments(baseBitmap, sharpness = sharpness)
        } else {
            baseBitmap
        }
    }
    val gpuSharpenEffect = remember(agslShader, sharpness) {
        if (agslShader != null && sharpness > 0.02f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                agslShader.setFloatUniform("amount", (sharpness * 0.45f).coerceIn(0f, 0.45f))
                AndroidRenderEffect.createRuntimeShaderEffect(agslShader, "image").asComposeRenderEffect()
            }.getOrNull()
        } else {
            null
        }
    }
    val liveColorFilter = remember(brightness, contrast, saturation) {
        if (brightness == 0f && contrast == 1f && saturation == 1f) {
            null
        } else {
            val satMatrix = ColorMatrix().apply { setToSaturation(saturation.coerceIn(0f, 2f)) }
            val c = contrast.coerceIn(0.5f, 1.8f)
            val t = (-0.5f * c + 0.5f) * 255f + brightness.coerceIn(-100f, 100f)
            val bcMatrix = ColorMatrix(
                floatArrayOf(
                    c, 0f, 0f, 0f, t,
                    0f, c, 0f, 0f, t,
                    0f, 0f, c, 0f, t,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
            bcMatrix.timesAssign(satMatrix)
            ColorFilter.colorMatrix(bcMatrix)
        }
    }
    var exportedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Recycle superseded CPU sharpness preview bitmaps safely
    val bitmapHistory = remember(baseBitmap) { ArrayDeque<Bitmap>() }
    DisposableEffect(sharpPreview) {
        if (sharpPreview != null && sharpPreview !== baseBitmap && !sharpPreview.isRecycled) {
            bitmapHistory.addLast(sharpPreview)
            while (bitmapHistory.size > 2) {
                val old = bitmapHistory.removeFirst()
                if (old !== baseBitmap && old !== sharpPreview && !old.isRecycled) {
                    old.recycle()
                }
            }
        }
        onDispose { }
    }
    DisposableEffect(baseBitmap) {
        onDispose {
            bitmapHistory.forEach { bmp ->
                if (bmp !== exportedBitmap && bmp !== baseBitmap && !bmp.isRecycled) {
                    bmp.recycle()
                }
            }
            bitmapHistory.clear()
            if (baseBitmap !== exportedBitmap && baseBitmap != null && !baseBitmap.isRecycled) {
                baseBitmap.recycle()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editor rápido y exportación") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (sharpPreview != null) {
                    Image(
                        bitmap = sharpPreview.asImageBitmap(),
                        contentDescription = "Vista previa editada",
                        contentScale = ContentScale.Fit,
                        colorFilter = liveColorFilter,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .graphicsLayer {
                                rotationZ = rotation.toFloat()
                                renderEffect = gpuSharpenEffect
                            },
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Rotación: ${rotation}°", style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { rotation = (rotation + 90) % 360 }) {
                        Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Girar 90°")
                    }
                }
                Text("Brillo", style = MaterialTheme.typography.labelSmall)
                Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -60f..60f)
                Text("Contraste", style = MaterialTheme.typography.labelSmall)
                Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.6f..1.6f)
                Text("Saturación", style = MaterialTheme.typography.labelSmall)
                Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0f..1.8f)
                Text("Nitidez", style = MaterialTheme.typography.labelSmall)
                Slider(value = sharpness, onValueChange = { sharpness = it }, valueRange = 0f..1f)

                Text("Formato de exportación", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportImageFormat.entries.forEach { fmt ->
                        key(fmt) {
                            FilterChip(
                                selected = format == fmt,
                                onClick = { format = fmt },
                                label = { Text(fmt.label) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = baseBitmap != null,
                onClick = {
                    val source = baseBitmap ?: return@Button
                    val finalBitmap = ImageEditCodec.applyQuickAdjustments(
                        source = source,
                        brightness = brightness,
                        contrast = contrast,
                        saturation = saturation,
                        sharpness = sharpness,
                        rotationDeg = rotation,
                    )
                    exportedBitmap = finalBitmap
                    onExport(finalBitmap, format, 88)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
            ) { Text("Exportar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}