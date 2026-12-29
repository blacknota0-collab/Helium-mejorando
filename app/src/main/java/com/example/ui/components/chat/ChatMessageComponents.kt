package com.example.ui.components.chat

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.ChatMessage
import com.example.data.model.ConceptMapData
import com.example.data.model.ConceptMapParser
import com.example.data.model.ContactItem
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.screens.ZoomableFigureDialog
import com.example.ui.screens.conceptmap.ConceptMapInlinePreviewCard
import com.example.ui.theme.LocalChatColors
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(
    message: ChatMessage,
    showAuthor: Boolean,
    timeText: String,
    photoFile: File?,
    isSelected: Boolean,
    searchQuery: String,
    isActiveMatch: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onExpandConceptMap: (ConceptMapData) -> Unit = {},
    docsDir: File? = null,
    onPhotoClick: () -> Unit = {},
) {
    val extra = LocalChatColors.current
    var zoomedFigure by remember { mutableStateOf<Pair<String, File>?>(null) }
    val shape = remember(message.isUser) {
        if (message.isUser) RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)
        else RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
    }
    val bubbleColor = when {
        isSelected -> extra.accent.copy(alpha = 0.30f)
        message.isUser -> extra.myBubble
        else -> extra.otherBubble
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
    ) {
        if (photoFile != null && photoFile.exists()) {
            val ctx = LocalContext.current
            val req = remember(photoFile.absolutePath) {
                ImageRequest.Builder(ctx)
                    .data(photoFile)
                    .size(440)
                    .bitmapConfig(Bitmap.Config.RGB_565)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = req,
                contentDescription = "Imagen adjunta",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .widthIn(max = 220.dp)
                    .height(180.dp)
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(
                        width = if (isSelected) 3.dp else 0.dp,
                        color = if (isSelected) extra.accent else Color.Transparent,
                        shape = RoundedCornerShape(16.dp),
                    )
                    .combinedClickable(onClick = onPhotoClick, onLongClick = onLongClick),
                alpha = if (isSelected) 0.6f else 1f,
            )
        }
        Surface(
            shape = shape,
            color = bubbleColor,
            modifier = Modifier
                .widthIn(max = 320.dp)
                .border(
                    width = if (isSelected || isActiveMatch) 1.5.dp else 1.dp,
                    color = when {
                        isSelected -> extra.accent
                        isActiveMatch -> extra.accent
                        message.isUser -> Color.Transparent
                        else -> extra.border
                    },
                    shape = shape,
                )
                .clip(shape)
                .semantics(mergeDescendants = true) {}
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = 14.dp,
                    vertical = if (compact) 7.dp else 10.dp,
                ),
            ) {
                if (showAuthor) {
                    Text(
                        text = message.author,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = extra.accent,
                    )
                    Spacer(Modifier.height(2.dp))
                }
                // Cachear el parseo de mapa conceptual: solo recalcular si cambia el texto
                val splitMap = remember(message.text, message.isUser) {
                    if (message.isUser) null else ConceptMapParser.splitChatReply(message.text)
                }
                if (splitMap != null) {
                    if (splitMap.leadingText.isNotBlank()) {
                        MarkdownTextWithInlineFigures(
                            rawText = splitMap.leadingText,
                            docsDir = docsDir,
                            searchQuery = searchQuery,
                            isActiveMatch = isActiveMatch,
                            onZoomFigure = { alt, file -> zoomedFigure = alt to file },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    ConceptMapInlinePreviewCard(
                        map = splitMap.map,
                        onExpand = { onExpandConceptMap(splitMap.map) },
                    )
                    if (splitMap.trailingText.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        MarkdownTextWithInlineFigures(
                            rawText = splitMap.trailingText,
                            docsDir = docsDir,
                            searchQuery = searchQuery,
                            isActiveMatch = isActiveMatch,
                            onZoomFigure = { alt, file -> zoomedFigure = alt to file },
                        )
                    }
                } else {
                    MarkdownTextWithInlineFigures(
                        rawText = message.text,
                        docsDir = if (message.isUser) null else docsDir,
                        searchQuery = searchQuery,
                        isActiveMatch = isActiveMatch,
                        onZoomFigure = { alt, file -> zoomedFigure = alt to file },
                    )
                }
                if (timeText.isNotEmpty() || (!message.isUser && (message.modelTag.isNotBlank() || message.tokensPerSec > 0f))) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (!message.isUser && message.tokensPerSec > 0f) {
                            Text(
                                text = "%.1f tok/s".format(message.tokensPerSec),
                                style = MaterialTheme.typography.labelSmall,
                                color = extra.accent,
                            )
                        }
                        if (!message.isUser && message.modelTag.isNotBlank()) {
                            Surface(
                                color = if (message.modelTag == "E4B") extra.accentSoft else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(5.dp),
                            ) {
                                Text(
                                    text = message.modelTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (message.modelTag == "E4B") extra.accent else extra.mutedText,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                        if (timeText.isNotEmpty()) {
                            Text(
                                text = timeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = extra.mutedText,
                            )
                        }
                    }
                }
            }
        }
    }

    zoomedFigure?.let { (alt, file) ->
        ZoomableFigureDialog(
            alt = alt,
            file = file,
            onDismiss = { zoomedFigure = null },
        )
    }
}

private val chatMdImageRegex = Regex("!\\[([^]]*)]\\(([^)]+)\\)")

@Composable
private fun MarkdownTextWithInlineFigures(
    rawText: String,
    docsDir: File?,
    searchQuery: String,
    isActiveMatch: Boolean,
    onZoomFigure: (alt: String, file: File) -> Unit,
) {
    if (docsDir == null || !rawText.contains("![")) {
        MarkdownMessageContent(
            rawText = rawText,
            searchQuery = searchQuery,
            isActiveMatch = isActiveMatch,
        )
        return
    }
    // Cachear canonicalPath para evitar IO por recomposición
    val baseCanonical = remember(docsDir) { runCatching { docsDir.canonicalPath }.getOrNull() }
    val segments = remember(rawText, docsDir.absolutePath, baseCanonical) {
        val out = ArrayList<Triple<String, String, File?>>(4)
        var cursor = 0
        for (match in chatMdImageRegex.findAll(rawText)) {
            if (match.range.first > cursor) {
                val before = rawText.substring(cursor, match.range.first).trim()
                if (before.isNotEmpty()) out.add(Triple(before, "", null))
            }
            val alt = match.groupValues[1].ifBlank { "Figura" }
            val rel = match.groupValues[2].trim()
            val candidate = File(docsDir, rel)
            val safe = baseCanonical != null && runCatching {
                candidate.canonicalPath.startsWith(baseCanonical + File.separator)
            }.getOrDefault(false)
            if (safe && candidate.exists() && candidate.isFile) {
                out.add(Triple("", alt, candidate))
            } else {
                out.add(Triple("[$alt]", "", null))
            }
            cursor = match.range.last + 1
        }
        if (cursor < rawText.length) {
            val tail = rawText.substring(cursor).trim()
            if (tail.isNotEmpty()) out.add(Triple(tail, "", null))
        }
        out
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((text, alt, imgFile) in segments) {
            if (imgFile != null) {
                InlineChatFigureCard(
                    alt = alt,
                    file = imgFile,
                    onClick = { onZoomFigure(alt, imgFile) },
                )
            } else if (text.isNotEmpty()) {
                MarkdownMessageContent(
                    rawText = text,
                    searchQuery = searchQuery,
                    isActiveMatch = isActiveMatch,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InlineChatFigureCard(
    alt: String,
    file: File,
    onClick: () -> Unit,
) {
    val extra = LocalChatColors.current
    var showActions by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    // Size limitado: evita decodificar a resolución completa (ahorra RAM en chats con muchas figuras)
    val req = remember(file.absolutePath) {
        ImageRequest.Builder(ctx)
            .data(file)
            .size(720)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .crossfade(true)
            .build()
    }

    if (showActions) {
        PhotoActionsDialog(file = file, onView = onClick, onDismiss = { showActions = false })
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onClick, onLongClick = { showActions = true })
            .testTag("chat_inline_figure_card"),
    ) {
        Column {
            AsyncImage(
                model = req,
                contentDescription = alt,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp)),
            )
            Text(
                text = alt,
                style = MaterialTheme.typography.labelSmall,
                color = extra.mutedText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
fun StarterSuggestions(
    contact: ContactItem,
    onPick: (String) -> Unit,
) {
    val extra = LocalChatColors.current
    val suggestions = when {
        contact.isStudyMode -> listOf(
            "Explícame el tema principal de mis documentos",
            "Hazme 3 preguntas de repaso rápidas",
            "Resume los conceptos clave en viñetas",
        )
        contact.isGroup -> listOf(
            "Analicen cómo organizar un proyecto desde cero",
            "Escriban y revisen una guía paso a paso",
            "Den tres ideas creativas y evalúen la mejor",
        )
        else -> listOf(
            "Resume un texto largo en 5 puntos clave",
            "Explícame un tema complejo de forma sencilla",
            "Ayúdame a redactar un mensaje claro y profesional",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = extra.accent,
            modifier = Modifier.size(32.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Conversa con ${contact.name}",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "100% privado y local en tu dispositivo",
            style = MaterialTheme.typography.bodySmall,
            color = extra.mutedText,
        )
        Spacer(Modifier.height(18.dp))
        suggestions.forEach { prompt ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .border(1.dp, extra.border, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onPick(prompt) },
            ) {
                Text(
                    text = prompt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}