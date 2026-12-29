package com.example.ui.screens

import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import coil.compose.AsyncImage
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.InvertColors
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DocumentInfo
import com.example.data.model.TextProcessing
import com.example.ui.theme.LocalChatColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

private sealed interface MarkdownDocBlock {
    data class Heading(val level: Int, val text: String) : MarkdownDocBlock
    data class Paragraph(val text: String) : MarkdownDocBlock
    // Solo guardamos la ruta relativa: el File se resuelve on-demand al dibujar.
    data class ImageBlock(val alt: String, val relativePath: String, val pageNumber: Int) : MarkdownDocBlock
}

private data class FigureIndexItem(
    val title: String,
    val relativePath: String,
    val pageNumber: Int,
    val lazyIndex: Int,
)

private data class ParsedMarkdownDocument(
    val blocks: List<MarkdownDocBlock>,
    val figures: List<FigureIndexItem>,
)

private val mdImageLineRegex = Regex("^!\\[([^]]*)]\\(([^)]+)\\)$")
private val mdPageHeadingRegex = Regex("^##\\s+P[aá]gina\\s+(\\d+)\\b", RegexOption.IGNORE_CASE)

private fun parseMarkdownDocument(docFile: File, baseDir: File): ParsedMarkdownDocument {
    val baseCanonical = runCatching { baseDir.canonicalPath }.getOrNull()
    val blocks = mutableListOf<MarkdownDocBlock>()
    val figures = mutableListOf<FigureIndexItem>()
    val paragraphBuffer = StringBuilder()
    var currentPage = 0

    fun flushParagraph() {
        val text = paragraphBuffer.toString().trim()
        if (text.isNotEmpty()) {
            blocks += MarkdownDocBlock.Paragraph(text)
        }
        paragraphBuffer.clear()
    }

    runCatching {
        docFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { rawLine ->
                val line = rawLine.trimEnd('\r')
                val trimmed = line.trim()
                if (trimmed.startsWith("<!--") && trimmed.endsWith("-->")) return@forEach

                val imgMatch = mdImageLineRegex.find(trimmed)
                if (imgMatch != null) {
                    flushParagraph()
                    val alt = imgMatch.groupValues[1].ifBlank { "Figura" }
                    val rel = imgMatch.groupValues[2].trim()
                    val target = File(baseDir, rel)
                    val safe = baseCanonical != null && runCatching {
                        target.canonicalPath.startsWith(baseCanonical + File.separator)
                    }.getOrDefault(false)
                    if (safe && target.exists() && target.isFile) {
                        val lazyIdx = blocks.size
                        blocks += MarkdownDocBlock.ImageBlock(
                            alt = alt,
                            relativePath = rel,
                            pageNumber = currentPage,
                        )
                        figures += FigureIndexItem(
                            title = alt,
                            relativePath = rel,
                            pageNumber = currentPage,
                            lazyIndex = lazyIdx,
                        )
                    } else {
                        blocks += MarkdownDocBlock.Paragraph("[$alt]")
                    }
                    return@forEach
                }

                when {
                    trimmed.startsWith("# ") -> {
                        flushParagraph()
                        blocks += MarkdownDocBlock.Heading(1, trimmed.removePrefix("# ").trim())
                    }
                    trimmed.startsWith("## ") -> {
                        flushParagraph()
                        val pageMatch = mdPageHeadingRegex.find(trimmed)
                        if (pageMatch != null) {
                            currentPage = pageMatch.groupValues[1].toIntOrNull() ?: currentPage
                        }
                        blocks += MarkdownDocBlock.Heading(2, trimmed.removePrefix("## ").trim())
                    }
                    trimmed.startsWith("### ") -> {
                        flushParagraph()
                        blocks += MarkdownDocBlock.Heading(3, trimmed.removePrefix("### ").trim())
                    }
                    trimmed.isEmpty() -> flushParagraph()
                    else -> {
                        if (paragraphBuffer.isNotEmpty()) paragraphBuffer.append('\n')
                        paragraphBuffer.append(line)
                    }
                }
            }
        }
    }
    flushParagraph()
    return ParsedMarkdownDocument(blocks = blocks, figures = figures)
}

/**
 * Decodifica un bitmap sampled. Acepta un `maxDimension` adaptativo al tamaño de pantalla.
 * Usa RGB_565 para reducir ~50% la memoria respecto a ARGB_8888.
 */
fun decodeSampledBitmap(file: File, maxDimension: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDimension) {
        sample *= 2
    }
    return runCatching {
        BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            },
        )
    }.getOrNull()
}

private val invertColorFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentMarkdownViewer(
    doc: DocumentInfo,
    docsDir: File,
    onBack: () -> Unit,
    onExportPdf: () -> Unit,
) {
    val extra = LocalChatColors.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var parsedDoc by remember(doc.file.path) { mutableStateOf<ParsedMarkdownDocument?>(null) }
    var zoomedImage by remember { mutableStateOf<Pair<String, String>?>(null) } // alt to relativePath
    var showFigureIndex by remember { mutableStateOf(false) }

    // Incluye lastModified para invalidar si el archivo cambia en disco.
    LaunchedEffect(doc.file.path, doc.lastModified) {
        parsedDoc = withContext(Dispatchers.IO) {
            parseMarkdownDocument(doc.file, docsDir)
        }
    }

    val figures by remember(parsedDoc) {
        derivedStateOf { parsedDoc?.figures.orEmpty() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("doc_viewer_back_button"),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
            }
            Text(
                text = doc.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (figures.isNotEmpty()) {
                TextButton(
                    onClick = { showFigureIndex = true },
                    modifier = Modifier.testTag("doc_viewer_figures_index_button"),
                ) {
                    Icon(
                        Icons.Outlined.Collections,
                        contentDescription = null,
                        tint = extra.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Figuras (${figures.size})", color = extra.accent, maxLines = 1)
                }
            }
            TextButton(
                onClick = onExportPdf,
                modifier = Modifier.testTag("doc_viewer_export_pdf_button"),
            ) {
                Icon(
                    Icons.Outlined.PictureAsPdf,
                    contentDescription = null,
                    tint = extra.accent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("PDF", color = extra.accent)
            }
        }
        HorizontalDivider(color = extra.border)

        val currentDoc = parsedDoc
        if (currentDoc == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = extra.accent)
            }
        } else if (currentDoc.blocks.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Este documento está vacío.", color = extra.mutedText)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                // Evita precargar items fuera de pantalla de más.
            ) {
                itemsIndexed(
                    items = currentDoc.blocks,
                    key = { idx, block ->
                        when (block) {
                            is MarkdownDocBlock.ImageBlock -> "img_${idx}_${block.relativePath}"
                            else -> "txt_$idx"
                        }
                    },
                ) { _, block ->
                    when (block) {
                        is MarkdownDocBlock.Heading -> {
                            val style = when (block.level) {
                                1 -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                                2 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                                else -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            }
                            Column(modifier = Modifier.fillMaxWidth().padding(top = if (block.level <= 2) 8.dp else 4.dp)) {
                                Text(
                                    text = block.text,
                                    style = style,
                                    color = if (block.level == 2) extra.accent else MaterialTheme.colorScheme.onSurface,
                                )
                                if (block.level == 2) {
                                    Spacer(Modifier.height(4.dp))
                                    HorizontalDivider(color = extra.border)
                                }
                            }
                        }
                        is MarkdownDocBlock.Paragraph -> {
                            Text(
                                text = block.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        is MarkdownDocBlock.ImageBlock -> {
                            // Resolvemos File on-demand y lo memoizamos por ruta.
                            val file = remember(block.relativePath) { File(docsDir, block.relativePath) }
                            LazyMarkdownImageItem(
                                alt = block.alt,
                                file = file,
                                onClick = { zoomedImage = block.alt to block.relativePath },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFigureIndex && figures.isNotEmpty()) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var filterQuery by remember { mutableStateOf("") }
        val filteredFigures by remember(figures) {
            derivedStateOf {
                val q = TextProcessing.normalizeForSearch(filterQuery.trim())
                if (q.isEmpty()) figures
                else figures.filter { item ->
                    TextProcessing.normalizeForSearch("${item.title} ${item.relativePath} pagina ${item.pageNumber}").contains(q)
                }
            }
        }

        ModalBottomSheet(
            onDismissRequest = { showFigureIndex = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Índice de figuras (${figures.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = { Text("Buscar figura, tabla o página…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (filterQuery.isNotEmpty()) {
                            IconButton(onClick = { filterQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("figure_index_search_input"),
                )
                if (filteredFigures.isEmpty()) {
                    Text(
                        text = "No hay figuras que coincidan con «$filterQuery».",
                        style = MaterialTheme.typography.bodyMedium,
                        color = extra.mutedText,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = filteredFigures,
                            key = { "${it.lazyIndex}_${it.relativePath}" },
                        ) { item ->
                            FigureIndexRow(
                                item = item,
                                file = remember(item.relativePath) { File(docsDir, item.relativePath) },
                                onClick = {
                                    showFigureIndex = false
                                    scope.launch { listState.animateScrollToItem(item.lazyIndex) }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    zoomedImage?.let { (alt, relPath) ->
        val file = remember(relPath) { File(docsDir, relPath) }
        ZoomableFigureDialog(
            alt = alt,
            file = file,
            onDismiss = { zoomedImage = null },
        )
    }
}

@Composable
private fun FigureIndexRow(
    item: FigureIndexItem,
    file: File,
    onClick: () -> Unit,
) {
    val extra = LocalChatColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("figure_index_item_${item.lazyIndex}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Collections,
                    contentDescription = null,
                    tint = extra.mutedText,
                    modifier = Modifier.size(20.dp),
                )
                AsyncImage(
                    model = rgb565Request(file, 128),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (item.pageNumber > 0) "Página ${item.pageNumber}" else file.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.accent,
                )
            }
        }
    }
}

@Composable
private fun LazyMarkdownImageItem(
    alt: String,
    file: File,
    onClick: () -> Unit,
) {
    val extra = LocalChatColors.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag("doc_viewer_image_item"),
    ) {
        Column {
            AsyncImage(
                model = rgb565Request(file, 1080),
                contentDescription = alt,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            if (alt.isNotBlank() && alt != "Figura") {
                Text(
                    text = alt,
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.mutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun rgb565Request(file: File, size: Int): ImageRequest {
    val context = LocalContext.current
    return remember(file.absolutePath, file.lastModified(), size) {
        ImageRequest.Builder(context)
            .data(file)
            .size(size)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .build()
    }
}

@Composable
fun ZoomableFigureDialog(
    alt: String,
    file: File,
    onDismiss: () -> Unit,
) {
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var invertColors by remember { mutableStateOf(false) }
    var bitmap by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(file.absolutePath) {
        // Recycle del bitmap anterior antes de cargar uno nuevo.
        bitmap?.takeIf { !it.isRecycled }?.recycle()
        bitmap = null
        // 1600 es suficiente para zoom 5x en pantallas típicas y ahorra ~35% vs 2048.
        bitmap = withContext(Dispatchers.IO) { decodeSampledBitmap(file, maxDimension = 1600) }
    }
    DisposableEffect(file.absolutePath) {
        onDispose {
            bitmap?.takeIf { !it.isRecycled }?.recycle()
            bitmap = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f)),
        ) {
            val bmp = bitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = alt,
                    contentScale = ContentScale.Fit,
                    colorFilter = if (invertColors) invertColorFilter else null,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = newScale
                                offset = if (newScale > 1.02f) offset + pan else Offset.Zero
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            } else {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            // Top controls bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("zoom_viewer_close_button"),
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cerrar vista", tint = Color.White)
                }
                Text(
                    text = alt,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (scale > 1.05f) {
                    IconButton(onClick = { scale = 1f; offset = Offset.Zero }) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = "Restablecer zoom", tint = Color.White)
                    }
                }
                if (isDarkTheme || invertColors) {
                    IconButton(
                        onClick = { invertColors = !invertColors },
                        modifier = Modifier.testTag("zoom_viewer_invert_button"),
                    ) {
                        Icon(
                            Icons.Outlined.InvertColors,
                            contentDescription = if (invertColors) "Quitar inversión de colores" else "Invertir colores",
                            tint = if (invertColors) Color(0xFF4ADE80) else Color.White,
                        )
                    }
                }
            }
        }
    }
}