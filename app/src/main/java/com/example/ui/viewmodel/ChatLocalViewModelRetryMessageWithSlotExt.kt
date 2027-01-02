@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import com.example.data.model.ArchivedChat
import com.example.data.model.ChatMessage
import com.example.data.model.ContactItem
import com.example.data.model.ModelSlot
import com.example.data.model.Skill
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update

fun ChatLocalViewModel.retryMessageWithSlot(contact: ContactItem, aiMessage: ChatMessage, slot: ModelSlot) {

    if (_uiState.value.isBusy) return

    if (!engine.fileFor(slot).exists()) {

        emitToast("Primero importa ${slot.label} en Tú → Modelos")

        return

    }

    val msgs = repo.loadMessages(contact.file)

    val aiIdx = msgs.indexOfFirst { it.id == aiMessage.id }

    if (aiIdx <= 0) {

        regenerateLast(contact, forcedSlot = slot)

        return

    }

    val userIdx = (aiIdx - 1 downTo 0).firstOrNull { msgs[it].isUser } ?: return

    val userMsg = msgs[userIdx]

    val img = userMsg.imageFileName.takeIf { it.isNotEmpty() }?.let { File(repo.photosDir, it) }

    repo.replaceMessages(contact.file, msgs.take(userIdx))

    engine.resetConversation()

    sendMessage(contact, userMsg.text, img, forcedSlot = slot)

}

fun ChatLocalViewModel.editAndResend(contact: ContactItem, msg: ChatMessage, newText: String) {

    if (_uiState.value.isBusy || newText.isBlank()) return

    val msgs = repo.loadMessages(contact.file)

    val idx = msgs.indexOfFirst { it.id == msg.id }

    if (idx < 0) return

    val img = msg.imageFileName.takeIf { it.isNotEmpty() }?.let { File(repo.photosDir, it) }

    repo.replaceMessages(contact.file, msgs.take(idx))

    engine.resetConversation()

    sendMessage(contact, newText.trim(), img)

}

fun ChatLocalViewModel.continueLastResponse(contact: ContactItem) {

    sendMessage(contact, "Continúa tu respuesta anterior justo donde se quedó, sin repetir nada.")

}



// ---------- Voice / Hands-Free ----------

fun ChatLocalViewModel.startHandsFree(contact: ContactItem) {

    _uiState.update { it.copy(handsFreeContactPath = contact.file.path) }

    emitToast("Modo voz activo: cierra el micrófono para salir")

    _events.tryEmit(UiEvent.RequestVoiceInput)

}

fun ChatLocalViewModel.stopVoice() {

    _uiState.update { it.copy(handsFreeContactPath = null) }

    if (voiceControllerDelegate.isInitialized()) voiceController.stop()

}

fun ChatLocalViewModel.handleSpeechResult(text: String?) {

    if (text.isNullOrBlank()) {

        _uiState.update { it.copy(handsFreeContactPath = null) }

        return

    }

    val state = _uiState.value

    val contact = state.openContact

    if (contact == null || state.handsFreeContactPath != contact.file.path) {

        updateDraft(if (state.draftText.isBlank()) text else "${state.draftText} $text")

        return

    }

    if (com.example.data.voice.ReminderParser.isReminderIntent(text)) {

        _uiState.update { it.copy(handsFreeContactPath = null, pendingReminder = contact to text) }

    } else if (engine.isModelPresent && !state.isBusy) {

        sendMessage(contact, text)

    } else {

        _uiState.update { it.copy(handsFreeContactPath = null) }

        updateDraft(text)

    }

}



// ---------- Agents, Groups, Contact Actions (see ChatLocalViewModelAgentsExt.kt) ----------

fun ChatLocalViewModel.setStudySelection(contact: ContactItem, docs: Set<String>, mix: Boolean, fromPage: Int, toPage: Int) {

    repo.setStudySelection(contact.file, docs, mix, fromPage, toPage)

    lastStudyDoc.remove(contact.file.path)

    if (!_uiState.value.isBusy) engine.resetConversation()

}

fun ChatLocalViewModel.toggleStudyMode(contact: ContactItem) {

    repo.toggleStudyMode(contact.file)

    if (!contact.isStudyMode && _uiState.value.documents.isEmpty()) {

        emitToast("Añade documentos en Biblioteca para aprovechar el modo estudio")

    }

    refreshChats()

}

fun ChatLocalViewModel.setContactTag(contact: ContactItem, tag: String) {

    repo.setTag(contact.file, tag)

    refreshChats()

}

fun ChatLocalViewModel.clearChatMessages(contact: ContactItem) {

    repo.deleteMessages(contact.file)

    if (_uiState.value.openContact?.file?.path == contact.file.path) {

        _uiState.update { it.copy(messages = emptyList()) }

    }

    refreshChats()

}

fun ChatLocalViewModel.archiveCurrentChat(contact: ContactItem, title: String) {

    if (contact.isArchived) {

        emitToast("Ya está archivada; los cambios se guardan solos")

        return

    }

    repo.archiveChat(contact, title)

    if (_uiState.value.openContact?.file?.path == contact.file.path) {

        _uiState.update { it.copy(messages = emptyList()) }

    }

    emitToast("Conversación archivada")

    refreshArchivedAndCounts()

    refreshChats()

}

fun ChatLocalViewModel.openArchived(archived: ArchivedChat) {

    val base = _uiState.value.contacts.firstOrNull {

        it.name == archived.contactName && it.isGroup == archived.isGroup && !it.isArchived

    }

    if (base == null) {

        emitToast("Ese agente o grupo ya no existe")

        return

    }

    val file = File(repo.archiveDir, archived.fileName)

    dismissOverlay()

    openChat(base.copy(file = file, isArchived = true))

}

fun ChatLocalViewModel.deleteArchived(archived: ArchivedChat) {

    repo.deleteArchivedChat(archived)

    val remaining = repo.loadArchivedChats().filter { it.isGroup == archived.isGroup }.reversed()

    _uiState.update { it.copy(toolOverlay = ToolOverlay.ArchivedList(archived.isGroup, remaining)) }

    refreshArchivedAndCounts()

}



// ---------- Skills & Documents ----------

fun ChatLocalViewModel.saveSkill(name: String, guide: String, replaceIndex: Int = -1) {

    val cleanName = name.trim()

    val cleanGuide = guide.trim().take(600)

    if (cleanName.isEmpty() || cleanGuide.isEmpty()) return

    val list = repo.loadSkills().toMutableList()

    val target = if (replaceIndex >= 0) replaceIndex else repo.findSimilarSkillIndex(cleanName, cleanGuide)

    val sameTitleIdx = list.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }

    val writeIdx = if (target >= 0) target else sameTitleIdx

    val skill = Skill(cleanName, cleanGuide)

    if (writeIdx >= 0 && writeIdx < list.size) list[writeIdx] = skill else list.add(skill)

    if (sameTitleIdx >= 0 && sameTitleIdx != writeIdx && sameTitleIdx < list.size) {

        list.removeAt(sameTitleIdx)

    }

    repo.saveSkills(list)

    refreshSkills()

    emitToast("Skill guardada")

}
