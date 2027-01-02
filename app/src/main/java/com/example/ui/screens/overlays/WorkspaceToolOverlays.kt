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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.ToolOverlay

@Composable
internal fun ArchivedListView(overlay: ToolOverlay.ArchivedList, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    OverlayScaffold(title = "Conversaciones archivadas", onBack = { viewModel.dismissOverlay() }) {
        if (overlay.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No hay conversaciones archivadas.", color = extra.mutedText)
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(overlay.items, key = { it.fileName }) { item ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, extra.border, RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { viewModel.openArchived(item) },
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text(item.contactName, style = MaterialTheme.typography.bodySmall, color = extra.mutedText)
                            }
                            IconButton(onClick = { viewModel.deleteArchived(item) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TasksListView(overlay: ToolOverlay.TasksList, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    OverlayScaffold(
        title = "Tareas",
        onBack = { viewModel.dismissOverlay() },
        actions = {
            if (overlay.tasks.any { it.completedSteps == it.totalSteps }) {
                TextButton(onClick = { viewModel.clearCompletedTasks() }) {
                    Text("Limpiar")
                }
            }
        },
    ) {
        if (overlay.tasks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Sin tareas registradas.", color = extra.mutedText)
            }
        } else {
            val reversedTasks = remember(overlay.tasks) { overlay.tasks.reversed() }
            LazyColumn(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(reversedTasks, key = { it.index }) { task ->
                    val done = task.completedSteps == task.totalSteps
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().border(1.dp, extra.border, RoundedCornerShape(18.dp)),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                null,
                                tint = if (done) StatusSuccess else extra.mutedText,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${task.contactName} · ${task.completedSteps}/${task.totalSteps}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                )
                                Text(
                                    task.promptPreview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extra.mutedText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { viewModel.deleteTask(task.index) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Quitar")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DocQAResultView(overlay: ToolOverlay.DocQAResult, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    var followUp by remember { mutableStateOf("") }
    var showSources by remember { mutableStateOf(false) }
    OverlayScaffold(title = overlay.question, subtitle = overlay.docName, onBack = { viewModel.dismissOverlay() }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().border(1.dp, extra.border, RoundedCornerShape(18.dp)),
            ) {
                Box(Modifier.padding(16.dp)) {
                    MarkdownMessageContent(rawText = overlay.answer, collapsible = false)
                }
            }
            OutlinedButton(onClick = { showSources = !showSources }) {
                Text(if (showSources) "Ocultar fragmentos" else "¿De dónde salió?")
            }
            if (showSources) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        overlay.sourceExcerpts,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
            OutlinedTextField(
                value = followUp,
                onValueChange = { followUp = it },
                label = { Text("Otra pregunta sobre este texto") },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    val q = followUp
                    followUp = ""
                    viewModel.askDocumentByName(overlay.docName, q)
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
            ) { Text("Preguntar") }
        }
    }
}
