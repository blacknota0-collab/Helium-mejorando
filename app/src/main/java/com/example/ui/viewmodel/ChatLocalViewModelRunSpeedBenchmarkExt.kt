@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.example.data.model.ContactItem
import com.example.data.model.DocumentInfo
import com.example.data.model.ModelSlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun ChatLocalViewModel.runSpeedBenchmark() {

    if (!engine.isModelPresent || _uiState.value.isBusy) {

        emitToast(if (_uiState.value.isBusy) "Espera a que termine" else "Primero elige un modelo")

        return

    }

    val targetSlot = engine.currentLoadedSlot ?: if (engine.isFastPresent) ModelSlot.FAST else ModelSlot.PRO

    viewModelScope.launch {

        _uiState.update {

            it.copy(isBusy = true, toolOverlay = ToolOverlay.Busy("Midiendo velocidad (${targetSlot.shortLabel})", "Cargando modelo…"))

        }

        var startMs = 0L

        var chunks = 0

        var lastUiUpdateMs = 0L

        val result = runCatching {

            engine.runSingleTurn(

                slot = targetSlot,

                maxTokens = maxTokensFor(targetSlot),

                prompt = "Escribe un párrafo corto sobre el mar.",

                onChunk = {

                    if (it.isNotEmpty()) {

                        if (startMs == 0L) startMs = System.currentTimeMillis()

                        chunks++

                        val now = System.currentTimeMillis()

                        if (now - lastUiUpdateMs >= 200L) {

                            lastUiUpdateMs = now

                            _uiState.update { s ->

                                s.copy(toolOverlay = ToolOverlay.Busy("Midiendo velocidad (${targetSlot.shortLabel})", "Generando… ($chunks actualizaciones)"))

                            }

                        }

                    }

                },

            )

        }

        _uiState.update { it.copy(isBusy = false) }

        val label = if (result.isSuccess && chunks > 0) {

            val secs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L) / 1000f

            val chars = result.getOrDefault("").length

            "${targetSlot.shortLabel}: ≈ ${"%.1f".format(chars / secs)} car./s (${"%.1f".format(secs)} s)"

        } else {

            "Error: ${result.exceptionOrNull()?.message ?: "sin respuesta"}"

        }

        _uiState.update { it.copy(toolOverlay = ToolOverlay.ModelStatus(engine.getDeviceMemoryInfo(), label)) }

    }

}



// ---------- Settings & Backups (see ChatLocalViewModelSettingsExt.kt) ----------

fun ChatLocalViewModel.openDocumentViewer(doc: DocumentInfo) {

    _uiState.update { it.copy(toolOverlay = ToolOverlay.DocumentViewer(doc)) }

}

fun ChatLocalViewModel.prepareDocumentPdfExport(doc: DocumentInfo) {

    viewModelScope.launch {

        val content = runCatching { withContext(Dispatchers.IO) { doc.file.readText() } }

            .getOrElse {

                emitToast("No se pudo leer el documento")

                return@launch

            }

        val baseName = doc.file.nameWithoutExtension.ifBlank { "documento" }

        _uiState.update {

            it.copy(pendingExportContent = PendingExport(baseName, content, imageBaseDir = repo.docsDir))

        }

        _events.tryEmit(UiEvent.Toast("Elige dónde guardar el PDF"))

    }

}

fun ChatLocalViewModel.prepareExport(contact: ContactItem) {

    val msgs = repo.loadMessages(contact.file)

    if (msgs.isEmpty()) {

        emitToast("No hay mensajes para exportar")

        return

    }

    val body = buildString {

        appendLine("# ${contact.name}")

        appendLine()

        msgs.forEach { m ->

            appendLine("### ${if (m.isUser) "Tú" else m.author}")

            appendLine(m.text)

            appendLine()

        }

    }

    _uiState.update { it.copy(pendingExportContent = PendingExport(contact.name, body, imageBaseDir = repo.photosDir)) }

}

fun ChatLocalViewModel.finishExport(uri: Uri, asPdf: Boolean) {

    val pending = _uiState.value.pendingExportContent ?: return

    _uiState.update { it.copy(pendingExportContent = null) }

    viewModelScope.launch {

        runCatching {

            backupManager.exportContent(

                uri = uri,

                content = pending.content,

                asPdf = asPdf,

                imageBaseDir = pending.imageBaseDir,

            )

        }

            .onSuccess { emitToast(if (asPdf) "PDF guardado ✅" else "Archivo exportado ✅") }

            .onFailure { emitToast("No se pudo exportar: ${it.message}") }

    }

}

fun ChatLocalViewModel.clearPendingExport() = _uiState.update { it.copy(pendingExportContent = null) }



// ---------- Reminders ----------

fun ChatLocalViewModel.openReminder(contact: ContactItem, text: String) {

    _uiState.update { it.copy(pendingReminder = contact to text) }

}

fun ChatLocalViewModel.clearReminder() = _uiState.update { it.copy(pendingReminder = null) }
