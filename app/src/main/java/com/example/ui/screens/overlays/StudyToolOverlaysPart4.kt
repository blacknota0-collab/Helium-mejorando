package com.example.ui.screens.overlays

import com.example.ui.viewmodel.*
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.ToolOverlay

@Composable
internal fun StoriesListView(overlay: ToolOverlay.StoriesList, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    var showNewDialog by remember { mutableStateOf(false) }

    OverlayScaffold(
        title = "Juego de historias",
        onBack = { viewModel.dismissOverlay() },
        actions = {
            TextButton(onClick = { showNewDialog = true }) { Text("＋ Nueva") }
        },
    ) {
        if (overlay.stories.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Sin historias aún", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text("Crea una aventura interactiva guardada localmente.", color = extra.mutedText, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { showNewDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text("Empezar historia") }
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(overlay.stories, key = { it.file.path }) { story ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, extra.border, RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { viewModel.openStory(story) },
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(story.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text(
                                    remember(story.content) {
                                        story.content.takeLast(90).replace('\n', ' ')
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extra.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { viewModel.deleteStory(story) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Borrar", tint = StatusError)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewDialog) {
        var customTheme by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text("Elige un género") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    STORY_GENRES.forEach { genre ->
                        key(genre) {
                            ListItem(
                                headlineContent = { Text(genre) },
                                modifier = Modifier.clickable {
                                    showNewDialog = false
                                    viewModel.startNewStory(genre)
                                },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customTheme,
                        onValueChange = { customTheme = it },
                        label = { Text("Otro tema o protagonista") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showNewDialog = false
                    viewModel.startNewStory(customTheme)
                }) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showNewDialog = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
internal fun StoryPlayView(overlay: ToolOverlay.StoryPlay, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    var decision by remember(overlay.story.content) { mutableStateOf("") }
    var readAll by remember { mutableStateOf(false) }
    val latestScene = remember(overlay.story.content) {
        overlay.story.content.substringAfterLast("\n\n» ").substringAfter("\n")
    }

    OverlayScaffold(
        title = overlay.story.title,
        onBack = { viewModel.openStories() },
        actions = {
            IconButton(onClick = { viewModel.emitShare(overlay.story.content) }) {
                Icon(Icons.Outlined.Share, contentDescription = "Compartir historia")
            }
            TextButton(onClick = { readAll = !readAll }) {
                Text(if (readAll) "Escena" else "Todo")
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().border(1.dp, extra.border, RoundedCornerShape(20.dp)),
            ) {
                Box(Modifier.padding(18.dp)) {
                    MarkdownMessageContent(rawText = if (readAll) overlay.story.content else latestScene, collapsible = false)
                }
            }
            if (!readAll) {
                OutlinedTextField(
                    value = decision,
                    onValueChange = { decision = it },
                    label = { Text("1, 2, 3 o escribe lo que haces") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        viewModel.continueStory(
                            overlay.story.file,
                            overlay.story.title.substringBefore(" ·"),
                            decision.ifBlank { "seguir adelante" },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text("Continuar historia") }
            }
        }
    }
}
