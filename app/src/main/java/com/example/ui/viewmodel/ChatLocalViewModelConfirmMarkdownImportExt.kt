@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.viewModelScope
import com.example.data.model.Agent
import com.example.data.model.ContactItem
import com.example.data.model.DocumentInfo
import com.example.data.model.ModelSlot
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun ChatLocalViewModel.confirmMarkdownImport(asAgent: Boolean) {

    val md = _uiState.value.pendingMarkdownImport ?: return

    _uiState.update { it.copy(pendingMarkdownImport = null) }

    if (asAgent) {

        val existingNames = repo.loadAgents().map { it.name }.toSet()

        var candidate = md.title

        var i = 2

        while (candidate in existingNames) candidate = "${md.title} ${i++}"

        saveAgent(Agent(candidate, md.body.take(4000), temperature = 0.4), isEdit = false)

        selectTab(MainTab.CHATS)

    } else {

        saveSkill(md.title, md.body.take(600))

    }

}

fun ChatLocalViewModel.dismissMarkdownImport() = _uiState.update { it.copy(pendingMarkdownImport = null) }

fun ChatLocalViewModel.setDocumentOwner(doc: DocumentInfo, owner: String) {

    repo.setDocumentOwner(doc.file, owner)

    refreshDocs()

}

fun ChatLocalViewModel.setDocumentFolder(doc: DocumentInfo, folder: String) {

    repo.setDocumentFolder(doc.file, folder)

    refreshDocs()

}

fun ChatLocalViewModel.deleteDocument(doc: DocumentInfo) {

    repo.deleteDocument(doc.file)

    refreshDocs()

}

fun ChatLocalViewModel.scanImageForText(uri: Uri, deleteAfter: Boolean = false) {

    viewModelScope.launch {

        _uiState.update {

            it.copy(toolOverlay = ToolOverlay.Busy("Escaneando texto", "Analizando imagen con OCR…", false))

        }

        val text = runCatching { docProcessor.extractTextFromImage(uri) }.getOrDefault("")

        if (deleteAfter) runCatching { getApplication<Application>().contentResolver.delete(uri, null, null) }

        if (text.isBlank()) {

            _uiState.update { it.copy(toolOverlay = null) }

            emitToast("No encontré texto legible en la imagen")

        } else {

            _uiState.update { it.copy(toolOverlay = ToolOverlay.SharedTextAction(text)) }

        }

    }

}

fun ChatLocalViewModel.prepareChatPhoto(contact: ContactItem, uri: Uri, tempFileToDelete: File? = null) {

    viewModelScope.launch {

        runCatching { docProcessor.saveScaledChatPhoto(uri, repo.photosDir) }

            .onSuccess { file -> _uiState.update { it.copy(pendingPhotoSend = PendingPhotoSend(contact, file)) } }

            .onFailure { emitToast("No se pudo abrir la foto: ${it.message}") }

        if (tempFileToDelete != null) {

            runCatching { tempFileToDelete.delete() }

        }

    }

}

fun ChatLocalViewModel.confirmPhotoSend(question: String, forceConceptMap: Boolean = false) {

    val pending = _uiState.value.pendingPhotoSend ?: return

    _uiState.update { it.copy(pendingPhotoSend = null) }

    openChat(pending.contact)

    val effectiveQuestion = when {

        forceConceptMap -> "Crea un mapa conceptual con la información visible en esta imagen."

        question.isBlank() -> "Describe esta imagen y copia el texto que veas."

        else -> question

    }

    sendMessage(

        contact = pending.contact,

        rawText = effectiveQuestion,

        imageFile = pending.file,

        forceConceptMap = forceConceptMap,

    )

}

fun ChatLocalViewModel.cancelPhotoSend() {

    _uiState.value.pendingPhotoSend?.file?.delete()

    _uiState.update { it.copy(pendingPhotoSend = null) }

}

fun ChatLocalViewModel.inspectCitations(messageText: String) {

    val details = docProcessor.inspectCitations(messageText, repo.docsDir)

    _uiState.update {

        it.copy(toolOverlay = ToolOverlay.TextViewer("Fragmentos consultados", details, saveableAsNote = false))

    }

}



// ---------- Model Import & Status ----------

internal fun ChatLocalViewModel.queryDisplayName(uri: Uri): String {

    val cr = getApplication<Application>().contentResolver

    return runCatching {

        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->

            if (c.moveToFirst()) c.getString(0) else null

        }

    }.getOrNull().orEmpty()

}

fun ChatLocalViewModel.importModelFile(uri: Uri, slot: ModelSlot) {

    viewModelScope.launch {

        _uiState.update {

            it.copy(

                isBusy = true,

                modelStatusText = "Copiando ${slot.shortLabel}…",

                toolOverlay = ToolOverlay.Busy(

                    "Importando ${slot.label}",

                    "Copiando archivo .litertlm, no cierres la app…",

                    false,

                ),

            )

        }

        try {

            val targetFile = repo.fileForModelSlot(slot)

            val displayName = withContext(Dispatchers.IO) { queryDisplayName(uri) }

            withContext(Dispatchers.IO) {

                val tmp = File(repo.filesDir, "${slot.name.lowercase()}.tmp")

                getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->

                    tmp.outputStream().buffered(65_536).use { output -> input.copyTo(output, bufferSize = 65_536) }

                } ?: error("No se pudo abrir el archivo")

                if (targetFile.exists()) targetFile.delete()

                check(tmp.renameTo(targetFile)) { "No se pudo guardar el modelo" }

            }

            if (displayName.isNotBlank()) {

                updateSettings { cur ->

                    if (slot == ModelSlot.FAST) cur.copy(fastModelDisplayName = displayName)

                    else cur.copy(proModelDisplayName = displayName)

                }

            }

            engine.releaseMemory()

            refreshMemoryInfo()

            _uiState.update { it.copy(modelStatusText = "${slot.shortLabel} listo · se cargará al usar") }

            emitToast("${slot.label} importado correctamente")

        } catch (e: Exception) {

            _uiState.update { it.copy(modelStatusText = "Error: ${e.message}") }

            emitToast("No se pudo copiar: ${e.message}")

        } finally {

            _uiState.update { it.copy(isBusy = false, toolOverlay = null) }

        }

    }

}

fun ChatLocalViewModel.openModelStatus() {

    _uiState.update { it.copy(toolOverlay = ToolOverlay.ModelStatus(engine.getDeviceMemoryInfo())) }

}
