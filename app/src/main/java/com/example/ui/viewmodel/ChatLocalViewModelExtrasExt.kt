package com.example.ui.viewmodel

import com.example.data.model.Agent
import com.example.data.model.ContactItem
import com.example.data.model.DocumentInfo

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
    val existing = repo.loadAgents().toMutableList()
    val taken = existing.map { it.name.lowercase() }.toMutableSet()
    var added = 0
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
        added++
    }
    if (added > 0) {
        repo.saveAgents(existing)
        refreshAll()
        emitToast(if (added == 1) "1 agente guardado" else "$added agentes guardados")
    }
}

fun ChatLocalViewModel.duplicateAgent(agent: Agent) {
    val existing = repo.loadAgents().toMutableList()
    val taken = existing.map { it.name.lowercase() }.toSet()
    var copyName = "${agent.name} copia"
    var n = 2
    while (copyName.lowercase() in taken) {
        copyName = "${agent.name} copia $n"
        n++
    }
    existing += agent.copy(name = copyName)
    repo.saveAgents(existing)
    refreshAll()
    emitToast("Agente duplicado: $copyName")
}

fun ChatLocalViewModel.renameDocument(doc: DocumentInfo, newName: String) {
    val ok = repo.renameDocument(doc, newName)
    if (ok) {
        refreshAll()
        emitToast("Documento renombrado")
    } else {
        emitToast("No se pudo renombrar (¿nombre duplicado?)")
    }
}

fun ChatLocalViewModel.setPinnedChatNote(contact: ContactItem, note: String) {
    repo.setPinnedNote(contact.file, note)
    updatePinnedNoteInState(note.trim().take(240))
    emitToast(if (note.isBlank()) "Nota fijada quitada" else "Nota fijada arriba del chat")
}

fun ChatLocalViewModel.addMemoryFact(fact: String) {
    val clean = fact.trim().take(180)
    if (clean.isEmpty()) return
    updateSettings { s ->
        if (clean in s.memoryFacts) s
        else s.copy(memoryFacts = (s.memoryFacts + clean).take(40))
    }
    emitToast("Dato guardado en memoria")
}

fun ChatLocalViewModel.removeMemoryFact(index: Int) {
    updateSettings { s ->
        s.copy(memoryFacts = s.memoryFacts.filterIndexed { i, _ -> i != index })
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
    updateImageDiagnosticsState(
        logs = imageEngine.getLogTail(),
        port = imageEngine.activePortNumber,
        qnnBytes = imageEngine.getExtractedQnnSizeBytes(),
    )
}

fun ChatLocalViewModel.prepareMarkdownExport(contact: ContactItem) {
    val msgs = repo.loadMessages(contact.file)
    if (msgs.isEmpty()) {
        emitToast("No hay mensajes para exportar")
        return
    }
    val md = buildString {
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
    setPendingExport(contact.name, md)
}

fun ChatLocalViewModel.sendSharedTextToImageStudio(text: String) {
    val clean = text.trim()
    openImageStudio(initialPrompt = clean.take(400).ifBlank { null })
}
