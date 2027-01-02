package com.example.ui.screens.conceptmap


import androidx.compose.runtime.Immutable
import com.example.data.model.ConceptEdge
import com.example.data.model.ConceptMapData
import com.example.data.model.ConceptNode
import kotlin.math.abs
import kotlin.math.max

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
