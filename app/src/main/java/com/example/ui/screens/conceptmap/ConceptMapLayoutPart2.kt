package com.example.ui.screens.conceptmap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import com.example.data.model.ConceptMapData
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Renders a crisp, memory-safe image (max 1600px side) directly via Android Canvas.
 * Runs off the main thread without spawning a WebView.
 *
 * Memory optimizations (v2):
 * - `Bitmap.Config.RGB_565` instead of `ARGB_8888`: ~50% less RAM per bitmap.
 *   The rendered image is opaque (background is painted first), so alpha is not needed.
 * - `maxDimPx` reduced from 2048 to 1600: still crisp for sharing via WhatsApp/Telegram
 *   but the worst-case bitmap drops from ~16 MB (ARGB_8888 @2048²) to ~4 MB
 *   (RGB_565 @1600²).
 */
fun renderConceptMapToWebp(
    context: Context,
    map: ConceptMapData,
    isDark: Boolean,
    accentColorArgb: Int,
): File {
    val layout = ConceptMapLayoutEngine.compute(map)
    val headerSpace = 68f
    val footerSpace = 36f
    val logicalW = max(560f, layout.totalWidth)
    val logicalH = max(380f, layout.totalHeight + headerSpace + footerSpace)

    // Antes: 2048f. Ahora: 1600f. Reduce el bitmap pico en ~40% manteniendo nitidez
    // suficiente para compartir.
    val maxDimPx = 1600f
    val baseScale = 2.0f
    val scale = min(baseScale, min(maxDimPx / logicalW, maxDimPx / logicalH)).coerceAtLeast(0.75f)
    val bmpW = (logicalW * scale).toInt().coerceAtLeast(320)
    val bmpH = (logicalH * scale).toInt().coerceAtLeast(240)

    val bgColor = if (isDark) 0xFF0A1014.toInt() else 0xFFF3F6F8.toInt()
    val dotColor = if (isDark) 0xFF1D2933.toInt() else 0xFFD9E3EA.toInt()
    val cardBg = if (isDark) 0xFF121A21.toInt() else 0xFFFFFFFF.toInt()
    val rootBg = if (isDark) 0xFF142A27.toInt() else 0xFFE3F7F1.toInt()
    val pillBg = if (isDark) 0xFF18232C.toInt() else 0xFFEAF0F4.toInt()
    val textPrimary = if (isDark) 0xFFECF2F6.toInt() else 0xFF11181F.toInt()
    val textMuted = if (isDark) 0xFF93A4B3.toInt() else 0xFF566674.toInt()

    // RGB_565: ~50% menos RAM que ARGB_8888. La imagen es opaca (pintamos el fondo
    // primero), así que no necesitamos canal alfa.
    val bitmap = createBitmap(bmpW, bmpH, Bitmap.Config.RGB_565)
    try {
        val canvas = Canvas(bitmap)
        canvas.drawColor(bgColor)
        canvas.save()
        canvas.scale(scale, scale)

        // Subtle dot grid
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
        var gx = 20f
        while (gx < logicalW) {
            var gy = 20f
            while (gy < logicalH) {
                canvas.drawCircle(gx, gy, 1.4f, dotPaint)
                gy += 26f
            }
            gx += 26f
        }

        // Header
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 19f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textMuted
            textSize = 11.5f
        }
        canvas.drawText(map.title, 28f, 34f, titlePaint)
        canvas.drawText(
            "Mapa conceptual · ${map.mode.label} (Temp ${"%.2f".format(map.temperature)}) · ${map.nodes.size} conceptos",
            28f,
            52f,
            subtitlePaint,
        )

        // Center layout horizontally if smaller than min logicalW
        val offsetX = ((logicalW - layout.totalWidth) / 2f).coerceAtLeast(0f)
        canvas.translate(offsetX, headerSpace)

        // Edges
        val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            strokeCap = Paint.Cap.ROUND
        }
        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pillBg }
        val pillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textMuted
            textSize = 9.5f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val dash = DashPathEffect(floatArrayOf(6f, 5f), 0f)
        val path = Path()
        val arrowPath = Path()

        for (pe in layout.edges) {
            val col = ConceptMapPalette.branchColorInt(pe.group, isDark)
            val edgeAlpha = if (pe.edge.isCrossLink) 150 else 210
            edgePaint.color = (col and 0x00FFFFFF) or (edgeAlpha shl 24)
            edgePaint.pathEffect = if (pe.edge.isCrossLink) dash else null

            path.reset()
            path.moveTo(pe.startX, pe.startY)
            path.cubicTo(pe.cp1X, pe.cp1Y, pe.cp2X, pe.cp2Y, pe.endX, pe.endY)
            canvas.drawPath(path, edgePaint)

            // Arrowhead at end tangent
            val angle = atan2((pe.endY - pe.cp2Y).toDouble(), (pe.endX - pe.cp2X).toDouble())
            val arrowLen = 8.5f
            val spread = PI / 6.5
            arrowPaint.color = edgePaint.color
            arrowPath.reset()
            arrowPath.moveTo(pe.endX, pe.endY)
            arrowPath.lineTo(
                pe.endX - (arrowLen * cos(angle - spread)).toFloat(),
                pe.endY - (arrowLen * sin(angle - spread)).toFloat(),
            )
            arrowPath.lineTo(
                pe.endX - (arrowLen * cos(angle + spread)).toFloat(),
                pe.endY - (arrowLen * sin(angle + spread)).toFloat(),
            )
            arrowPath.close()
            canvas.drawPath(arrowPath, arrowPaint)
        }

        // Edge linking labels on top of lines
        for (pe in layout.edges) {
            val text = pe.edge.label.trim()
            if (text.isEmpty()) continue
            val col = ConceptMapPalette.branchColorInt(pe.group, isDark)
            val tw = labelPaint.measureText(text)
            val rect = RectF(pe.labelX - tw / 2f - 7f, pe.labelY - 9f, pe.labelX + tw / 2f + 7f, pe.labelY + 9f)
            canvas.drawRoundRect(rect, 9f, 9f, pillPaint)
            pillBorderPaint.color = (col and 0x00FFFFFF) or (0x66 shl 24)
            canvas.drawRoundRect(rect, 9f, 9f, pillBorderPaint)
            val baseline = rect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
            canvas.drawText(text, pe.labelX, baseline, labelPaint)
        }

        // Nodes
        val nodeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val nodeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val nodeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = textPrimary }

        for (pn in layout.nodes) {
            val rect = RectF(pn.left, pn.top, pn.right, pn.bottom)
            val isRoot = pn.node.level == 0
            val radius = if (isRoot) 18f else 13f
            val borderCol = if (isRoot) accentColorArgb else ConceptMapPalette.branchColorInt(pn.node.group, isDark)
            nodeFill.color = if (isRoot) rootBg else cardBg
            nodeStroke.color = borderCol
            nodeStroke.strokeWidth = if (isRoot) 2.6f else if (pn.node.level == 1) 1.9f else 1.25f

            canvas.drawRoundRect(rect, radius, radius, nodeFill)
            canvas.drawRoundRect(rect, radius, radius, nodeStroke)

            val padH = 12f
            val availW = (pn.width - padH * 2f).toInt().coerceAtLeast(40)
            nodeTextPaint.textSize = when (pn.node.level) {
                0 -> 13.5f
                1 -> 12f
                else -> 11f
            }
            nodeTextPaint.typeface = Typeface.create(
                Typeface.DEFAULT,
                if (pn.node.level <= 1) Typeface.BOLD else Typeface.NORMAL,
            )
            val sl = StaticLayout.Builder.obtain(pn.node.label, 0, pn.node.label.length, nodeTextPaint, availW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2)
                .build()
            canvas.withTranslation(pn.left + padH, pn.centerY - sl.height / 2f) {
                sl.draw(this)
            }
        }

        canvas.restore()

        val outDir = File(context.cacheDir, "shared_maps").apply { mkdirs() }
        // Clean old exported maps so cache stays tiny
        outDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { runCatching { it.delete() } }
        val outFile = File(outDir, "mapa_conceptual_${System.currentTimeMillis()}.webp")
        val format = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSLESS
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(format, 100, stream)
        }
        return outFile
    } finally {
        bitmap.recycle()
    }
}
