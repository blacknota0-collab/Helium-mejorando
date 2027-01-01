package com.example.ui.screens.conceptmap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ConceptMapData
import com.example.ui.theme.LocalChatColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Compact interactive concept map preview embedded directly inside a chat bubble.
 * Reuses ConceptMapLayoutEngine and native Compose Canvas with zero WebView overhead.
 */
@Composable
fun ConceptMapInlinePreviewCard(
    map: ConceptMapData,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalChatColors.current
    val density = LocalDensity.current
    val layout = remember(map) { ConceptMapLayoutEngine.compute(map) }
    var selectedNodeId by remember(map) { mutableStateOf<String?>(null) }
    var scale by remember(map) { mutableFloatStateOf(0.55f) }
    var offsetX by remember(map) { mutableFloatStateOf(0f) }
    var offsetY by remember(map) { mutableFloatStateOf(0f) }
    var initializedFit by remember(map) { mutableStateOf(false) }

    val relatedNodeIds = remember(selectedNodeId, map) {
        val id = selectedNodeId ?: return@remember emptySet<String>()
        buildSet {
            add(id)
            map.edges.forEach { e ->
                if (e.fromId == id) add(e.toId)
                if (e.toId == id) add(e.fromId)
            }
        }
    }

    // `nodeById` es O(n) sobre map.nodes. Antes se ejecutaba en cada recomposición
    // del BoxWithConstraints. Ahora solo cuando cambia la selección o el mapa.
    val selectedNode = remember(selectedNodeId, map) {
        selectedNodeId?.let { map.nodeById(it) }
    }

    // Precomputamos los edges que tienen label: el bucle de dibujo de labels
    // antes recorría TODA la lista de edges y hacía `continue` para los vacíos.
    // Con 100 edges y solo 10 con label, ahorramos 90 iteraciones por redraw.
    val edgesWithLabels = remember(layout) {
        layout.edges.filter { it.edge.label.isNotBlank() }
    }

    // Snapshot read fuera del BoxWithConstraints: se lee una vez por recomposición
    // del Card, no del BoxWithConstraints (que se recompone más).
    val pillBg = MaterialTheme.colorScheme.surfaceContainerHigh

    val shape = RoundedCornerShape(14.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, extra.accent.copy(alpha = 0.4f), shape)
            .clip(shape)
            .testTag("inline_concept_map_card"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Compact header with title + Expand action
            Surface(color = extra.accentSoft.copy(alpha = 0.55f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Hub,
                        contentDescription = null,
                        tint = extra.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = map.title,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${map.nodes.size} nodos · ${map.edges.size} enlaces · Temp ${"%.2f".format(map.temperature)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = extra.mutedText,
                            maxLines = 1,
                        )
                    }
                    IconButton(
                        onClick = onExpand,
                        modifier = Modifier.testTag("inline_concept_map_expand_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInFull,
                            contentDescription = "Expandir mapa conceptual",
                            tint = extra.accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Interactive mini Canvas
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(248.dp)
                    .background(MaterialTheme.colorScheme.background),
            ) {
                val viewWpx = with(density) { maxWidth.toPx() }
                val viewHpx = with(density) { maxHeight.toPx() }
                val graphWpx = with(density) { layout.totalWidth.dp.toPx() }
                val graphHpx = with(density) { layout.totalHeight.dp.toPx() }

                fun fitToPreview() {
                    val fitScale = min(
                        viewWpx / graphWpx.coerceAtLeast(1f),
                        viewHpx / graphHpx.coerceAtLeast(1f),
                    ).coerceIn(0.28f, 0.92f)
                    scale = fitScale
                    offsetX = (viewWpx - graphWpx * fitScale) / 2f
                    offsetY = ((viewHpx - graphHpx * fitScale) / 2f).coerceAtLeast(8f)
                }

                LaunchedEffect(map, viewWpx, viewHpx) {
                    if (!initializedFit && viewWpx > 0f && viewHpx > 0f) {
                        fitToPreview()
                        initializedFit = true
                    }
                }

                val dotColor = if (extra.isDark) Color(0xFF1D2933) else Color(0xFFD6E1E9)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(map) {
                            detectTapGestures(
                                onTap = { selectedNodeId = null },
                                onDoubleTap = { fitToPreview() },
                            )
                        }
                        .pointerInput(map) {
                            detectTransformGestures { centroid, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(0.26f, 2.0f)
                                val f = newScale / scale
                                offsetX = centroid.x - (centroid.x - offsetX) * f + pan.x
                                offsetY = centroid.y - (centroid.y - offsetY) * f + pan.y
                                scale = newScale
                            }
                        },
                ) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                val step = 22.dp.toPx()
                                val radius = 1.1.dp.toPx()
                                onDrawBehind {
                                    var x = (offsetX % step + step) % step
                                    while (x < size.width) {
                                        var y = (offsetY % step + step) % step
                                        while (y < size.height) {
                                            drawCircle(dotColor, radius = radius, center = Offset(x, y))
                                            y += step
                                        }
                                        x += step
                                    }
                                }
                            },
                    )

                    Box(
                        modifier = Modifier
                            .size(width = layout.totalWidth.dp, height = layout.totalHeight.dp)
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0f, 0f)
                                translationX = offsetX
                                translationY = offsetY
                                scaleX = scale
                                scaleY = scale
                            },
                    ) {
                        val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f) }
                        val edgePath = remember { Path() }
                        val arrowPath = remember { Path() }

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val d = density.density
                            for (pe in layout.edges) {
                                val isConnected = selectedNodeId == null ||
                                    pe.edge.fromId == selectedNodeId ||
                                    pe.edge.toId == selectedNodeId
                                val baseCol = Color(ConceptMapPalette.branchColorInt(pe.group, extra.isDark))
                                val col = baseCol.copy(
                                    alpha = when {
                                        selectedNodeId == null -> if (pe.edge.isCrossLink) 0.58f else 0.85f
                                        isConnected -> 1f
                                        else -> 0.16f
                                    },
                                )
                                val sx = pe.startX * d
                                val sy = pe.startY * d
                                val c1x = pe.cp1X * d
                                val c1y = pe.cp1Y * d
                                val c2x = pe.cp2X * d
                                val c2y = pe.cp2Y * d
                                val ex = pe.endX * d
                                val ey = pe.endY * d

                                edgePath.rewind()
                                edgePath.moveTo(sx, sy)
                                edgePath.cubicTo(c1x, c1y, c2x, c2y, ex, ey)
                                drawPath(
                                    path = edgePath,
                                    color = col,
                                    style = Stroke(
                                        width = (if (isConnected && selectedNodeId != null) 3.dp else 2.2.dp).toPx(),
                                        cap = StrokeCap.Round,
                                        pathEffect = if (pe.edge.isCrossLink) dashEffect else null,
                                    ),
                                )

                                val angle = atan2((ey - c2y).toDouble(), (ex - c2x).toDouble())
                                val arrowLen = 9.dp.toPx()
                                val spread = PI / 6.5
                                arrowPath.rewind()
                                arrowPath.moveTo(ex, ey)
                                arrowPath.lineTo(
                                    ex - (arrowLen * cos(angle - spread)).toFloat(),
                                    ey - (arrowLen * sin(angle - spread)).toFloat(),
                                )
                                arrowPath.lineTo(
                                    ex - (arrowLen * cos(angle + spread)).toFloat(),
                                    ey - (arrowLen * sin(angle + spread)).toFloat(),
                                )
                                arrowPath.close()
                                drawPath(path = arrowPath, color = col)
                            }
                        }

                        // Edge linking labels — solo los que tienen texto
                        for (pe in edgesWithLabels) {
                            val label = pe.edge.label
                            val isConnected = selectedNodeId == null ||
                                pe.edge.fromId == selectedNodeId ||
                                pe.edge.toId == selectedNodeId
                            val branchCol = Color(ConceptMapPalette.branchColorInt(pe.group, extra.isDark))
                            Box(
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            x = (pe.labelX.dp.toPx() - 56.dp.toPx()).roundToInt(),
                                            y = (pe.labelY.dp.toPx() - 13.dp.toPx()).roundToInt(),
                                        )
                                    }
                                    .width(112.dp)
                                    .height(26.dp)
                                    .graphicsLayer { alpha = if (isConnected) 1f else 0.2f },
                                contentAlignment = Alignment.Center,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = pillBg,
                                    modifier = Modifier.border(
                                        width = 1.dp,
                                        color = branchCol.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(999.dp),
                                    ),
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = if (isConnected && selectedNodeId != null) branchCol else extra.mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }

                        // Nodes
                        for (pn in layout.nodes) {
                            val isRoot = pn.node.level == 0
                            val isSelected = selectedNodeId == pn.node.id
                            val isEmphasized = selectedNodeId == null || pn.node.id in relatedNodeIds
                            val branchCol = if (isRoot) extra.accent else Color(ConceptMapPalette.branchColorInt(pn.node.group, extra.isDark))
                            val nodeShape = RoundedCornerShape(if (isRoot) 18.dp else 13.dp)
                            val cardBg = when {
                                isRoot -> extra.accent.copy(alpha = if (extra.isDark) 0.22f else 0.14f)
                                isSelected -> branchCol.copy(alpha = 0.2f)
                                else -> MaterialTheme.colorScheme.surface
                            }
                            Surface(
                                shape = nodeShape,
                                color = cardBg,
                                modifier = Modifier
                                    .offset(x = pn.left.dp, y = pn.top.dp)
                                    .width(pn.width.dp)
                                    .height(pn.height.dp)
                                    .graphicsLayer { alpha = if (isEmphasized) 1f else 0.25f }
                                    .border(
                                        width = if (isRoot || isSelected) 2.2.dp else 1.3.dp,
                                        color = branchCol.copy(alpha = if (isRoot || isSelected) 0.95f else 0.65f),
                                        shape = nodeShape,
                                    )
                                    .clip(nodeShape)
                                    .clickable {
                                        selectedNodeId = if (selectedNodeId == pn.node.id) null else pn.node.id
                                    },
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = pn.node.label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (pn.node.level <= 1) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = if (isRoot) 13.sp else 11.5.sp,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // Bottom bar hint / selected node indicator
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp)
                            .border(1.dp, extra.border, RoundedCornerShape(999.dp))
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onExpand),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = selectedNode?.let { "${it.label} · Toca para expandir" }
                                    ?: "Arrastra o haz zoom · Pantalla completa",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (selectedNode != null) extra.accent else extra.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}