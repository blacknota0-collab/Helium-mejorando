package com.example.ui.components.chat

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.ContactItem
import com.example.ui.theme.LocalChatColors
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun InlineChatFigureCard(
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
