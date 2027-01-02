package com.example.ui.components


import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.Agent
import com.example.ui.theme.AvatarSwatches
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

internal sealed interface MdBlock {
    data class TextBlock(val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
}

internal val mdFenceRegex = Regex("```([a-zA-Z0-9_+#-]*)\\n([\\s\\S]*?)```")

internal val mdBulletRegex = Regex("^(\\s*)[*-] ")

internal val mdTokenRegex = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`|(?<![\\w*])\\*(?![\\s*])([^*]+?)(?![\\s*])\\*(?![\\w*])")

internal fun splitMarkdownBlocks(raw: String): List<MdBlock> {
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
