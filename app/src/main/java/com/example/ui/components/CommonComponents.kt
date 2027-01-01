package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.Agent
import com.example.data.model.TextProcessing
import com.example.ui.theme.AvatarSwatches
import com.example.ui.theme.HighlightActive
import com.example.ui.theme.HighlightAll
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalChatColors
import kotlin.math.abs

@Composable
fun AgentAvatar(
    name: String,
    agent: Agent? = null,
    isGroup: Boolean = false,
    size: Dp = 48.dp,
) {
    val colorIdx = agent?.colorIndex ?: (abs(name.hashCode()) % AvatarSwatches.size)
    val baseColor = AvatarSwatches.getOrElse(colorIdx) { AvatarSwatches.first() }
    val emoji = agent?.avatarEmoji.orEmpty()

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(baseColor.copy(alpha = 0.95f), baseColor.copy(alpha = 0.65f)),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        when {
            emoji.isNotBlank() -> Text(
                text = emoji,
                fontSize = (size.value * 0.44f).sp,
            )
            isGroup -> Icon(
                imageVector = Icons.Rounded.Groups,
                contentDescription = name,
                tint = Color.White,
                modifier = Modifier.size(size * 0.52f),
            )
            name == "Asistente" -> Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = name,
                tint = Color.White,
                modifier = Modifier.size(size * 0.5f),
            )
            else -> Text(
                text = name.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = (size.value * 0.4f).sp,
                ),
            )
        }
    }
}

@Composable
fun EmptyStateArt(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_chats)
    } else null

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AsyncImage(
            model = R.drawable.img_empty_chats,
            contentDescription = title,
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(140.dp)
                .clip(RoundedCornerShape(28.dp)),
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = LocalChatColors.current.mutedText,
        )
    }
}

@Composable
fun StreamingPulseIndicator(author: String) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "dotAlpha",
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .alpha(alpha)
                .clip(CircleShape)
                .background(LocalChatColors.current.accent),
        )
        Text(
            text = "$author está escribiendo…",
            style = MaterialTheme.typography.labelMedium,
            color = LocalChatColors.current.accent,
        )
    }
}

@Composable
fun SectionHeader(title: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = LocalChatColors.current.accent,
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

private sealed interface MdBlock {
    data class TextBlock(val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
}

private val mdFenceRegex = Regex("```([a-zA-Z0-9_+#-]*)\\n([\\s\\S]*?)```")
private val mdBulletRegex = Regex("^(\\s*)[*-] ")
private val mdTokenRegex = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`|(?<![\\w*])\\*(?![\\s*])([^*]+?)(?![\\s*])\\*(?![\\w*])")

private fun splitMarkdownBlocks(raw: String): List<MdBlock> {
    val blocks = ArrayList<MdBlock>(4)
    var lastEnd = 0
    for (m in mdFenceRegex.findAll(raw)) {
        if (m.range.first > lastEnd) {
            val textPart = raw.substring(lastEnd, m.range.first).trim('\n')
            if (textPart.isNotEmpty()) blocks.add(MdBlock.TextBlock(textPart))
        }
        blocks.add(
            MdBlock.CodeBlock(
                language = m.groupValues[1].ifBlank { "código" },
                code = m.groupValues[2].trimEnd('\n'),
            ),
        )
        lastEnd = m.range.last + 1
    }
    if (lastEnd < raw.length) {
        val tail = raw.substring(lastEnd).trim('\n')
        if (tail.isNotEmpty()) blocks.add(MdBlock.TextBlock(tail))
    }
    if (blocks.isEmpty() && raw.isNotEmpty()) blocks.add(MdBlock.TextBlock(raw))
    return blocks
}

@Composable
fun MarkdownMessageContent(
    rawText: String,
    searchQuery: String = "",
    isActiveMatch: Boolean = false,
    collapsible: Boolean = true,
) {
    val context = LocalContext.current
    val extraColors = LocalChatColors.current
    var expanded by remember(rawText) { mutableStateOf(false) }
    val isLong = collapsible && rawText.length > 1400 && searchQuery.isBlank()
    val shownText = remember(rawText, expanded, isLong) {
        if (isLong && !expanded) rawText.take(1200) + "…" else rawText
    }
    // splitMarkdownBlocks solo cuando cambia el texto mostrado realmente
    val blocks = remember(shownText) { splitMarkdownBlocks(shownText) }

    Column(
        modifier = Modifier.animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.TextBlock -> {
                    // AnnotatedString cacheado; cuando searchQuery está vacío no hace falta normalizar en cada frame
                    val annotated = remember(block.text, searchQuery, isActiveMatch, extraColors.codeBackground) {
                        formatInlineMarkdown(
                            text = block.text,
                            codeBg = extraColors.codeBackground,
                            query = searchQuery,
                            isActiveMatch = isActiveMatch,
                        )
                    }
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                is MdBlock.CodeBlock -> {
                    var copied by remember { mutableStateOf(false) }
                    Surface(
                        color = extraColors.codeBackground,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, extraColors.border, RoundedCornerShape(12.dp)),
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(extraColors.border.copy(alpha = 0.35f))
                                    .padding(start = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = block.language.lowercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = extraColors.mutedText,
                                )
                                IconButton(
                                    onClick = {
                                        context.getSystemService(ClipboardManager::class.java)
                                            ?.setPrimaryClip(ClipData.newPlainText("code", block.code))
                                        copied = true
                                        Toast.makeText(context, "Código copiado", Toast.LENGTH_SHORT).show()
                                    },
                                ) {
                                    Icon(
                                        imageVector = if (copied) Icons.Rounded.Check else Icons.Outlined.ContentCopy,
                                        contentDescription = "Copiar código",
                                        tint = if (copied) extraColors.accent else extraColors.mutedText,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Text(
                                text = block.code,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    lineHeight = 19.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            }
        }

        if (isLong) {
            Text(
                text = if (expanded) "Ver menos" else "Ver respuesta completa",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = extraColors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 4.dp, horizontal = 2.dp),
            )
        }
    }
}

/**
 * OPTIMIZADO:
 * - Si query está vacío, evita normalizar (stripAccents + lowercase) el texto completo.
 * - Reutiliza un StringBuilder para construir el AnnotatedString.
 */
private fun formatInlineMarkdown(
    text: String,
    codeBg: Color,
    query: String,
    isActiveMatch: Boolean,
): AnnotatedString = buildAnnotatedString {
    val lines = text.lines()
    for (lineIdx in lines.indices) {
        val rawLine = lines[lineIdx]
        if (lineIdx > 0) append("\n")
        val isHeading = rawLine.trimStart().startsWith("#")
        if (isHeading) {
            val start = length
            append(rawLine.trimStart('#', ' ').replace("**", ""))
            addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp), start, length)
        } else {
            val line = rawLine.replace(mdBulletRegex, "$1• ")
            var cursor = 0
            for (m in mdTokenRegex.findAll(line)) {
                if (m.range.first > cursor) append(line.substring(cursor, m.range.first))
                val spanStart = length
                when {
                    m.groups[1] != null -> {
                        append(m.groupValues[1])
                        addStyle(SpanStyle(fontWeight = FontWeight.Bold), spanStart, length)
                    }
                    m.groups[2] != null -> {
                        append(" ${m.groupValues[2]} ")
                        addStyle(
                            SpanStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                background = codeBg,
                                fontSize = 13.sp,
                            ),
                            spanStart,
                            length,
                        )
                    }
                    else -> {
                        append(m.groupValues[3])
                        addStyle(SpanStyle(fontStyle = FontStyle.Italic), spanStart, length)
                    }
                }
                cursor = m.range.last + 1
            }
            if (cursor < line.length) append(line.substring(cursor))
        }
    }

    // Solo aplicar highlight si hay query — evita 2 normalizaciones completas del texto
    if (query.isNotBlank()) {
        val normalizedQuery = TextProcessing.normalizeForSearch(query.trim())
        if (normalizedQuery.isNotEmpty()) {
            val fullPlain = toString()
            val normFull = TextProcessing.normalizeForSearch(fullPlain)
            var pos = normFull.indexOf(normalizedQuery)
            val bg = if (isActiveMatch) HighlightActive else HighlightAll
            while (pos >= 0) {
                val end = (pos + normalizedQuery.length).coerceAtMost(fullPlain.length)
                if (pos < end) {
                    addStyle(SpanStyle(background = bg, color = Color.Black), pos, end)
                }
                pos = normFull.indexOf(normalizedQuery, pos + normalizedQuery.length)
            }
        }
    }
}