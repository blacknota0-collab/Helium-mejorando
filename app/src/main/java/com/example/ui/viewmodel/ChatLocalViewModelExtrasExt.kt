package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.model.Agent
import com.example.data.model.ContactItem
import com.example.data.model.DocumentInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_MEMORY_FACTS = 40

/**
 * Modular ViewModel extension functions for Chat Local v8.x:
 * - Batch save / duplicate auto-generated agents
 * - Pinned notes per chat & editable memory facts
 * - Document rename
 * - Image Engine live diagnostics & logs
 * - TTS speech rate & thermal pause threshold
 * - Markdown conversation export
 */
fun ChatLocalViewModel.saveGeneratedAgents(agents: List<Agent>) {
    if (agents.isEmpty()) return
    viewModelScope.launch {
        val added = withContext(Dispatchers.IO) {
            val existing = repo.loadAgents().toMutableList()
            val taken = existing.map { it.name.lowercase() }.toMutableSet()
            var count = 0
            agents.forEach { candidate ->
                val cleanName = candidate.name.trim()
                if (cleanName.isEmpty()) return@forEach
                var finalName = cleanName
                var n = 2
                while (finalName.lowercase() in taken) {
                    finalName = "$cleanName $n"
                    n++
                }
                taken += finalName.lowercase()
                existing += candidate.copy(name = finalName)
                count++
            }
            if (count > 0) repo.saveAgents(existing)
            count
        }
        if (added > 0) {
            refreshAgents()
            refreshChats()
            emitToast(if (added == 1) "1 agente guardado" else "$added agentes guardados")
        }
    }
}

fun ChatLocalViewModel.duplicateAgent(agent: Agent) {
    viewModelScope.launch {
        val copyName = withContext(Dispatchers.IO) {
            val existing = repo.loadAgents().toMutableList()
            val taken = existing.map { it.name.lowercase() }.toSet()
            var name = "${agent.name} copia"
            var n = 2
            while (name.lowercase() in taken) {
                name = "${agent.name} copia $n"
                n++
            }
            existing += agent.copy(name = name)
            repo.saveAgents(existing)
            name
        }
        refreshAgents()
        refreshChats()
        emitToast("Agente duplicado: $copyName")
    }
}

fun ChatLocalViewModel.renameDocument(doc: DocumentInfo, newName: String) {
    val clean = newName.trim()
    if (clean.isEmpty()) {
        emitToast("Escribe un nombre válido")
        return
    }
    viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) {
            repo.renameDocument(doc, clean)
        }
        if (ok) {
            refreshDocs()
            emitToast("Documento renombrado")
        } else {
            emitToast("No se pudo renombrar (¿nombre duplicado?)")
        }
    }
}

fun ChatLocalViewModel.setPinnedChatNote(contact: ContactItem, note: String) {
    val cleaned = note.trim().take(240)
    if (_uiState.value.openContact?.file?.path == contact.file.path) {
        updatePinnedNoteInState(cleaned)
    }
    viewModelScope.launch(Dispatchers.IO) {
        runCatching { repo.setPinnedNote(contact.file, cleaned) }
    }
    emitToast(if (cleaned.isBlank()) "Nota fijada quitada" else "Nota fijada arriba del chat")
}

fun ChatLocalViewModel.addMemoryFact(fact: String) {
    val clean = fact.trim().take(180)
    if (clean.isEmpty()) return
    var status = 0 // 0 = agregado, 1 = duplicado, 2 = límite alcanzado
    updateSettings { s ->
        when {
            s.memoryFacts.any { it.equals(clean, ignoreCase = true) } -> {
                status = 1
                s
            }
            s.memoryFacts.size >= MAX_MEMORY_FACTS -> {
                status = 2
                s
            }
            else -> {
                status = 0
                s.copy(memoryFacts = s.memoryFacts + clean)
            }
        }
    }
    emitToast(
        when (status) {
            0 -> "Dato guardado en memoria"
            1 -> "Ese dato ya está en memoria"
            else -> "Límite de $MAX_MEMORY_FACTS datos en memoria alcanzado"
        },
    )
}

fun ChatLocalViewModel.removeMemoryFact(index: Int) {
    updateSettings { s ->
        if (index !in s.memoryFacts.indices) s
        else s.copy(memoryFacts = s.memoryFacts.filterIndexed { i, _ -> i != index })
    }
}

fun ChatLocalViewModel.setTtsSpeed(speed: Float) {
    val clamped = speed.coerceIn(0.6f, 2.0f)
    voiceController.setSpeechRate(clamped)
    updateSettings { it.copy(ttsSpeed = clamped) }
}

fun ChatLocalViewModel.setThermalPauseTemp(tempC: Float) {
    val clamped = tempC.coerceIn(38f, 45f)
    updateSettings { it.copy(thermalPauseTempC = clamped) }
    refreshThermalStatus()
}

fun ChatLocalViewModel.refreshImageDiagnostics() {
    viewModelScope.launch {
        val (logs, port, qnnBytes) = withContext(Dispatchers.IO) {
            Triple(
                imageEngine.getLogTail(),
                imageEngine.activePortNumber,
                imageEngine.getExtractedQnnSizeBytes(),
            )
        }
        updateImageDiagnosticsState(
            logs = logs,
            port = port,
            qnnBytes = qnnBytes,
        )
    }
}

fun ChatLocalViewModel.prepareMarkdownExport(contact: ContactItem) {
    viewModelScope.launch {
        val md = withContext(Dispatchers.IO) {
            val msgs = repo.loadMessages(contact.file)
            if (msgs.isEmpty()) return@withContext null
            buildString {
                appendLine("# ${contact.name}")
                appendLine()
                msgs.forEach { m ->
                    val who = if (m.isUser) "**Tú**" else "**${m.author}**" + if (m.modelTag.isNotBlank()) " _(${m.modelTag})_" else ""
                    appendLine("### $who")
                    appendLine()
                    appendLine(m.text)
                    appendLine()
                    appendLine("---")
                    appendLine()
                }
            }
        }
        if (md == null) {
            emitToast("No hay mensajes para exportar")
            return@launch
        }
        setPendingExport(contact.name, md)
    }
}

fun ChatLocalViewModel.sendSharedTextToImageStudio(text: String) {
    val clean = text.trim()
    openImageStudio(initialPrompt = clean.take(400).ifBlank { null })
}
