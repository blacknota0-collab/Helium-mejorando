@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.ai.DeviceMemoryInfo
import com.example.data.model.Agent
import com.example.data.model.AppSettings
import com.example.data.model.ArchivedChat
import com.example.data.model.ContactItem
import com.example.data.model.DocumentInfo
import com.example.data.model.Group
import com.example.data.model.PendingSessionInfo
import com.example.data.model.QuickTemplate
import com.example.data.model.Skill
import com.example.data.model.TaskEntry
import com.example.data.model.UsageStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun ChatLocalViewModel.refreshMetrics() {

    viewModelScope.launch {

        val metrics = withContext(Dispatchers.IO) {

            repo.loadGenerationMetrics().takeLast(MAX_GENERATION_METRICS_IN_RAM)

        }

        _uiState.update { it.copy(generationMetrics = metrics) }

    }

}

fun ChatLocalViewModel.refreshBackupLogs() {

    viewModelScope.launch {

        val logs = withContext(Dispatchers.IO) { repo.loadBackupLogs() }

        _uiState.update { it.copy(backupLogs = logs) }

    }

}

fun ChatLocalViewModel.refreshAll() {

    viewModelScope.launch {

        val data = withContext(Dispatchers.IO) {

            val settings = repo.loadSettings()

            val contacts = repo.loadContacts()

            val agents = repo.loadAgents()

            val groups = repo.loadGroups()

            val skills = repo.loadSkills()

            val docs = repo.loadDocuments()

            val tasks = repo.loadTasks()

            val templates = repo.loadTemplates()

            val archived = repo.loadArchivedChats()

            val favCount = repo.loadFavorites().size

            val mistakes = repo.loadMistakes().size

            val pending = repo.loadPendingSessions()

            val logs = repo.loadBackupLogs()

            val stats = repo.computeUsageStats()

            val mem = engine.getDeviceMemoryInfo()

            val metrics = repo.loadGenerationMetrics().takeLast(MAX_GENERATION_METRICS_IN_RAM)

            val customCatalogAgents = repo.agentCatalogStore.load()

            listOf(

                settings, contacts, agents, groups, skills, docs,

                tasks, templates, archived, favCount, mistakes, pending,

                logs, stats, mem, metrics, customCatalogAgents,

            )

        }

        @Suppress("UNCHECKED_CAST")

        _uiState.update { cur ->

            val openRef = cur.openContact?.let { oc ->

                (data[1] as List<ContactItem>).firstOrNull { it.file.path == oc.file.path } ?: oc

            }

            val mem = data[14] as DeviceMemoryInfo

            cur.copy(

                settings = data[0] as AppSettings,

                contacts = data[1] as List<ContactItem>,

                agents = data[2] as List<Agent>,

                customCatalogAgents = data[16] as List<Agent>,

                groups = data[3] as List<Group>,

                skills = data[4] as List<Skill>,

                documents = data[5] as List<DocumentInfo>,

                tasks = data[6] as List<TaskEntry>,

                templates = data[7] as List<QuickTemplate>,

                archivedChats = data[8] as List<ArchivedChat>,

                favoritesCount = data[9] as Int,

                mistakesCount = data[10] as Int,

                pendingSessions = data[11] as List<PendingSessionInfo>,

                backupLogs = data[12] as List<String>,

                usageStats = data[13] as UsageStats,

                isModelPresent = mem.isModelPresent,

                isFastModelPresent = mem.isFastModelPresent,

                isProModelPresent = mem.isProModelPresent,

                isModelLoaded = mem.isLoadedInRam,

                loadedSlot = mem.loadedSlot,

                modelSizeMb = mem.modelSizeMb,

                fastModelSizeMb = mem.fastModelSizeMb,

                proModelSizeMb = mem.proModelSizeMb,

                deviceMemoryInfo = mem,

                generationMetrics = data[15] as List<com.example.data.model.GenerationMetric>,

                openContact = openRef,

                openChatModelMode = openRef?.let { effectiveModelMode(it) } ?: cur.openChatModelMode,

            )

        }

    }

}

fun ChatLocalViewModel.refreshMemoryInfo() {

    val mem = engine.getDeviceMemoryInfo()

    _uiState.update {

        it.copy(

            deviceMemoryInfo = mem,

            isModelLoaded = mem.isLoadedInRam,

            loadedSlot = mem.loadedSlot,

            isModelPresent = mem.isModelPresent,

            isFastModelPresent = mem.isFastModelPresent,

            isProModelPresent = mem.isProModelPresent,

            modelSizeMb = mem.modelSizeMb,

            fastModelSizeMb = mem.fastModelSizeMb,

            proModelSizeMb = mem.proModelSizeMb,

        )

    }

}

fun ChatLocalViewModel.scheduleIdleRelease() {

    idleReleaseJob?.cancel()

    val delayMs = _uiState.value.settings.idleReleaseMinutes.coerceIn(2, 30) * 60_000L

    idleReleaseJob = viewModelScope.launch {

        delay(delayMs)

        if (!_uiState.value.isBusy && _uiState.value.handsFreeContactPath == null) {

            releaseModelIfAllowed()

        }

    }

}

fun ChatLocalViewModel.releaseModelIfAllowed() {

    val state = _uiState.value

    if (state.settings.autoFreeMemory && !state.isBusy && state.handsFreeContactPath == null && engine.isLoaded) {

        engine.releaseMemory()

        _uiState.update {

            it.copy(

                isModelLoaded = false,

                loadedSlot = null,

                modelStatusText = "Memoria liberada · listo para el próximo mensaje",

            )

        }

        refreshMemoryInfo()

    }

}
