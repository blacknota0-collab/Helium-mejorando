@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.example.data.model.ContactItem
import com.example.data.model.PdfImportMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun ChatLocalViewModel.deleteSkill(index: Int) {

    val list = repo.loadSkills().toMutableList()

    if (index in list.indices) {

        list.removeAt(index)

        repo.saveSkills(list)

        refreshSkills()

    }

}

fun ChatLocalViewModel.learnSkillFromChat(contact: ContactItem) {

    val msgs = repo.loadMessages(contact.file)

    if (!engine.isModelPresent || msgs.size < 2) {

        emitToast("Primero conversa un poco con el modelo cargado")

        return

    }

    val transcript = msgs.takeLast(6).joinToString("\n") {

        "${if (it.isUser) "Usuario" else "IA"}: ${it.text.takeLast(700)}"

    }

    executePrompt(

        title = "Creando skill…",

        prompt = "$transcript\n\nResume lo aprendido como una guía reutilizable de máximo 60 palabras. " +

            "Primera línea: un título corto. Después: los pasos. No incluyas datos personales.",

        progressLabel = { "Extrayendo guía reutilizable…" },

    ) { result ->

        val lines = result.lines()

        val title = lines.firstOrNull()?.trim(' ', '#', '*')?.take(50).orEmpty().ifBlank { "Nueva skill" }

        val body = lines.drop(1).joinToString("\n").trim()

        saveSkill(title, body)

    }

}

fun ChatLocalViewModel.importDocumentUri(uri: Uri) {

    val meta = docProcessor.queryDocumentMeta(uri)

    if (meta.extension == "pdf") {

        viewModelScope.launch {

            val totalPages = withContext(Dispatchers.IO) { docProcessor.countPdfPages(uri) }

            _uiState.update {

                it.copy(pendingPdfImport = PendingPdfImport(uri, meta.displayName, meta.sizeBytes, totalPages))

            }

        }

        return

    }

    activeTaskJob = viewModelScope.launch {

        _uiState.update {

            it.copy(isBusy = true, toolOverlay = ToolOverlay.Busy("Importando documento", "Leyendo archivo…", true))

        }

        try {

            val (name, content) = docProcessor.importDocument(uri = uri) { msg ->

                _uiState.update { it.copy(toolOverlay = ToolOverlay.Busy("Importando documento", msg, true)) }

            }

            repo.saveDocument(name, content)

            refreshDocs()

            emitToast("Documento añadido: $name")

        } catch (_: kotlinx.coroutines.CancellationException) {

            emitToast("Importación cancelada")

        } catch (e: Throwable) {

            emitToast("No se pudo leer: ${e.message}")

        } finally {

            _uiState.update { it.copy(isBusy = false, toolOverlay = null) }

        }

    }

}

fun ChatLocalViewModel.confirmPdfImport(

    mode: PdfImportMode,

    startPage: Int = 1,

    endPage: Int = Int.MAX_VALUE,

) {

    val pending = _uiState.value.pendingPdfImport ?: return

    _uiState.update {

        it.copy(

            pendingPdfImport = null,

            isBusy = true,

            toolOverlay = ToolOverlay.Busy(

                title = "Convirtiendo PDF a Markdown",

                message = "Preparando documento…",

                cancellable = true,

                progress = 0f,

            ),

        )

    }

    stopRequested = false

    activeTaskJob = viewModelScope.launch {

        try {

            val result = docProcessor.importPdfToMarkdown(

                uri = pending.uri,

                displayName = pending.displayName,

                sizeBytes = pending.sizeBytes,

                mode = mode,

                docsDir = repo.docsDir,

                startPage = startPage,

                endPage = endPage,

            ) { currentPage, totalPages, status ->

                val ratio = currentPage.toFloat() / totalPages.coerceAtLeast(1)

                _uiState.update {

                    it.copy(

                        toolOverlay = ToolOverlay.Busy(

                            title = "Convirtiendo PDF a Markdown",

                            message = status,

                            cancellable = true,

                            progress = ratio,

                        ),

                    )

                }

            }

            refreshDocs()

            val msg = when {

                result.reusedCache -> "PDF ya procesado · reutilizando .md guardado"

                result.figureCount > 0 -> "PDF guardado: ${result.pageCount} págs. · ${result.figureCount} fig. WebP"

                else -> "PDF guardado: ${result.pageCount} págs. (.md ultra liviano)"

            }

            emitToast(msg)

        } catch (_: kotlinx.coroutines.CancellationException) {

            emitToast("Conversión de PDF cancelada")

        } catch (e: Throwable) {

            emitToast("No se pudo convertir el PDF: ${e.message}")

        } finally {

            _uiState.update { it.copy(isBusy = false, toolOverlay = null) }

        }

    }

}

fun ChatLocalViewModel.cancelPdfImport() {

    _uiState.update { it.copy(pendingPdfImport = null) }

}

fun ChatLocalViewModel.importMarkdownUri(uri: Uri) {

    viewModelScope.launch {

        runCatching { docProcessor.parseMarkdownFile(uri) }

            .onSuccess { md -> _uiState.update { it.copy(pendingMarkdownImport = md) } }

            .onFailure { emitToast("No se pudo importar: ${it.message}") }

    }

}
