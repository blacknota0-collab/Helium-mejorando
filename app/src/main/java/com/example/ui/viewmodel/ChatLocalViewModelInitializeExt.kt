@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.TrabajoService
import com.example.data.model.GlobalSearchResult
import com.example.data.model.TextProcessing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun ChatLocalViewModel.initialize() {

    refreshAll()

    refreshMemoryInfo()

    removeThermalListener = com.example.data.image.ThermalGuard.registerListener(getApplication()) {

        refreshThermalStatus()

    }

    registerWorkerStopReceiver()

    viewModelScope.launch {

        TrabajoService.stopSignals.collect {

            if (_uiState.value.isBusy) stopGeneration()

            if (_uiState.value.imageStudio.isGenerating) cancelImageGeneration()

        }

    }

    // Debounce de búsqueda global: solo se ejecuta la búsqueda 250ms después

    // de la última tecla, cancelando cualquier búsqueda previa en curso.

    viewModelScope.launch {

        homeSearchQueryFlow

            .debounce(GLOBAL_SEARCH_DEBOUNCE_MS)

            .distinctUntilChanged()

            .flatMapLatest { query ->

                flow {

                    val normalized = TextProcessing.normalizeForSearch(query.trim())

                    if (normalized.length < 2) {

                        emit(emptyList<GlobalSearchResult>())

                        return@flow

                    }

                    val contacts = _uiState.value.contacts

                    val results = withContext(Dispatchers.IO) {

                        val hits = mutableListOf<GlobalSearchResult>()

                        for (c in contacts) {

                            val msgs = repo.loadMessages(c.file)

                            for (idx in msgs.indices.reversed()) {

                                val text = msgs[idx].text

                                val clean = TextProcessing.normalizeForSearch(text)

                                val pos = clean.indexOf(normalized)

                                if (pos < 0) continue

                                val start = (pos - 28).coerceAtLeast(0)

                                val end = (pos + normalized.length + 52).coerceAtMost(text.length)

                                val snippet = text.substring(start, end).replace('\n', ' ')

                                val relStart = (pos - start).coerceIn(0, snippet.length)

                                val relEnd = (relStart + normalized.length).coerceIn(relStart, snippet.length)

                                hits += GlobalSearchResult(c, snippet, relStart, relEnd, idx)

                                if (hits.size >= 60) return@withContext hits

                            }

                        }

                        hits

                    }

                    emit(results)

                }

            }

            .collect { results ->

                _uiState.update { it.copy(globalSearchResults = results) }

            }

    }

    val fastOk = engine.isFastPresent

    val proOk = engine.isProPresent

    val initialStatus = when {

        fastOk && proOk -> "E2B y E4B listos · enrutamiento automático"

        fastOk -> "E2B listo · se cargará al primer mensaje"

        proOk -> "E4B listo · se cargará al primer mensaje"

        else -> "Toca Tú → Modelos para elegir un archivo .litertlm"

    }

    _uiState.update { it.copy(modelStatusText = initialStatus) }

}



// ---------- Refrescos granulares ----------

internal fun ChatLocalViewModel.emitStreamingChunk(chunk: String, force: Boolean = false) {

    val now = android.os.SystemClock.elapsedRealtime()

    if (force || _streamingText.value.length <= 1 || now - lastStreamEmitAtMs >= 60L) {

        lastStreamEmitAtMs = now

        _streamingText.value = chunk

    }

}

fun ChatLocalViewModel.refreshChats() {

    viewModelScope.launch {

        val contacts = withContext(Dispatchers.IO) { repo.loadContacts() }

        _uiState.update { cur ->

            val openRef = cur.openContact?.let { oc ->

                contacts.firstOrNull { it.file.path == oc.file.path } ?: oc

            }

            cur.copy(contacts = contacts, openContact = openRef)

        }

    }

}

fun ChatLocalViewModel.refreshAgents() {

    viewModelScope.launch {

        val agents = withContext(Dispatchers.IO) { repo.loadAgents() }

        _uiState.update { it.copy(agents = agents) }

    }

}

fun ChatLocalViewModel.refreshDocs() {

    viewModelScope.launch {

        val docs = withContext(Dispatchers.IO) { repo.loadDocuments() }

        _uiState.update { it.copy(documents = docs) }

    }

}

fun ChatLocalViewModel.refreshSkills() {

    viewModelScope.launch {

        val skills = withContext(Dispatchers.IO) { repo.loadSkills() }

        _uiState.update { it.copy(skills = skills) }

    }

}

fun ChatLocalViewModel.refreshTasks() {

    viewModelScope.launch {

        val tasks = withContext(Dispatchers.IO) { repo.loadTasks() }

        _uiState.update { it.copy(tasks = tasks) }

    }

}

fun ChatLocalViewModel.refreshArchivedAndCounts() {

    viewModelScope.launch {

        val data = withContext(Dispatchers.IO) {

            Triple(

                repo.loadArchivedChats(),

                repo.loadFavorites().size,

                repo.loadMistakes().size,

            )

        }

        _uiState.update {

            it.copy(

                archivedChats = data.first,

                favoritesCount = data.second,

                mistakesCount = data.third,

            )

        }

    }

}

fun ChatLocalViewModel.refreshSettings() {

    viewModelScope.launch {

        val settings = withContext(Dispatchers.IO) { repo.loadSettings() }

        _uiState.update { it.copy(settings = settings) }

    }

}
