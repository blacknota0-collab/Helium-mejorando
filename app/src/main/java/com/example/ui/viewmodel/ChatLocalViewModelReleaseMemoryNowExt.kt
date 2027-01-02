@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import android.content.ComponentCallbacks2
import androidx.lifecycle.viewModelScope
import com.example.data.model.ContactItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun ChatLocalViewModel.releaseMemoryNow() {

    if (_uiState.value.isBusy) {

        emitToast("Espera a que termine la respuesta")

        return

    }

    engine.releaseMemory()

    _uiState.update {

        it.copy(

            isModelLoaded = false,

            loadedSlot = null,

            modelStatusText = "Memoria liberada · listo para el próximo mensaje",

        )

    }

    refreshMemoryInfo()

    emitToast("RAM liberada")

}



@Suppress("DEPRECATION")

fun ChatLocalViewModel.onMemoryPressure(level: Int) {

    val state = _uiState.value

    val severe = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||

        level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||

        level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND

    if (severe && imageEngineDelegate.isInitialized() && !state.imageStudio.isGenerating && state.imageStudio.runtime.isServerRunning) {

        imageEngine.stopServer()

        _uiState.update { it.copy(imageStudio = it.imageStudio.copy(runtime = imageEngine.getRuntimeStatus())) }

    }

    if (state.isBusy || state.handsFreeContactPath != null || !engine.isLoaded) return

    if (severe) {

        engine.releaseMemory()

        _uiState.update {

            it.copy(

                isModelLoaded = false,

                loadedSlot = null,

                modelStatusText = "RAM optimizada automáticamente",

            )

        }

    }

}

fun ChatLocalViewModel.onAppStopped() {

    isAppVisible = false

    triggerBackup(force = false)

    if (!isPickerOpen) releaseModelIfAllowed()

}



// ---------- Navigation & Tabs ----------

fun ChatLocalViewModel.selectTab(tab: MainTab) {

    _uiState.update {

        it.copy(

            activeTab = tab,

            activeTagFilter = "",

        )

    }

    if (tab == MainTab.PROFILE) refreshMemoryInfo()

}

fun ChatLocalViewModel.updateHomeSearch(query: String) {

    _uiState.update { it.copy(homeSearchQuery = query) }

    homeSearchQueryFlow.value = query

}

fun ChatLocalViewModel.setTagFilter(tag: String) {

    _uiState.update { it.copy(activeTagFilter = tag) }

}



// ---------- Chat Lifecycle ----------

fun ChatLocalViewModel.openChat(contact: ContactItem, jumpQuery: String = "", jumpIdx: Int = -1) {

    if (_uiState.value.isBusy && _uiState.value.streamingContactPath == null) {

        emitToast("Espera a que termine la operación actual")

        return

    }

    if (!_uiState.value.isBusy) {

        engine.resetConversation()

    }

    val loadLater = contact.file.length() > 150_000L

    val messages = if (loadLater) emptyList() else repo.loadMessages(contact.file)

    val draft = repo.getDraft(contact.file)

    val pinnedNote = repo.getPinnedNote(contact.file)

    val mode = effectiveModelMode(contact)

    _uiState.update {

        it.copy(

            openContact = contact,

            openChatModelMode = mode,

            messages = messages,

            draftText = draft,

            pinnedChatNote = pinnedNote,

            quotedMessage = "",

            isSearchingChat = jumpQuery.isNotEmpty(),

            chatSearchQuery = jumpQuery,

            chatSearchActiveIdx = jumpIdx.coerceAtLeast(0),

            selectedMessageIds = emptySet(),

            initialJumpFromGlobal = if (jumpQuery.isNotEmpty()) jumpQuery to jumpIdx else null,

        )

    }

    if (loadLater) {

        viewModelScope.launch {

            val loaded = withContext(Dispatchers.IO) { repo.loadMessages(contact.file) }

            _uiState.update {

                if (it.openContact?.file?.path == contact.file.path && it.messages.isEmpty()) {

                    it.copy(messages = loaded)

                } else it

            }

        }

    }

}

fun ChatLocalViewModel.closeChat() {

    _uiState.update {

        it.copy(

            openContact = null,

            isSearchingChat = false,

            chatSearchQuery = "",

            selectedMessageIds = emptySet(),

            quotedMessage = "",

            handsFreeContactPath = null,

        )

    }

    if (voiceControllerDelegate.isInitialized()) voiceController.stop()

    refreshChats()

}

fun ChatLocalViewModel.updateDraft(text: String) {

    val contact = _uiState.value.openContact ?: return

    repo.saveDraft(contact.file, text)

    _uiState.update { it.copy(draftText = text) }

}

fun ChatLocalViewModel.setQuotedMessage(text: String) {

    _uiState.update {

        it.copy(quotedMessage = text.replace('\n', ' ').take(300))

    }

}

fun ChatLocalViewModel.clearQuote() {

    _uiState.update { it.copy(quotedMessage = "") }

}



// ---------- In-Chat Search & Selection ----------
