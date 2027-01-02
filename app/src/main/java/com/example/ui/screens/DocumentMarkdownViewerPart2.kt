package com.example.ui.screens

import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DocumentInfo
import com.example.data.model.TextProcessing
import com.example.ui.theme.LocalChatColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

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
