package com.example.ui.screens.overlays

import com.example.ui.viewmodel.*
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DocumentInfo
import com.example.ui.screens.conceptmap.ConceptMapConfigDialog
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.SourcePurpose
import com.example.ui.viewmodel.ToolOverlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
