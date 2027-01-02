@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import android.app.Application
import android.os.BatteryManager
import android.os.PowerManager
import androidx.lifecycle.viewModelScope
import com.example.data.ai.DualModelRouter
import com.example.data.ai.ModelRoutingDecision
import com.example.data.model.Agent
import com.example.data.model.ContactItem
import com.example.data.model.ModelMode
import com.example.data.model.ModelSlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

fun ChatLocalViewModel.toggleChatSearch(show: Boolean) {

    _uiState.update {

        it.copy(

            isSearchingChat = show,

            chatSearchQuery = if (show) it.chatSearchQuery else "",

            chatSearchActiveIdx = 0,

            selectedMessageIds = if (show) emptySet() else it.selectedMessageIds,

        )

    }

}

fun ChatLocalViewModel.updateChatSearchQuery(q: String) {

    _uiState.update { it.copy(chatSearchQuery = q, chatSearchActiveIdx = 0) }

}

fun ChatLocalViewModel.stepChatSearch(delta: Int, totalMatches: Int) {

    if (totalMatches <= 0) return

    _uiState.update { cur ->

        val next = (cur.chatSearchActiveIdx + delta + totalMatches) % totalMatches

        cur.copy(chatSearchActiveIdx = next)

    }

}

fun ChatLocalViewModel.toggleMessageSelection(msgId: String) {

    _uiState.update { cur ->

        val next = if (msgId in cur.selectedMessageIds) {

            cur.selectedMessageIds - msgId

        } else {

            cur.selectedMessageIds + msgId

        }

        cur.copy(selectedMessageIds = next, isSearchingChat = false)

    }

}

fun ChatLocalViewModel.clearMessageSelection() {

    _uiState.update { it.copy(selectedMessageIds = emptySet()) }

}

fun ChatLocalViewModel.getSelectedMessagesText(): String {

    val state = _uiState.value

    val selected = state.messages.filter { it.id in state.selectedMessageIds }

    return selected.joinToString("\n\n") { m ->

        if (selected.size == 1) m.text

        else "${if (m.isUser) "Yo" else m.author}: ${m.text}"

    }

}

fun ChatLocalViewModel.deleteSelectedMessages() {

    val state = _uiState.value

    val contact = state.openContact ?: return

    if (state.isBusy) {

        emitToast("Espera a que termine la respuesta")

        return

    }

    val remaining = state.messages.filterNot { it.id in state.selectedMessageIds }

    val removedPhotos = state.messages

        .filter { it.id in state.selectedMessageIds }

        .map { it.imageFileName }

        .filter { it.isNotEmpty() }

    repo.replaceMessages(contact.file, remaining)

    if (removedPhotos.isNotEmpty()) {

        viewModelScope.launch(Dispatchers.IO) { repo.deleteUnusedPhotos(removedPhotos) }

    }

    engine.resetConversation()

    _uiState.update { it.copy(messages = remaining, selectedMessageIds = emptySet()) }

    refreshChats()

}



// ---------- Sending & Streaming Responses ----------

internal fun ChatLocalViewModel.isLowBatteryOrPowerSave(): Boolean {

    val app = getApplication<Application>()

    val bm = app.getSystemService(BatteryManager::class.java)

    val battery = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100

    val powerSave = app.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

    return battery in 1..20 || powerSave

}

internal fun ChatLocalViewModel.effectiveReplyLength(contact: ContactItem): Int {

    val settings = _uiState.value.settings

    if (settings.autoPowerSaver && isLowBatteryOrPowerSave()) return 1

    val override = repo.getReplyLengthOverride(contact.file)

    return if (override != 0) override else if (settings.briefReplies) 1 else 0

}

internal fun ChatLocalViewModel.effectiveModelMode(contact: ContactItem, agent: Agent? = contact.members.firstOrNull()): ModelMode {

    return repo.getChatModelMode(contact.file) ?: agent?.modelMode ?: ModelMode.AUTO

}

fun ChatLocalViewModel.setChatModelMode(contact: ContactItem, mode: ModelMode) {

    repo.setChatModelMode(contact.file, mode)

    _uiState.update {

        if (it.openContact?.file?.path == contact.file.path) it.copy(openChatModelMode = mode) else it

    }

    emitToast("Modelo en este chat: ${mode.label}")

}

internal fun ChatLocalViewModel.maxTokensFor(slot: ModelSlot): Int {

    val s = _uiState.value.settings

    return if (slot == ModelSlot.PRO) s.proContextTokens else s.fastContextTokens

}

internal fun ChatLocalViewModel.resolveRoute(

    prompt: String,

    requestedMode: ModelMode,

    hasImage: Boolean = false,

    hasHeavyRag: Boolean = false,

    isStudyMode: Boolean = false,

    isBackgroundTask: Boolean = false,

    isVoiceMode: Boolean = false,

    hasRecentImage: Boolean = false,

): ModelRoutingDecision {

    val settings = _uiState.value.settings

    val mem = engine.getDeviceMemoryInfo()

    return DualModelRouter.decide(

        requestedMode = requestedMode,

        prompt = prompt,

        hasImage = hasImage,

        hasHeavyRag = hasHeavyRag,

        isStudyMode = isStudyMode,

        isBackgroundTask = isBackgroundTask,

        isVoiceMode = isVoiceMode,

        isLowBattery = settings.autoPowerSaver && isLowBatteryOrPowerSave(),

        availableRamMb = mem.availableMb,

        proMinFreeRamMb = settings.proMinFreeRamMb,

        fastAvailable = engine.isFastPresent,

        proAvailable = engine.isProPresent,

        currentlyLoaded = engine.currentLoadedSlot,

        smartRoutingEnabled = settings.smartRouting,

        hasRecentImage = hasRecentImage,

    )

}

fun ChatLocalViewModel.setReplyLengthOverride(contact: ContactItem, mode: Int) {

    repo.setReplyLengthOverride(contact.file, mode)

    emitToast(

        when (mode) {

            1 -> "Respuestas cortas activadas"

            2 -> "Respuestas detalladas activadas"

            else -> "Respuestas normales activadas"

        },

    )

}
