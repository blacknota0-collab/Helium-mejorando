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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DocumentInfo
import com.example.data.model.FavoriteItem
import com.example.data.model.TextProcessing
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.screens.conceptmap.ConceptMapConfigDialog
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.SourcePurpose
import com.example.ui.viewmodel.ToolOverlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PromptStudioView(overlay: ToolOverlay.PromptStudio, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    var idea by remember { mutableStateOf("") }
    var positive by remember(overlay.positive) { mutableStateOf(overlay.positive) }
    var negative by remember(overlay.negative) { mutableStateOf(overlay.negative) }
    val selectedStyles = remember { mutableStateListOf<String>() }

    val posTokens by remember { derivedStateOf { TextProcessing.estimateTokens(positive) } }
    val negTokens by remember { derivedStateOf { TextProcessing.estimateTokens(negative) } }

    OverlayScaffold(title = "Prompt Studio · Local Dream", onBack = { viewModel.dismissOverlay() }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = idea,
                onValueChange = { idea = it },
                label = { Text("Describe tu imagen en español") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                promptStudioStyles.keys.forEach { label ->
                    key(label) {
                        val active = label in selectedStyles
                        FilterChip(
                            selected = active,
                            onClick = { if (active) selectedStyles.remove(label) else selectedStyles.add(label) },
                            label = { Text(label) },
                        )
                    }
                }
            }
            Button(
                onClick = {
                    val styleStr = selectedStyles.joinToString(", ") { promptStudioStyles.getValue(it) }
                    viewModel.generateImagePrompt(idea, styleStr)
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
            ) { Text("Generar prompt optimizado") }

            if (positive.isNotBlank()) {
                OutlinedTextField(
                    value = positive,
                    onValueChange = { positive = it },
                    label = { Text("Positivo · aprox. $posTokens/77 tokens") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = negative,
                    onValueChange = { negative = it },
                    label = { Text("Negativo · aprox. $negTokens/77 tokens") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("positivo", positive))
                            Toast.makeText(context, "Positivo copiado", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Copiar pos.") }
                    OutlinedButton(
                        onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("negativo", negative))
                            Toast.makeText(context, "Negativo copiado", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Copiar neg.") }
                }
                Button(
                    onClick = { viewModel.openImageStudio(initialPrompt = positive, initialNegative = negative) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text("Generar en Estudio Local") }
                OutlinedButton(
                    onClick = { viewModel.launchLocalDream() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Abrir Local Dream") }
            }
        }
    }
}

@Composable
internal fun SourcePickerView(
    overlay: ToolOverlay.SourcePicker,
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    onScanCamera: () -> Unit,
    onScanGallery: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var showPaste by remember { mutableStateOf(false) }
    var showDocSelect by remember { mutableStateOf(false) }
    var pendingTextForQuiz by remember { mutableStateOf<String?>(null) }
    var pendingDocForQA by remember { mutableStateOf<DocumentInfo?>(null) }
    var pendingTextForMap by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun handleSource(name: String, text: String) {
        when (overlay.purpose) {
            SourcePurpose.QUIZ -> pendingTextForQuiz = text
            SourcePurpose.DOC_QA -> {
                val doc = state.documents.firstOrNull { it.name == name }
                if (doc != null) {
                    pendingDocForQA = doc
                } else {
                    viewModel.emitToast("El documento ya no está disponible")
                }
            }
            SourcePurpose.MIND_MAP -> pendingTextForMap = name to text
        }
    }

    OverlayScaffold(title = overlay.title, onBack = { viewModel.dismissOverlay() }) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionRowButton("📄 Elegir un documento guardado") {
                if (state.documents.isEmpty()) viewModel.emitToast("Añade documentos en Biblioteca")
                else showDocSelect = true
            }
            ActionRowButton("✍ Escribir o pegar texto") { showPaste = true }
            ActionRowButton("📷 Tomar una foto (OCR)") { onScanCamera() }
            ActionRowButton("🖼 Elegir imagen de la galería (OCR)") { onScanGallery() }
        }
    }

    if (showPaste) {
        var pasted by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPaste = false },
            title = { Text("Tu texto") },
            text = { OutlinedTextField(value = pasted, onValueChange = { pasted = it }, minLines = 5) },
            confirmButton = {
                TextButton(onClick = {
                    showPaste = false
                    if (pasted.isNotBlank()) handleSource("Texto escrito", pasted)
                }) { Text("Usar") }
            },
            dismissButton = { TextButton(onClick = { showPaste = false }) { Text("Cancelar") } },
        )
    }

    if (showDocSelect) {
        AlertDialog(
            onDismissRequest = { showDocSelect = false },
            title = { Text("Elige un documento") },
            text = {
                LazyColumn {
                    items(state.documents, key = { it.file.path }) { doc ->
                        ListItem(
                            headlineContent = { Text(doc.name) },
                            modifier = Modifier.clickable {
                                showDocSelect = false
                                when (overlay.purpose) {
                                    SourcePurpose.DOC_QA -> pendingDocForQA = doc
                                    else -> {
                                        scope.launch {
                                            val content = withContext(Dispatchers.IO) {
                                                runCatching { doc.file.readText() }.getOrDefault("")
                                            }
                                            handleSource(doc.name, content)
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDocSelect = false }) { Text("Cerrar") } },
        )
    }

    pendingTextForQuiz?.let { quizText ->
        AlertDialog(
            onDismissRequest = { pendingTextForQuiz = null },
            title = { Text("¿Cuántas preguntas?") },
            text = {
                Column {
                    QUIZ_COUNT_OPTIONS.forEach { count ->
                        key(count) {
                            ListItem(
                                headlineContent = { Text("$count preguntas") },
                                modifier = Modifier.clickable {
                                    pendingTextForQuiz = null
                                    viewModel.generateQuizFromText(quizText, count)
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pendingTextForQuiz = null }) { Text("Cancelar") } },
        )
    }

    pendingDocForQA?.let { doc ->
        var question by remember(doc) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingDocForQA = null },
            title = { Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("¿Qué quieres saber?") },
                    minLines = 2,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val q = question
                    question = ""
                    pendingDocForQA = null
                    viewModel.askDocumentByName(doc.name, q)
                }) { Text("Preguntar") }
            },
            dismissButton = { TextButton(onClick = { pendingDocForQA = null }) { Text("Cancelar") } },
        )
    }

    pendingTextForMap?.let { (name, text) ->
        ConceptMapConfigDialog(
            title = "Mapa conceptual de $name",
            onDismiss = { pendingTextForMap = null },
            onConfirm = { mode, temp, density ->
                pendingTextForMap = null
                viewModel.generateMindMap(name, text, mode, temp, density)
            },
        )
    }
}

@Composable
internal fun DocPickerView(
    overlay: ToolOverlay.DocPicker,
    state: MainUiState,
    viewModel: ChatLocalViewModel,
) {
    val extra = LocalChatColors.current
    OverlayScaffold(title = overlay.title, onBack = { viewModel.dismissOverlay() }) {
        LazyColumn(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.documents, key = { it.file.path }) { doc ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, extra.border, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { viewModel.handleDocSelected(doc, overlay.purpose) },
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(doc.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        if (doc.folder.isNotBlank()) {
                            Text("📁 ${doc.folder}", style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
                        }
                    }
                }
            }
        }
    }
}
