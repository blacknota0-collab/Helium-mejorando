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
import androidx.compose.runtime.Immutable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import com.example.data.model.ConceptEdge
import com.example.data.model.ConceptMapData
import com.example.data.model.ConceptNode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Immutable
data class PlacedNode(
    val node: ConceptNode,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

@Immutable
data class PlacedEdge(
    val edge: ConceptEdge,
    val startX: Float,
    val startY: Float,
    val cp1X: Float,
    val cp1Y: Float,
    val cp2X: Float,
    val cp2Y: Float,
    val endX: Float,
    val endY: Float,
    val labelX: Float,
    val labelY: Float,
    val group: Int,
)

@Immutable
data class ConceptMapGraphLayout(
    val nodes: List<PlacedNode>,
    val edges: List<PlacedEdge>,
    val totalWidth: Float,
    val totalHeight: Float,
) {
    fun nodeById(id: String): PlacedNode? = nodes.firstOrNull { it.node.id == id }
}

/**
 * Pure, allocation-light hierarchical tree layout (in logical dp units).
 * Zero overlaps between tree siblings and generous vertical gaps for edge labels.
 */
object ConceptMapLayoutEngine {
    private const val CANVAS_PADDING = 56f
    private const val H_GAP = 28f
    private const val V_GAP = 92f

    fun compute(map: ConceptMapData): ConceptMapGraphLayout {
        if (map.nodes.isEmpty()) {
            return ConceptMapGraphLayout(emptyList(), emptyList(), 400f, 300f)
        }
        val nodeById = map.nodes.associateBy { it.id }
        val root = map.nodes.firstOrNull { it.level == 0 } ?: map.nodes.first()

        // Build tree children map from non-cross-link edges (avoid cycles defensively)
        val treeChildren = mutableMapOf<String, MutableList<String>>()
        val visitedForTree = mutableSetOf(root.id)
        for (edge in map.edges) {
            if (!edge.isCrossLink && edge.fromId in nodeById && edge.toId in nodeById && visitedForTree.add(edge.toId)) {
                treeChildren.getOrPut(edge.fromId) { mutableListOf() }.add(edge.toId)
            }
        }
        // Attach any node not yet in tree directly under root
        for (n in map.nodes) {
            if (n.id != root.id && visitedForTree.add(n.id)) {
                treeChildren.getOrPut(root.id) { mutableListOf() }.add(n.id)
            }
        }

        // Measure each node box in logical dp based on label length and level
        val sizes = mutableMapOf<String, Pair<Float, Float>>()
        for (node in map.nodes) {
            sizes[node.id] = estimateNodeSize(node)
        }

        // Compute subtree widths bottom-up
        val subtreeWidths = mutableMapOf<String, Float>()
        fun measureSubtree(id: String): Float {
            val ownW = sizes[id]?.first ?: 140f
            val children = treeChildren[id].orEmpty()
            if (children.isEmpty()) {
                subtreeWidths[id] = ownW
                return ownW
            }
            var total = 0f
            children.forEachIndexed { idx, childId ->
                if (idx > 0) total += H_GAP
                total += measureSubtree(childId)
            }
            val w = max(ownW, total)
            subtreeWidths[id] = w
            return w
        }
        measureSubtree(root.id)

        // Compute vertical baseline Y for each depth so rows stay neatly aligned
        val maxHeightByLevel = mutableMapOf<Int, Float>()
        fun collectHeights(id: String, depth: Int) {
            val h = sizes[id]?.second ?: 52f
            maxHeightByLevel[depth] = max(maxHeightByLevel[depth] ?: 0f, h)
            treeChildren[id].orEmpty().forEach { collectHeights(it, depth + 1) }
        }
        collectHeights(root.id, 0)

        val levelTopY = mutableMapOf<Int, Float>()
        var cursorY = CANVAS_PADDING
        val maxDepth = maxHeightByLevel.keys.maxOrNull() ?: 0
        for (d in 0..maxDepth) {
            levelTopY[d] = cursorY
            cursorY += (maxHeightByLevel[d] ?: 52f) + V_GAP
        }

        // Place nodes top-down centered within each subtree slot
        val placedMap = LinkedHashMap<String, PlacedNode>()
        fun placeSubtree(id: String, slotLeft: Float, depth: Int) {
            val node = nodeById[id] ?: return
            val (w, h) = sizes[id] ?: (140f to 52f)
            val sw = subtreeWidths[id] ?: w
            val rowTop = levelTopY[depth] ?: CANVAS_PADDING
            val rowH = maxHeightByLevel[depth] ?: h
            val top = rowTop + (rowH - h) / 2f
            val left = slotLeft + (sw - w) / 2f
            placedMap[id] = PlacedNode(node = node, left = left, top = top, width = w, height = h)

            val children = treeChildren[id].orEmpty()
            if (children.isEmpty()) return
            val childrenSpan = children.sumOf { (subtreeWidths[it] ?: 140f).toDouble() }.toFloat() +
                H_GAP * (children.size - 1)
            var childX = slotLeft + (sw - childrenSpan) / 2f
            for (childId in children) {
                val cw = subtreeWidths[childId] ?: 140f
                placeSubtree(childId, childX, depth + 1)
                childX += cw + H_GAP
            }
        }
        placeSubtree(root.id, CANVAS_PADDING, 0)

        val maxRight = placedMap.values.maxOfOrNull { it.right } ?: 320f
        val maxBottom = placedMap.values.maxOfOrNull { it.bottom } ?: 220f
        val totalWidth = maxRight + CANVAS_PADDING
        val totalHeight = maxBottom + CANVAS_PADDING

        // Route smooth cubic Bezier curves for tree edges and gently bowed curves for cross-links
        val placedEdges = map.edges.mapIndexedNotNull { idx, edge ->
            val from = placedMap[edge.fromId] ?: return@mapIndexedNotNull null
            val to = placedMap[edge.toId] ?: return@mapIndexedNotNull null
            val group = if (to.node.level == 0) from.node.group else to.node.group

            if (!edge.isCrossLink && to.centerY > from.centerY + 8f) {
                val sx = from.centerX
                val sy = from.bottom
                val ex = to.centerX
                val ey = to.top
                val dy = max(24f, (ey - sy) * 0.52f)
                val cp1x = sx
                val cp1y = sy + dy
                val cp2x = ex
                val cp2y = ey - dy
                val lx = cubicPoint(sx, cp1x, cp2x, ex, 0.5f)
                val ly = cubicPoint(sy, cp1y, cp2y, ey, 0.5f)
                PlacedEdge(edge, sx, sy, cp1x, cp1y, cp2x, cp2y, ex, ey, lx, ly, group)
            } else {
                // Cross-link or same-row edge: attach to nearest horizontal sides or top/bottom with gentle arc
                val goingRight = to.centerX >= from.centerX
                val sameRow = abs(to.centerY - from.centerY) < 42f
                val sx: Float
                val sy: Float
                val ex: Float
                val ey: Float
                val cp1x: Float
                val cp1y: Float
                val cp2x: Float
                val cp2y: Float
                if (sameRow) {
                    val arcSign = if (idx % 2 == 0) -1f else 1f
                    sx = from.centerX
                    sy = if (arcSign < 0) from.top else from.bottom
                    ex = to.centerX
                    ey = if (arcSign < 0) to.top else to.bottom
                    val span = abs(ex - sx)
                    val lift = (42f + span * 0.14f).coerceAtMost(96f) * arcSign
                    cp1x = sx + (ex - sx) * 0.25f
                    cp1y = sy + lift
                    cp2x = sx + (ex - sx) * 0.75f
                    cp2y = ey + lift
                } else {
                    sx = if (goingRight) from.right else from.left
                    sy = from.centerY
                    ex = if (goingRight) to.left else to.right
                    ey = to.centerY
                    val dx = max(36f, abs(ex - sx) * 0.48f) * (if (goingRight) 1f else -1f)
                    cp1x = sx + dx
                    cp1y = sy
                    cp2x = ex - dx
                    cp2y = ey
                }
                val lx = cubicPoint(sx, cp1x, cp2x, ex, 0.5f)
                val ly = cubicPoint(sy, cp1y, cp2y, ey, 0.5f)
                PlacedEdge(edge, sx, sy, cp1x, cp1y, cp2x, cp2y, ex, ey, lx, ly, group)
            }
        }

        return ConceptMapGraphLayout(
            nodes = placedMap.values.toList(),
            edges = placedEdges,
            totalWidth = totalWidth,
            totalHeight = totalHeight,
        )
    }

    private fun estimateNodeSize(node: ConceptNode): Pair<Float, Float> {
        val len = node.label.length
        return when (node.level) {
            0 -> {
                val w = (130f + len * 5.2f).coerceIn(168f, 238f)
                val h = if (len > 22) 70f else 56f
                w to h
            }
            1 -> {
                val w = (112f + len * 4.6f).coerceIn(136f, 188f)
                val h = if (len > 24) 64f else 48f
                w to h
            }
            else -> {
                val w = (100f + len * 4.3f).coerceIn(120f, 174f)
                val h = if (len > 26) 58f else 44f
                w to h
            }
        }
    }

    private fun cubicPoint(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val u = 1f - t
        return u * u * u * p0 +
            3f * u * u * t * p1 +
            3f * u * t * t * p2 +
            t * t * t * p3
    }
}

/**
 * Harmonious branch accent palette designed to stay crisp in both dark and light modes.
 */
object ConceptMapPalette {
    val branchColorsDark = intArrayOf(
        0xFF00B894.toInt(), // Emerald
        0xFF60A5FA.toInt(), // Sky/Cobalt
        0xFFA78BFA.toInt(), // Violet
        0xFFFBBF24.toInt(), // Amber
        0xFFF472B6.toInt(), // Rose
        0xFF2DD4BF.toInt(), // Teal
    )
    val branchColorsLight = intArrayOf(
        0xFF00876C.toInt(), // Deep Emerald
        0xFF2563EB.toInt(), // Deep Cobalt
        0xFF7C3AED.toInt(), // Deep Violet
        0xFFD97706.toInt(), // Deep Amber
        0xFFDB2777.toInt(), // Deep Rose
        0xFF0D9488.toInt(), // Deep Teal
    )

    fun branchColorInt(group: Int, isDark: Boolean): Int {
        val list = if (isDark) branchColorsDark else branchColorsLight
        return list[abs(group) % list.size]
    }
}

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
