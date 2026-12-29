package com.example.ui.screens.conceptmap

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ConceptMapData
import com.example.data.model.ConceptMapDensity
import com.example.data.model.ConceptMapMode
import com.example.data.model.ConceptNode
import com.example.data.util.AppUtils
import com.example.ui.theme.LocalChatColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val VIEW_GRAPH = 0
private const val VIEW_OUTLINE = 1
private const val VIEW_MERMAID = 2

@Composable
fun ConceptMapViewerOverlay(
    map: ConceptMapData,
    onBack: () -> Unit,
    onRegenerate: (ConceptMapMode, Double, ConceptMapDensity) -> Unit,
    onSharePng: (ConceptMapData, Boolean, Int) -> Unit,
    onShareText: (String) -> Unit,
    onSaveAsNote: (String) -> Unit,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    var activeTab by remember(map) { mutableIntStateOf(VIEW_GRAPH) }
    var showConfigDialog by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    // `toArgb()` es barato pero se ejecutaba en cada recomposición. Memoizamos por
    // el color del tema (que solo cambia si el usuario cambia el acento).
    val accentArgb = remember(extra.accent) { extra.accent.toArgb() }
    // Precomputamos el mapa id→nodo para lookups O(1). Antes `nodeById` era O(n)
    // sobre `map.nodes` y se llamaba en bucles sobre edges (O(n·m)).
    val nodeByIdMap = remember(map) { map.nodes.associateBy { it.id } }

    BackHandler(enabled = showConfigDialog || showOverflow) {
        if (showOverflow) showOverflow = false else showConfigDialog = false
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Header Bar
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("concept_map_back_btn"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = map.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${map.nodes.size} conceptos · ${map.edges.size} conexiones · Temp ${"%.2f".format(map.temperature)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = { onSharePng(map, extra.isDark, accentArgb) },
                    modifier = Modifier.testTag("concept_map_share_png_btn"),
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Compartir imagen del mapa", tint = extra.accent)
                }
                Box {
                    IconButton(
                        onClick = { showOverflow = true },
                        modifier = Modifier.testTag("concept_map_more_btn"),
                    ) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Más opciones")
                    }
                    DropdownMenu(
                        expanded = showOverflow,
                        onDismissRequest = { showOverflow = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Regenerar / temperatura") },
                            leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                            onClick = {
                                showOverflow = false
                                showConfigDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Guardar esquema en Notas") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = null) },
                            onClick = {
                                showOverflow = false
                                onSaveAsNote(map.toOutlineMarkdown())
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Copiar código Mermaid") },
                            leadingIcon = { Icon(Icons.Outlined.Code, contentDescription = null) },
                            onClick = {
                                showOverflow = false
                                AppUtils.copyToClipboard(context, "mermaid", map.toMermaid(), "Código Mermaid copiado")
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Compartir texto / esquema") },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                            onClick = {
                                showOverflow = false
                                onShareText(map.toOutlineMarkdown())
                            },
                        )
                    }
                }
            }
        }

        // View Switcher + Mode Pill
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ViewSegmentChip(
                    label = "Mapa",
                    icon = Icons.Outlined.Hub,
                    selected = activeTab == VIEW_GRAPH,
                    onClick = { activeTab = VIEW_GRAPH },
                    testTag = "concept_map_tab_graph",
                )
                ViewSegmentChip(
                    label = "Esquema",
                    icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                    selected = activeTab == VIEW_OUTLINE,
                    onClick = { activeTab = VIEW_OUTLINE },
                    testTag = "concept_map_tab_outline",
                )
                ViewSegmentChip(
                    label = "Mermaid",
                    icon = Icons.Outlined.Code,
                    selected = activeTab == VIEW_MERMAID,
                    onClick = { activeTab = VIEW_MERMAID },
                    testTag = "concept_map_tab_mermaid",
                )
                Spacer(Modifier.width(4.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = extra.accentSoft,
                    modifier = Modifier
                        .border(1.dp, extra.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { showConfigDialog = true }
                        .testTag("concept_map_mode_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = modeIcon(map.mode),
                            contentDescription = null,
                            tint = extra.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "${map.mode.label} · ${"%.2f".format(map.temperature)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = extra.accent,
                        )
                    }
                }
            }
        }

        // Content Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeTab) {
                VIEW_GRAPH -> ConceptMapCanvasView(
                    map = map,
                    onOpenConfig = { showConfigDialog = true },
                )
                VIEW_OUTLINE -> ConceptMapOutlineView(
                    map = map,
                    nodeByIdMap = nodeByIdMap,
                    onSaveAsNote = { onSaveAsNote(map.toOutlineMarkdown()) },
                    onCopyOutline = {
                        AppUtils.copyToClipboard(context, "esquema", map.toOutlineMarkdown(), "Esquema copiado")
                    },
                )
                VIEW_MERMAID -> ConceptMapMermaidView(
                    map = map,
                    onCopy = {
                        AppUtils.copyToClipboard(context, "mermaid", map.toMermaid(), "Código Mermaid copiado")
                    },
                    onShare = { onShareText(map.toMermaid()) },
                )
            }
        }
    }

    if (showConfigDialog) {
        ConceptMapConfigDialog(
            title = "Regenerar mapa conceptual",
            initialMode = map.mode,
            initialTemperature = map.temperature,
            initialDensity = map.density,
            confirmLabel = "Regenerar",
            onDismiss = { showConfigDialog = false },
            onConfirm = { mode, temp, density ->
                showConfigDialog = false
                onRegenerate(mode, temp, density)
            },
        )
    }
}

@Composable
private fun ViewSegmentChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val extra = LocalChatColors.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
        modifier = Modifier.testTag(testTag),
        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
            selectedContainerColor = extra.accentSoft,
            selectedLabelColor = extra.accent,
            selectedLeadingIconColor = extra.accent,
        ),
    )
}

@Composable
private fun ConceptMapCanvasView(
    map: ConceptMapData,
    onOpenConfig: () -> Unit,
) {
    val extra = LocalChatColors.current
    val density = LocalDensity.current
    val layout by produceState(
        initialValue = ConceptMapGraphLayout(emptyList(), emptyList(), 400f, 300f),
        key1 = map,
    ) {
        value = withContext(Dispatchers.Default) {
            ConceptMapLayoutEngine.compute(map)
        }
    }
    val nodeByIdMap = remember(map) { map.nodes.associateBy { it.id } }
    var selectedNodeId by remember(map) { mutableStateOf<String?>(null) }
    var hoveredNodeId by remember(map) { mutableStateOf<String?>(null) }

    var scale by remember(map) { mutableFloatStateOf(1f) }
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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val viewWpx = with(density) { maxWidth.toPx() }
        val viewHpx = with(density) { maxHeight.toPx() }
        val graphWpx = with(density) { layout.totalWidth.dp.toPx() }
        val graphHpx = with(density) { layout.totalHeight.dp.toPx() }

        fun fitToScreen() {
            val fitScale = min(viewWpx / graphWpx.coerceAtLeast(1f), viewHpx / graphHpx.coerceAtLeast(1f))
                .coerceIn(0.42f, 1.15f)
            scale = fitScale
            offsetX = (viewWpx - graphWpx * fitScale) / 2f
            offsetY = ((viewHpx - graphHpx * fitScale) / 2f).coerceAtLeast(16f)
        }

        LaunchedEffect(map, layout.nodes.isNotEmpty(), viewWpx, viewHpx) {
            if (!initializedFit && layout.nodes.isNotEmpty() && viewWpx > 0f && viewHpx > 0f) {
                fitToScreen()
                initializedFit = true
            }
        }

        val dotColor = if (extra.isDark) Color(0xFF1E2B35) else Color(0xFFD5E0E8)
        val pillBg = MaterialTheme.colorScheme.surfaceContainerHigh

        // Interactive Viewport: single gesture layer + GPU-accelerated graphicsLayer transform
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(map) {
                    detectTapGestures(
                        onTap = { selectedNodeId = null },
                        onDoubleTap = { fitToScreen() },
                    )
                }
                .pointerInput(map) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(0.35f, 2.5f)
                        val scaleFactor = newScale / scale
                        offsetX = centroid.x - (centroid.x - offsetX) * scaleFactor + pan.x
                        offsetY = centroid.y - (centroid.y - offsetY) * scaleFactor + pan.y
                        scale = newScale
                    }
                },
        ) {
            // Subtle dot grid behind the map (cached sizing for smooth 120 Hz panning)
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val step = 28.dp.toPx()
                        val radius = 1.4.dp.toPx()
                        onDrawBehind {
                            var x = (offsetX % step + step) % step
                            while (x < size.width) {
                                var y = (offsetY % step + step) % step
                                while (y < size.height) {
                                    drawCircle(color = dotColor, radius = radius, center = Offset(x, y))
                                    y += step
                                }
                                x += step
                            }
                        }
                    },
            )

            // Transformed Graph Plane (zero relayout during pan/zoom!)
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
                // 1) All visible edges & arrowheads in a single native Canvas pass (viewport culling)
                val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f) }
                val edgePath = remember { Path() }
                val arrowPath = remember { Path() }
                val d = density.density
                val safeScale = scale.coerceAtLeast(0.01f)
                val cullMarginDp = 180f
                val visLeftDp = (-offsetX / safeScale) / d - cullMarginDp
                val visTopDp = (-offsetY / safeScale) / d - cullMarginDp
                val visRightDp = ((viewWpx - offsetX) / safeScale) / d + cullMarginDp
                val visBottomDp = ((viewHpx - offsetY) / safeScale) / d + cullMarginDp

                Canvas(modifier = Modifier.fillMaxSize()) {
                    for (pe in layout.edges) {
                        val minX = minOf(pe.startX, pe.cp1X, pe.cp2X, pe.endX)
                        val maxX = maxOf(pe.startX, pe.cp1X, pe.cp2X, pe.endX)
                        val minY = minOf(pe.startY, pe.cp1Y, pe.cp2Y, pe.endY)
                        val maxY = maxOf(pe.startY, pe.cp1Y, pe.cp2Y, pe.endY)
                        if (maxX < visLeftDp || minX > visRightDp || maxY < visTopDp || minY > visBottomDp) {
                            continue
                        }

                        val isConnected = selectedNodeId == null ||
                            pe.edge.fromId == selectedNodeId ||
                            pe.edge.toId == selectedNodeId
                        val baseCol = Color(ConceptMapPalette.branchColorInt(pe.group, extra.isDark))
                        val alpha = when {
                            selectedNodeId == null -> if (pe.edge.isCrossLink) 0.58f else 0.85f
                            isConnected -> 1f
                            else -> 0.16f
                        }
                        val col = baseCol.copy(alpha = alpha)
                        val strokeW = (if (isConnected && selectedNodeId != null) 3.dp else 2.2.dp).toPx()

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
                                width = strokeW,
                                cap = StrokeCap.Round,
                                pathEffect = if (pe.edge.isCrossLink) dashEffect else null,
                            ),
                        )

                        // Arrowhead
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

                // 2) Edge linking-word pills (viewport culled)
                for (pe in layout.edges) {
                    val label = pe.edge.label
                    if (label.isBlank()) continue
                    if (pe.labelX < visLeftDp || pe.labelX > visRightDp || pe.labelY < visTopDp || pe.labelY > visBottomDp) {
                        continue
                    }
                    val isConnected = selectedNodeId == null ||
                        pe.edge.fromId == selectedNodeId ||
                        pe.edge.toId == selectedNodeId
                    val branchCol = Color(ConceptMapPalette.branchColorInt(pe.group, extra.isDark))
                    val pillAlpha = if (isConnected) 1f else 0.22f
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
                            .graphicsLayer { alpha = pillAlpha },
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = pillBg,
                            modifier = Modifier.border(
                                width = 1.dp,
                                color = branchCol.copy(alpha = if (isConnected && selectedNodeId != null) 0.85f else 0.42f),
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
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                // 3) Interactive Concept Nodes (viewport culled)
                for (pn in layout.nodes) {
                    val rightDp = pn.left + pn.width
                    val bottomDp = pn.top + pn.height
                    if (rightDp < visLeftDp || pn.left > visRightDp || bottomDp < visTopDp || pn.top > visBottomDp) {
                        continue
                    }
                    val isRoot = pn.node.level == 0
                    val isSelected = selectedNodeId == pn.node.id
                    val isHovered = hoveredNodeId == pn.node.id
                    val isEmphasized = selectedNodeId == null || pn.node.id in relatedNodeIds || isHovered
                    val branchColor = if (isRoot) extra.accent else Color(ConceptMapPalette.branchColorInt(pn.node.group, extra.isDark))
                    val cardBg = when {
                        isRoot && extra.isDark -> extra.accent.copy(alpha = if (isHovered) 0.28f else 0.20f)
                        isRoot -> extra.accent.copy(alpha = if (isHovered) 0.22f else 0.14f)
                        isSelected -> branchColor.copy(alpha = if (extra.isDark) 0.24f else 0.16f)
                        isHovered -> branchColor.copy(alpha = if (extra.isDark) 0.16f else 0.10f)
                        else -> MaterialTheme.colorScheme.surface
                    }
                    val shape = RoundedCornerShape(if (isRoot) 18.dp else 14.dp)

                    Surface(
                        shape = shape,
                        color = cardBg,
                        tonalElevation = if (isRoot || isSelected || isHovered) 6.dp else 2.dp,
                        shadowElevation = if (isRoot || isSelected || isHovered) 8.dp else 1.dp,
                        modifier = Modifier
                            .offset(x = pn.left.dp, y = pn.top.dp)
                            .width(pn.width.dp)
                            .height(pn.height.dp)
                            .graphicsLayer { alpha = if (isEmphasized) 1f else 0.28f }
                            .pointerInput(pn.node.id) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val isHoverInput = event.changes.any {
                                            it.type == PointerType.Stylus || it.type == PointerType.Mouse
                                        }
                                        if (!isHoverInput) continue
                                        when (event.type) {
                                            PointerEventType.Enter, PointerEventType.Move -> {
                                                if (hoveredNodeId != pn.node.id) hoveredNodeId = pn.node.id
                                            }
                                            PointerEventType.Exit -> {
                                                if (hoveredNodeId == pn.node.id) hoveredNodeId = null
                                            }
                                            else -> Unit
                                        }
                                    }
                                }
                            }
                            .border(
                                width = when {
                                    isSelected -> 2.6.dp
                                    isHovered -> 2.3.dp
                                    isRoot -> 2.2.dp
                                    pn.node.level == 1 -> 1.7.dp
                                    else -> 1.1.dp
                                },
                                color = if (isSelected || isHovered) branchColor else branchColor.copy(alpha = if (isRoot) 0.95f else 0.65f),
                                shape = shape,
                            )
                            .clip(shape)
                            .clickable {
                                selectedNodeId = if (selectedNodeId == pn.node.id) null else pn.node.id
                            }
                            .testTag("concept_node_${pn.node.id}"),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = pn.node.label,
                                style = when (pn.node.level) {
                                    0 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    1 -> MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                                    else -> MaterialTheme.typography.labelMedium
                                },
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Hint pill at top-left
            if (selectedNodeId == null) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .border(1.dp, extra.border, RoundedCornerShape(999.dp)),
                ) {
                    Text(
                        text = "Pellizca para zoom · Toca un concepto",
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.mutedText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Floating Zoom Controls (all >= 48.dp touch targets)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 4.dp,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = if (selectedNodeId != null) 188.dp else 14.dp)
                    .border(1.dp, extra.border, RoundedCornerShape(16.dp)),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = {
                            val next = (scale * 1.25f).coerceIn(0.35f, 2.5f)
                            val f = next / scale
                            offsetX = viewWpx / 2f - (viewWpx / 2f - offsetX) * f
                            offsetY = viewHpx / 2f - (viewHpx / 2f - offsetY) * f
                            scale = next
                        },
                        modifier = Modifier.testTag("concept_map_zoom_in"),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Acercar", modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = "${(scale * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = extra.mutedText,
                    )
                    IconButton(
                        onClick = {
                            val next = (scale / 1.25f).coerceIn(0.35f, 2.5f)
                            val f = next / scale
                            offsetX = viewWpx / 2f - (viewWpx / 2f - offsetX) * f
                            offsetY = viewHpx / 2f - (viewHpx / 2f - offsetY) * f
                            scale = next
                        },
                        modifier = Modifier.testTag("concept_map_zoom_out"),
                    ) {
                        Icon(Icons.Outlined.Remove, contentDescription = "Alejar", modifier = Modifier.size(20.dp))
                    }
                    IconButton(
                        onClick = { fitToScreen() },
                        modifier = Modifier.testTag("concept_map_fit"),
                    ) {
                        Icon(Icons.Outlined.CenterFocusStrong, contentDescription = "Ajustar vista", modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Bottom Detail Card for Selected Node
            AnimatedVisibility(
                visible = selectedNodeId != null,
                enter = fadeIn() + slideInVertically(
                    initialOffsetY = { it / 2 },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp),
            ) {
                // Lookup O(1) vía nodeByIdMap (antes era O(n) sobre map.nodes
                // en cada recomposición del AnimatedVisibility).
                val node = selectedNodeId?.let { nodeByIdMap[it] }
                if (node != null) {
                    SelectedConceptCard(
                        node = node,
                        map = map,
                        nodeByIdMap = nodeByIdMap,
                        onSelectNode = { targetId -> selectedNodeId = targetId },
                        onChangeMode = onOpenConfig,
                        onClose = { selectedNodeId = null },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectedConceptCard(
    node: ConceptNode,
    map: ConceptMapData,
    nodeByIdMap: Map<String, ConceptNode>,
    onSelectNode: (String) -> Unit,
    onChangeMode: () -> Unit,
    onClose: () -> Unit,
) {
    val extra = LocalChatColors.current
    val incoming = remember(node.id, map) { map.edges.filter { it.toId == node.id } }
    val outgoing = remember(node.id, map) { map.edges.filter { it.fromId == node.id } }
    val levelLabel = when (node.level) {
        0 -> "Concepto central"
        1 -> "Rama principal"
        else -> "Subconcepto"
    }
    val branchColor = if (node.level == 0) extra.accent else Color(ConceptMapPalette.branchColorInt(node.group, extra.isDark))

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .border(1.dp, branchColor.copy(alpha = 0.55f), RoundedCornerShape(20.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(branchColor),
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = levelLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = branchColor,
                    )
                    Text(
                        text = node.label,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cerrar detalle", modifier = Modifier.size(20.dp))
                }
            }
            if (incoming.isNotEmpty() || outgoing.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    incoming.forEach { e ->
                        // Lookup O(1) vía nodeByIdMap (antes O(n) sobre map.nodes).
                        val from = nodeByIdMap[e.fromId] ?: return@forEach
                        RelationChip(
                            text = if (e.label.isNotBlank()) "← ${e.label}: ${from.label}" else "← ${from.label}",
                            accent = branchColor,
                            onClick = { onSelectNode(from.id) },
                        )
                    }
                    outgoing.forEach { e ->
                        val to = nodeByIdMap[e.toId] ?: return@forEach
                        RelationChip(
                            text = if (e.label.isNotBlank()) "${e.label} → ${to.label}" else "→ ${to.label}",
                            accent = branchColor,
                            onClick = { onSelectNode(to.id) },
                        )
                    }
                }
            }
            if (node.level == 0) {
                TextButton(
                    onClick = onChangeMode,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cambiar creatividad (${map.mode.label})")
                }
            }
        }
    }
}

@Composable
private fun RelationChip(
    text: String,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.12f),
        modifier = Modifier
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun ConceptMapOutlineView(
    map: ConceptMapData,
    nodeByIdMap: Map<String, ConceptNode>,
    onSaveAsNote: () -> Unit,
    onCopyOutline: () -> Unit,
) {
    val extra = LocalChatColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Proposiciones (${map.edges.size})",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = extra.accent,
        )
        map.edges.forEach { edge ->
            // Lookup O(1) vía nodeByIdMap. Antes: O(n) × 2 por edge.
            // Con 100 edges y 50 nodes, esto pasa de ~5000 iteraciones a ~200.
            val from = nodeByIdMap[edge.fromId] ?: return@forEach
            val to = nodeByIdMap[edge.toId] ?: return@forEach
            val groupCol = Color(ConceptMapPalette.branchColorInt(if (to.level == 0) from.group else to.group, extra.isDark))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, extra.border, RoundedCornerShape(14.dp)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(groupCol),
                    )
                    Text(
                        text = from.label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (edge.label.isNotBlank()) {
                            Text(
                                text = edge.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = groupCol,
                                maxLines = 1,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = groupCol,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = to.label,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onCopyOutline, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copiar")
            }
            Button(
                onClick = onSaveAsNote,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
            ) {
                Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("A Notas")
            }
        }
    }
}

@Composable
private fun ConceptMapMermaidView(
    map: ConceptMapData,
    onCopy: () -> Unit,
    onShare: () -> Unit,
) {
    val extra = LocalChatColors.current
    val mermaidCode = remember(map) { map.toMermaid() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Renderizado nativo sin WebView para ahorrar RAM y evitar sobrecalentamiento. Puedes copiar este código Mermaid para usarlo en Obsidian, Notion o GitHub.",
            style = MaterialTheme.typography.bodySmall,
            color = extra.mutedText,
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = extra.codeBackground,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, extra.border, RoundedCornerShape(16.dp)),
        ) {
            Text(
                text = mermaidCode,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 20.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(16.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onCopy,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copiar Mermaid")
            }
            OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Compartir")
            }
        }
    }
}

@Composable
fun ConceptMapConfigDialog(
    title: String = "Configurar mapa conceptual",
    initialMode: ConceptMapMode = ConceptMapMode.STRICT,
    initialTemperature: Double = initialMode.temperature,
    initialDensity: ConceptMapDensity = ConceptMapDensity.COMPACT,
    confirmLabel: String = "Crear mapa",
    onDismiss: () -> Unit,
    onConfirm: (ConceptMapMode, Double, ConceptMapDensity) -> Unit,
) {
    val extra = LocalChatColors.current
    var temperature by remember { mutableFloatStateOf(initialTemperature.toFloat().coerceIn(0f, 1.2f)) }
    var density by remember { mutableStateOf(initialDensity) }
    val activeMode = ConceptMapMode.fromTemperature(temperature.toDouble())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Hub, contentDescription = null, tint = extra.accent)
                Text(title, maxLines = 2)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Elige qué tanto debe ceñirse el modelo a tu texto:",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )
                ConceptMapMode.entries.forEach { preset ->
                    val selected = activeMode == preset
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) extra.accentSoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) extra.accent else extra.border,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { temperature = preset.temperature.toFloat() }
                            .testTag("concept_mode_${preset.name.lowercase()}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = modeIcon(preset),
                                contentDescription = null,
                                tint = if (selected) extra.accent else extra.mutedText,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${preset.label} · Temp ${"%.2f".format(preset.temperature)}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selected) extra.accent else MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = preset.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extra.mutedText,
                                )
                            }
                        }
                    }
                }

                // Fine-grained Temperature Slider
                Column(modifier = Modifier.padding(top = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Temperatura de inferencia",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text(
                            text = "%.2f".format(temperature),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = extra.accent,
                        )
                    }
                    Slider(
                        value = temperature,
                        onValueChange = { temperature = it },
                        valueRange = 0f..1.2f,
                        colors = SliderDefaults.colors(
                            thumbColor = extra.accent,
                            activeTrackColor = extra.accent,
                        ),
                        modifier = Modifier.testTag("concept_temp_slider"),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Fiel (0.0)", style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
                        Text("Creativa (1.2)", style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
                    }
                }

                // Density toggle for speed/RAM balance
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ConceptMapDensity.entries.forEach { d ->
                        val selected = density == d
                        FilterChip(
                            selected = selected,
                            onClick = { density = d },
                            label = {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(d.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("concept_density_${d.name.lowercase()}"),
                        )
                    }
                }
                Text(
                    text = density.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.mutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val temp = temperature.toDouble()
                    onConfirm(ConceptMapMode.fromTemperature(temp), temp, density)
                },
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                modifier = Modifier.testTag("concept_map_confirm_btn"),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

private fun modeIcon(mode: ConceptMapMode) = when (mode) {
    ConceptMapMode.STRICT -> Icons.Outlined.Verified
    ConceptMapMode.BALANCED -> Icons.Outlined.Tune
    ConceptMapMode.CREATIVE -> Icons.Outlined.AutoAwesome
}
