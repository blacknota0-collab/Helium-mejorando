package com.example.ui.screens.imagestudio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageStudioState
import com.example.ui.theme.LocalChatColors
import kotlin.math.roundToInt

@Composable
internal fun LiveProgressCard(studio: ImageStudioState) {
    val extra = LocalChatColors.current
    // BitmapFactory.Options con RGB_565: ~50% menos RAM que ARGB_8888.
    // Antes se decodificaba con ARGB_8888 (4 bytes/píxel). Un preview 512×512
    // pasaba de 1 MB a 0.5 MB. Con 20-40 pasos de difusión, esto ahorra ~10-20 MB
    // de allocations secuenciales por generación.
    val previewBitmap = remember(studio.livePreviewBytes) {
        studio.livePreviewBytes?.let { bytes ->
            runCatching {
                BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.RGB_565
                    },
                )
            }.getOrNull()
        }
    }
    // Keep a 2-slot ring buffer so superseded SSE preview bitmaps are recycled cleanly without draw races
    val previewBuffer = remember { ArrayDeque<Bitmap>() }
    DisposableEffect(previewBitmap) {
        if (previewBitmap != null && !previewBitmap.isRecycled) {
            previewBuffer.addLast(previewBitmap)
            while (previewBuffer.size > 2) {
                val old = previewBuffer.removeFirst()
                if (old !== previewBitmap && !old.isRecycled) old.recycle()
            }
        }
        onDispose { }
    }
    DisposableEffect(Unit) {
        onDispose {
            previewBuffer.forEach { if (!it.isRecycled) it.recycle() }
            previewBuffer.clear()
        }
    }

    val startElapsedMs = remember(studio.isGenerating, studio.batchCurrentIndex, studio.progressTotalSteps) {
        SystemClock.elapsedRealtime()
    }
    val etaLabel = remember(studio.progressStep, studio.progressTotalSteps, startElapsedMs) {
        if (studio.progressStep <= 0 || studio.progressTotalSteps <= 0) {
            null
        } else {
            val elapsedSec = ((SystemClock.elapsedRealtime() - startElapsedMs) / 1000f).coerceAtLeast(0.1f)
            val secPerStep = elapsedSec / studio.progressStep
            val remainingSteps = (studio.progressTotalSteps - studio.progressStep).coerceAtLeast(0)
            val remainingSec = (remainingSteps * secPerStep).roundToInt()
            if (remainingSteps > 0 && elapsedSec >= 1.0f) {
                "~${remainingSec}s rest. · ${"%.1f".format(secPerStep)}s/paso"
            } else {
                "${elapsedSec.roundToInt()}s"
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border, RoundedCornerShape(18.dp)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val total = studio.progressTotalSteps.coerceAtLeast(1)
            val progress = if (studio.progressTotalSteps > 0) {
                (studio.progressStep.toFloat() / total).coerceIn(0f, 1f)
            } else 0f
            val batchPrefix = if (studio.batchTotalCount > 1 && studio.batchCurrentIndex > 0) {
                "Lote ${studio.batchCurrentIndex}/${studio.batchTotalCount} · "
            } else ""
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (studio.progressTotalSteps > 0) {
                        "${batchPrefix}Paso ${studio.progressStep} / ${studio.progressTotalSteps}"
                    } else {
                        studio.statusText.ifBlank { "Preparando motor local…" }
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = extra.accent,
                    modifier = Modifier.weight(1f),
                )
                if (etaLabel != null) {
                    Text(
                        text = etaLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.mutedText,
                    )
                }
            }
            if (studio.progressTotalSteps > 0) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = extra.accent,
                    trackColor = extra.accentSoft,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
            } else {
                LinearProgressIndicator(
                    color = extra.accent,
                    trackColor = extra.accentSoft,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
            }
            previewBitmap?.takeIf { !it.isRecycled }?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Vista previa de generación",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)),
                )
            }
        }
    }
}

@Composable
internal fun LatestResultCard(
    record: GeneratedImageRecord,
    onOpenFull: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onReuseSeed: () -> Unit,
    onSendToChat: () -> Unit,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    // ImageRequest memoizado: antes se construía en cada recomposición del card.
    // RGB_565 + size(720) reduce ~50% la RAM del bitmap decodificado.
    val imageRequest = remember(record.file.absolutePath, record.file.lastModified()) {
        ImageRequest.Builder(context)
            .data(record.file)
            .size(LATEST_RESULT_DECODE_PX)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .memoryCacheKey("latest_${record.id}_${record.file.lastModified()}")
            .crossfade(true)
            .build()
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border, RoundedCornerShape(20.dp)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = record.prompt,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenFull),
            )
            Text(
                "${record.modelName} · ${record.steps} pasos · CFG ${"%.1f".format(record.cfg)} · " +
                    "semilla ${record.seed} · ${"%.1f".format(record.durationMs / 1000f)} s",
                style = MaterialTheme.typography.labelSmall,
                color = extra.mutedText,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = onSave) {
                    Icon(Icons.Outlined.Download, contentDescription = "Guardar en galería")
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Outlined.Share, contentDescription = "Compartir imagen")
                }
                IconButton(onClick = onReuseSeed) {
                    Icon(Icons.Outlined.Lock, contentDescription = "Fijar semilla")
                }
                IconButton(onClick = onSendToChat) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Enviar al chat", tint = extra.accent)
                }
            }
        }
    }
}
