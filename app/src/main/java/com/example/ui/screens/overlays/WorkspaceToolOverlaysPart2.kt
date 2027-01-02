package com.example.ui.screens.overlays

import com.example.ui.viewmodel.*
import com.example.ui.viewmodel.openNotes
import com.example.ui.viewmodel.addOrUpdateNote
import com.example.ui.viewmodel.deleteNote
import com.example.ui.viewmodel.updateFavoriteTag
import com.example.ui.viewmodel.deleteFavorite
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.FavoriteItem
import com.example.data.model.TextProcessing
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.ToolOverlay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun NotesListView(overlay: ToolOverlay.NotesList, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    val tags = remember(overlay.notes) { TextProcessing.extractTags(overlay.notes) }
    var editing by remember { mutableStateOf<Pair<Int, String>?>(null) }

    val filtered = remember(overlay.notes, overlay.activeTag) {
        overlay.notes.mapIndexed { i, n -> i to n }.filter { (_, text) ->
            overlay.activeTag.isEmpty() || text.contains(overlay.activeTag, ignoreCase = true)
        }
    }

    OverlayScaffold(
        title = "Notas rápidas",
        onBack = { viewModel.dismissOverlay() },
        actions = {
            IconButton(onClick = { editing = -1 to "" }) {
                Icon(Icons.Outlined.Add, contentDescription = "Nueva nota")
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (tags.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = overlay.activeTag.isEmpty(),
                        onClick = { viewModel.openNotes("") },
                        label = { Text("Todas") },
                    )
                    tags.forEach { t ->
                        key(t) {
                            FilterChip(
                                selected = overlay.activeTag == t,
                                onClick = { viewModel.openNotes(if (overlay.activeTag == t) "" else t) },
                                label = { Text(t) },
                            )
                        }
                    }
                }
            }
            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Usa #etiqueta para organizar tus notas.", color = extra.mutedText)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered, key = { it.first }) { (idx, note) ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, extra.border, RoundedCornerShape(18.dp))
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { editing = idx to note },
                        ) {
                            Text(note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                        }
                    }
                }
            }
        }
    }

    editing?.let { (idx, initial) ->
        var text by remember(idx, initial) { mutableStateOf(initial) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (idx < 0) "Nueva nota" else "Editar nota") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("Usa #etiqueta para ordenarla") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addOrUpdateNote(idx, text)
                    editing = null
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    if (idx >= 0) viewModel.deleteNote(idx)
                    editing = null
                }) { Text(if (idx >= 0) "Borrar" else "Cancelar", color = if (idx >= 0) StatusError else MaterialTheme.colorScheme.primary) }
            },
        )
    }
}

@Composable
internal fun FavoritesListView(overlay: ToolOverlay.FavoritesList, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    val fmt = remember { SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("es")) }
    var search by remember(overlay.query) { mutableStateOf(overlay.query) }
    var taggingItem by remember { mutableStateOf<FavoriteItem?>(null) }

    val normalizedFavorites by remember(overlay.favorites) {
        derivedStateOf {
            overlay.favorites.map { fav ->
                fav to TextProcessing.normalizeForSearch("${fav.text} ${fav.contactName} ${fav.tag}")
            }
        }
    }
    val filtered by remember {
        derivedStateOf {
            val norm = TextProcessing.normalizeForSearch(search.trim())
            if (norm.isEmpty()) {
                normalizedFavorites.map { it.first }.reversed()
            } else {
                normalizedFavorites.filter { it.second.contains(norm) }.map { it.first }.reversed()
            }
        }
    }

    OverlayScaffold(title = "Favoritos", onBack = { viewModel.dismissOverlay() }) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Buscar en favoritos o #etiqueta…") },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            )
            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No hay mensajes favoritos.", color = extra.mutedText)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = filtered,
                        key = { fav -> "${fav.timestamp}_${fav.text.hashCode()}" },
                    ) { fav ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth().border(1.dp, extra.border, RoundedCornerShape(18.dp)),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    val dateLabel = remember(fav.timestamp) {
                                        if (fav.timestamp > 0) fmt.format(Date(fav.timestamp)) else ""
                                    }
                                    Text(
                                        "${fav.contactName} · $dateLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extra.accent,
                                    )
                                    if (fav.tag.isNotBlank()) {
                                        Text(fav.tag, style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
                                    }
                                }
                                Text(fav.text, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                    IconButton(onClick = { taggingItem = fav }) {
                                        Icon(Icons.Outlined.Tag, contentDescription = "Etiquetar", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = {
                                        context.getSystemService(ClipboardManager::class.java)
                                            ?.setPrimaryClip(ClipData.newPlainText("favorito", fav.text))
                                        Toast.makeText(context, "Copiado", Toast.LENGTH_SHORT).show()
                                    }) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { viewModel.deleteFavorite(fav) }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Quitar", tint = StatusError, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    taggingItem?.let { item ->
        var tagText by remember(item) { mutableStateOf(item.tag.removePrefix("#")) }
        AlertDialog(
            onDismissRequest = { taggingItem = null },
            title = { Text("Etiqueta") },
            text = { OutlinedTextField(value = tagText, onValueChange = { tagText = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateFavoriteTag(item, tagText)
                    taggingItem = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { taggingItem = null }) { Text("Cancelar") } },
        )
    }
}
