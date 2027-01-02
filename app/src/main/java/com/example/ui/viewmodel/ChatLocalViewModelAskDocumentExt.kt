@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.model.ConceptMapData
import com.example.data.model.ConceptMapDensity
import com.example.data.model.ConceptMapMode
import com.example.data.model.ConceptMapParser
import com.example.data.model.TextProcessing
import com.example.ui.screens.conceptmap.renderConceptMapToWebp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun ChatLocalViewModel.askDocument(docName: String, docText: String, question: String) {

    val q = question.trim()

    if (q.isEmpty()) return

    val keywords = TextProcessing.extractKeywords(q)

    val joined = run {

        val chunks = docText.windowed(1500, 1200, true)

            .sortedByDescending { chunk ->

                val norm = TextProcessing.normalizeForSearch(chunk)

                keywords.count { it in norm }

            }.take(3)

        chunks.joinToString("\n\n— — —\n\n") to chunks

    }

    val (joinedExcerpts, chunks) = joined

    val docPath = _uiState.value.documents.firstOrNull { it.name == docName }?.file?.absolutePath.orEmpty()

    executePrompt(

        title = "Consultando documento",

        prompt = "TEXTO:\n${chunks.joinToString("\n…\n")}\n\nPregunta: $q\n\nResponde en español solo con ese texto. Si no está, dilo.",

    ) { answer ->

        _uiState.update {

            it.copy(toolOverlay = ToolOverlay.DocQAResult(docName, docPath, q, answer, joinedExcerpts))

        }

    }

}

fun ChatLocalViewModel.askDocumentByName(docName: String, question: String) {

    val q = question.trim()

    if (q.isEmpty()) return

    val doc = _uiState.value.documents.firstOrNull { it.name == docName } ?: run {

        emitToast("El documento ya no está disponible")

        return

    }

    viewModelScope.launch {

        val docText = withContext(Dispatchers.IO) {

            runCatching { doc.file.readText() }.getOrDefault("")

        }

        if (docText.isBlank()) {

            emitToast("No se pudo leer el documento")

            return@launch

        }

        askDocument(docName, docText, q)

    }

}

fun ChatLocalViewModel.openConceptMapViewer(map: ConceptMapData) {

    runCatching { repo.saveConceptMapPipeFormat(map.title, map.toPipeFormat()) }

    _uiState.update { it.copy(toolOverlay = ToolOverlay.ConceptMapViewer(map)) }

}

fun ChatLocalViewModel.generateMindMap(

    title: String,

    text: String,

    mode: ConceptMapMode = ConceptMapMode.STRICT,

    temperature: Double = mode.temperature,

    density: ConceptMapDensity = ConceptMapDensity.COMPACT,

) {

    val safeTemp = temperature.coerceIn(0.0, 1.2)

    val effectiveMode = ConceptMapMode.fromTemperature(safeTemp)

    val prompt = ConceptMapParser.buildPrompt(text, effectiveMode, density)

    val sys = ConceptMapParser.systemInstructionFor(effectiveMode)

    executePrompt(

        title = "Mapa conceptual (${effectiveMode.label})",

        prompt = prompt,

        systemInstruction = sys,

        temperature = safeTemp,

        topK = ConceptMapMode.topKFor(safeTemp),

        topP = ConceptMapMode.topPFor(safeTemp),

        progressLabel = { partial ->

            val count = partial.lines().count { it.count { c -> c == '|' } >= 3 || it.contains("-->") }

            if (count > 0) "Trazando nodos ($count encontrados)…" else "Analizando conceptos…"

        },

    ) { result ->

        val mapData = ConceptMapParser.parse(

            rawOutput = result,

            sourceTitle = title,

            sourceText = text,

            mode = effectiveMode,

            temperature = safeTemp,

            density = density,

        )

        runCatching { repo.saveConceptMapPipeFormat(mapData.title, mapData.toPipeFormat()) }

        _uiState.update { it.copy(toolOverlay = ToolOverlay.ConceptMapViewer(mapData)) }

    }

}

fun ChatLocalViewModel.shareConceptMapImage(map: ConceptMapData, isDark: Boolean, accentColorArgb: Int) {

    viewModelScope.launch {

        runCatching {

            withContext(Dispatchers.IO) {

                renderConceptMapToWebp(getApplication(), map, isDark, accentColorArgb)

            }

        }.onSuccess { file ->

            _events.tryEmit(UiEvent.ShareImage(file, map.title))

        }.onFailure { err ->

            emitToast("No se pudo exportar la imagen: ${err.message ?: "error"}")

        }

    }

}



// ---------- Notes & Favorites (see ChatLocalViewModelNotesExt.kt) ----------

// ---------- Archived & Tasks ----------

fun ChatLocalViewModel.openArchivedList(isGroup: Boolean) {

    val items = repo.loadArchivedChats().filter { it.isGroup == isGroup }.reversed()

    _uiState.update { it.copy(toolOverlay = ToolOverlay.ArchivedList(isGroup, items)) }

}

fun ChatLocalViewModel.openTasksList() {

    _uiState.update { it.copy(toolOverlay = ToolOverlay.TasksList(repo.loadTasks())) }

}

fun ChatLocalViewModel.clearCompletedTasks() {

    repo.clearCompletedTasks()

    val tasks = repo.loadTasks()

    _uiState.update {

        it.copy(

            toolOverlay = ToolOverlay.TasksList(tasks),

            tasks = tasks,

        )

    }

}

fun ChatLocalViewModel.deleteTask(index: Int) {

    repo.deleteTaskAt(index)

    val tasks = repo.loadTasks()

    _uiState.update {

        it.copy(

            toolOverlay = ToolOverlay.TasksList(tasks),

            tasks = tasks,

        )

    }

}



// ---------- Stories ----------

fun ChatLocalViewModel.openStories() {

    _uiState.update { it.copy(toolOverlay = ToolOverlay.StoriesList(repo.loadStories())) }

}

fun ChatLocalViewModel.startNewStory(theme: String) {

    val clean = theme.replace('\n', ' ').ifBlank { "Aventura" }

    val file = File(repo.storiesDir, "${System.currentTimeMillis()}.txt")

    continueStory(file, clean, "Empieza la historia.")

}
