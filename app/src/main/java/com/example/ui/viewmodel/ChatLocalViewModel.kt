package com.example.ui.viewmodel

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.TrabajoService
import com.example.data.ai.DeviceMemoryInfo
import com.example.data.ai.DualModelRouter
import com.example.data.ai.LocalInferenceEngine
import com.example.data.ai.ModelRoutingDecision
import com.example.data.backup.BackupManager
import com.example.data.docs.DocumentProcessor
import com.example.data.docs.ImportedMarkdown
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageGenerationRequest
import com.example.data.image.ImageModelRepository
import com.example.data.image.ImagePreset
import com.example.data.image.ImageStudioState
import com.example.data.image.ImageStudioStore
import com.example.data.image.LocalImageEngine
import com.example.data.image.LocalImageModel
import com.example.data.image.ModelProfileMeta
import com.example.data.image.PromptSnapshot
import com.example.data.image.SavedSeedEntry
import com.example.data.model.Agent
import com.example.data.model.AppSettings
import com.example.data.model.ArchivedChat
import com.example.data.model.ChatMessage
import com.example.data.model.ConceptMapData
import com.example.data.model.ConceptMapDensity
import com.example.data.model.ConceptMapMode
import com.example.data.model.ConceptMapParser
import com.example.data.model.ContactItem
import com.example.data.model.DocumentInfo
import com.example.data.model.FavoriteItem
import com.example.data.model.GlobalSearchResult
import com.example.data.model.Group
import com.example.data.model.ModelMode
import com.example.data.model.ModelSlot
import com.example.data.model.PdfImportMode
import com.example.data.model.PendingSessionInfo
import com.example.data.model.QuickTemplate
import com.example.data.model.QuizQuestion
import com.example.data.model.SavedQuiz
import com.example.data.model.Skill
import com.example.data.model.StorageStats
import com.example.data.model.StoryEntry
import com.example.data.model.TaskEntry
import com.example.data.model.TextProcessing
import com.example.data.model.UsageStats
import com.example.data.repository.LocalStoreRepository
import com.example.data.voice.VoiceController
import com.example.ui.screens.conceptmap.renderConceptMapToWebp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// Cap de métricas y logs en RAM para evitar crecimiento sin límite.
private const val MAX_GENERATION_METRICS_IN_RAM = 50
private const val MAX_IMAGE_ENGINE_LOGS_IN_RAM = 200
// Debounce de la búsqueda global. Evita leer todos los archivos en cada tecla.
private const val GLOBAL_SEARCH_DEBOUNCE_MS = 250L

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class ChatLocalViewModel(app: Application) : AndroidViewModel(app) {
    val repo = LocalStoreRepository(app)
    val engine = LocalInferenceEngine(app, repo.fastModelFile, repo.proModelFile, repo.cacheDir)
    val docProcessor = DocumentProcessor(app)
    val backupManager = BackupManager(app, repo)
    val voiceController = VoiceController(app)
    val imageRepo = ImageModelRepository(app)
    val imageStore = ImageStudioStore(app)
    val imageEngine = LocalImageEngine(app)

    internal val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()
    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()
    @Volatile
    private var lastStreamEmitAtMs: Long = 0L

    private fun emitStreamingChunk(chunk: String, force: Boolean = false) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (force || _streamingText.value.length <= 1 || now - lastStreamEmitAtMs >= 60L) {
            lastStreamEmitAtMs = now
            _streamingText.value = chunk
        }
    }

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    // Flujo dedicado para la búsqueda global: permite debounce + cancelación.
    private val homeSearchQueryFlow = MutableStateFlow("")

    private var idleReleaseJob: Job? = null
    private var activeTaskJob: Job? = null
    internal var imageGenJob: Job? = null
    @Volatile private var stopRequested: Boolean = false
    @Volatile var isAppVisible: Boolean = true
    @Volatile var isPickerOpen: Boolean = false

    private var lastQuizStartMs = 0L
    private var rushHourAccumulatedMs = 0L

    private var removeThermalListener: (() -> Unit)? = null
    private var workerStopReceiver: android.content.BroadcastReceiver? = null

    init {
        refreshAll()
        refreshMemoryInfo()
        val initialSettings = repo.loadSettings()
        voiceController.setSpeechRate(initialSettings.ttsSpeed)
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
    // Antes existía solo refreshAll(), que se llamaba en ~20 sitios y leía TODO
    // el repositorio en cada operación. Ahora cada operación refresca solo lo que tocó.

    /** Reloads only the chat list, for changes that don't touch other sections. */
    fun refreshChats() {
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

    /** Reloads only agents (after saveAgent/deleteAgent). */
    fun refreshAgents() {
        viewModelScope.launch {
            val agents = withContext(Dispatchers.IO) { repo.loadAgents() }
            _uiState.update { it.copy(agents = agents) }
        }
    }

    /** Reloads only documents (after import/delete/owner/folder changes). */
    fun refreshDocs() {
        viewModelScope.launch {
            val docs = withContext(Dispatchers.IO) { repo.loadDocuments() }
            _uiState.update { it.copy(documents = docs) }
        }
    }

    /** Reloads only skills (after save/delete). */
    fun refreshSkills() {
        viewModelScope.launch {
            val skills = withContext(Dispatchers.IO) { repo.loadSkills() }
            _uiState.update { it.copy(skills = skills) }
        }
    }

    /** Reloads only tasks (after clear/delete). */
    fun refreshTasks() {
        viewModelScope.launch {
            val tasks = withContext(Dispatchers.IO) { repo.loadTasks() }
            _uiState.update { it.copy(tasks = tasks) }
        }
    }

    /** Reloads only archived chats + fav/mistake counts (after archive/delete). */
    fun refreshArchivedAndCounts() {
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

    /** Reloads only settings from disk (rarely needed: mostly set in-memory). */
    fun refreshSettings() {
        viewModelScope.launch {
            val settings = withContext(Dispatchers.IO) { repo.loadSettings() }
            _uiState.update { it.copy(settings = settings) }
        }
    }

    /** Reloads only the generation metrics, capped in RAM. */
    fun refreshMetrics() {
        viewModelScope.launch {
            val metrics = withContext(Dispatchers.IO) {
                repo.loadGenerationMetrics().takeLast(MAX_GENERATION_METRICS_IN_RAM)
            }
            _uiState.update { it.copy(generationMetrics = metrics) }
        }
    }

    /** Reloads only backup logs (after triggerBackup). */
    fun refreshBackupLogs() {
        viewModelScope.launch {
            val logs = withContext(Dispatchers.IO) { repo.loadBackupLogs() }
            _uiState.update { it.copy(backupLogs = logs) }
        }
    }

    /**
     * Full refresh. Solo para arranque, restore de backup o casos excepcionales.
     * Operaciones normales deben usar los refresh*() específicos.
     */
    fun refreshAll() {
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

    fun refreshMemoryInfo() {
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

    fun scheduleIdleRelease() {
        idleReleaseJob?.cancel()
        val delayMs = _uiState.value.settings.idleReleaseMinutes.coerceIn(2, 30) * 60_000L
        idleReleaseJob = viewModelScope.launch {
            delay(delayMs)
            if (!_uiState.value.isBusy && _uiState.value.handsFreeContactPath == null) {
                releaseModelIfAllowed()
            }
        }
    }

    fun releaseModelIfAllowed() {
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

    fun releaseMemoryNow() {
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
    fun onMemoryPressure(level: Int) {
        val state = _uiState.value
        val severe = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        if (severe && !state.imageStudio.isGenerating && state.imageStudio.runtime.isServerRunning) {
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

    fun onAppStopped() {
        isAppVisible = false
        triggerBackup(force = false)
        if (!isPickerOpen) releaseModelIfAllowed()
    }

    // ---------- Navigation & Tabs ----------
    fun selectTab(tab: MainTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                activeTagFilter = "",
            )
        }
        if (tab == MainTab.PROFILE) refreshMemoryInfo()
    }

    /**
     * Actualiza la query de búsqueda. El debounce y la ejecución real viven en el
     * collector de `homeSearchQueryFlow` en init(). Aquí solo actualizamos el texto
     * del TextField y empujamos la query al flujo.
     */
    fun updateHomeSearch(query: String) {
        _uiState.update { it.copy(homeSearchQuery = query) }
        homeSearchQueryFlow.value = query
    }

    fun setTagFilter(tag: String) {
        _uiState.update { it.copy(activeTagFilter = tag) }
    }

    // ---------- Chat Lifecycle ----------
    fun openChat(contact: ContactItem, jumpQuery: String = "", jumpIdx: Int = -1) {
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

    fun closeChat() {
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
        voiceController.stop()
        // Solo refrescamos chats: no hemos tocado docs/agents/skills.
        refreshChats()
    }

    fun updateDraft(text: String) {
        val contact = _uiState.value.openContact ?: return
        repo.saveDraft(contact.file, text)
        _uiState.update { it.copy(draftText = text) }
    }

    fun setQuotedMessage(text: String) {
        _uiState.update {
            it.copy(quotedMessage = text.replace('\n', ' ').take(300))
        }
    }

    fun clearQuote() {
        _uiState.update { it.copy(quotedMessage = "") }
    }

    // ---------- In-Chat Search & Selection ----------
    fun toggleChatSearch(show: Boolean) {
        _uiState.update {
            it.copy(
                isSearchingChat = show,
                chatSearchQuery = if (show) it.chatSearchQuery else "",
                chatSearchActiveIdx = 0,
                selectedMessageIds = if (show) emptySet() else it.selectedMessageIds,
            )
        }
    }

    fun updateChatSearchQuery(q: String) {
        _uiState.update { it.copy(chatSearchQuery = q, chatSearchActiveIdx = 0) }
    }

    fun stepChatSearch(delta: Int, totalMatches: Int) {
        if (totalMatches <= 0) return
        _uiState.update { cur ->
            val next = (cur.chatSearchActiveIdx + delta + totalMatches) % totalMatches
            cur.copy(chatSearchActiveIdx = next)
        }
    }

    fun toggleMessageSelection(msgId: String) {
        _uiState.update { cur ->
            val next = if (msgId in cur.selectedMessageIds) {
                cur.selectedMessageIds - msgId
            } else {
                cur.selectedMessageIds + msgId
            }
            cur.copy(selectedMessageIds = next, isSearchingChat = false)
        }
    }

    fun clearMessageSelection() {
        _uiState.update { it.copy(selectedMessageIds = emptySet()) }
    }

    fun getSelectedMessagesText(): String {
        val state = _uiState.value
        val selected = state.messages.filter { it.id in state.selectedMessageIds }
        return selected.joinToString("\n\n") { m ->
            if (selected.size == 1) m.text
            else "${if (m.isUser) "Yo" else m.author}: ${m.text}"
        }
    }

    fun deleteSelectedMessages() {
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
    private fun isLowBatteryOrPowerSave(): Boolean {
        val app = getApplication<Application>()
        val bm = app.getSystemService(BatteryManager::class.java)
        val battery = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
        val powerSave = app.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        return battery in 1..20 || powerSave
    }

    private fun effectiveReplyLength(contact: ContactItem): Int {
        val settings = _uiState.value.settings
        if (settings.autoPowerSaver && isLowBatteryOrPowerSave()) return 1
        val override = repo.getReplyLengthOverride(contact.file)
        return if (override != 0) override else if (settings.briefReplies) 1 else 0
    }

    private fun effectiveModelMode(contact: ContactItem, agent: Agent? = contact.members.firstOrNull()): ModelMode {
        return repo.getChatModelMode(contact.file) ?: agent?.modelMode ?: ModelMode.AUTO
    }

    fun setChatModelMode(contact: ContactItem, mode: ModelMode) {
        repo.setChatModelMode(contact.file, mode)
        _uiState.update {
            if (it.openContact?.file?.path == contact.file.path) it.copy(openChatModelMode = mode) else it
        }
        emitToast("Modelo en este chat: ${mode.label}")
    }

    private fun maxTokensFor(slot: ModelSlot): Int {
        val s = _uiState.value.settings
        return if (slot == ModelSlot.PRO) s.proContextTokens else s.fastContextTokens
    }

    private fun resolveRoute(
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

    fun setReplyLengthOverride(contact: ContactItem, mode: Int) {
        repo.setReplyLengthOverride(contact.file, mode)
        emitToast(
            when (mode) {
                1 -> "Respuestas cortas activadas"
                2 -> "Respuestas detalladas activadas"
                else -> "Respuestas normales activadas"
            },
        )
    }

    private fun preparePrompt(
        contact: ContactItem,
        rawPrompt: String,
        agentName: String,
        topic: String = rawPrompt,
    ): Pair<String, com.example.data.docs.RagRetrievalResult> {
        val settings = _uiState.value.settings
        val aboutBlock = if (settings.aboutUser.isBlank()) "" else "Datos del usuario: ${settings.aboutUser}\n\n"
        val memoryBlock = if (settings.memoryFacts.isEmpty()) "" else {
            "Hechos que debes recordar del usuario:\n" +
                settings.memoryFacts.joinToString("\n") { "- $it" } + "\n\n"
        }
        val lengthHint = when (effectiveReplyLength(contact)) {
            1 -> "\n\n(Responde en máximo 80 palabras.)"
            2 -> "\n\n(Responde con detalle y ejemplos prácticos.)"
            else -> ""
        }
        val studyHint = if (contact.isStudyMode) {
            "Modo estudio: actúa como tutor, explica de forma sencilla con base en mis documentos y termina con una pregunta corta de repaso.\n\n"
        } else ""
        val allDocs = _uiState.value.documents
        val chosen = if (contact.isStudyMode) repo.getStudyDocs(contact.file) else emptySet()
        val studyDocs = allDocs.filter { it.name in chosen }.map { it.copy(ownerAgent = agentName) }
        val singleDocument = contact.isStudyMode &&
            !repo.getStudyMix(contact.file) &&
            topic != com.example.data.docs.StudyPrompts.COMPARE
        val fromPage = repo.getStudyFrom(contact.file)
        val toPage = repo.getStudyTo(contact.file)
        val pageRange = if (studyDocs.size == 1 && (fromPage > 0 || toPage > 0)) {
            val start = fromPage.coerceAtLeast(1)
            val end = if (toPage > 0) toPage else Int.MAX_VALUE
            minOf(start, end)..maxOf(start, end)
        } else null
        val rag = docProcessor.retrieveContext(
            query = topic,
            agentName = agentName,
            docs = studyDocs.ifEmpty { allDocs },
            forceIncludeDoc = contact.isStudyMode,
            docsDir = repo.docsDir,
            singleDocument = singleDocument,
            preferredDoc = lastStudyDoc[contact.file.path].orEmpty(),
            pageRange = pageRange,
        )
        if (contact.isStudyMode && rag.citations.isNotBlank()) {
            lastStudyDoc[contact.file.path] = rag.citations.substringBefore(" (fragmento")
        }
        val withSkills = docProcessor.applyMatchingSkills(rag.promptPrefix + rawPrompt, topic, _uiState.value.skills)
        return (aboutBlock + memoryBlock + studyHint + withSkills + lengthHint) to rag
    }

    fun sendMessage(
        contact: ContactItem,
        rawText: String,
        imageFile: File? = null,
        forcedSlot: ModelSlot? = null,
        forceConceptMap: Boolean = false,
    ) {
        val state = _uiState.value
        val trimmed = rawText.trim()
        if (trimmed.isEmpty() && imageFile == null) return

        // Tanda 4: /img <descripción> command launches local Image Studio straight from chat
        if (trimmed.startsWith("/img ", ignoreCase = true) || trimmed.equals("/img", ignoreCase = true)) {
            val imgPrompt = trimmed.removePrefix("/img").removePrefix("/IMG").trim()
            repo.saveDraft(contact.file, "")
            _uiState.update { it.copy(draftText = "") }
            openImageStudio(initialPrompt = imgPrompt.ifBlank { null })
            if (imgPrompt.isNotBlank() && _uiState.value.imageStudio.models.isNotEmpty() && imageEngine.isBinaryPresent) {
                enqueueCurrentStudioBatch(startImmediately = true)
                emitToast("Generando «${imgPrompt.take(40)}» desde el chat")
            } else if (imgPrompt.isBlank()) {
                emitToast("Escribe tu prompt después de /img")
            }
            return
        }

        if (state.isBusy) {
            emitToast("Hay otra respuesta en curso")
            return
        }
        if (!engine.isModelPresent) {
            emitToast("Primero elige un modelo .litertlm en Tú → Modelos")
            return
        }

        // Bidirectional RAM swap: stop Image Studio loopback server before loading/running LLM
        if (imageEngine.getRuntimeStatus().isServerRunning && !_uiState.value.imageStudio.isGenerating) {
            imageEngine.stopServer()
        }

        val finalUserText = if (state.quotedMessage.isNotBlank()) {
            "↩ «${state.quotedMessage}»\n\n$trimmed"
        } else trimmed

        repo.saveDraft(contact.file, "")
        val previousMessages = repo.loadMessages(contact.file)
        val updatedMessages = repo.appendMessage(
            chatFile = contact.file,
            text = finalUserText,
            isUser = true,
            author = "",
            imageFileName = imageFile?.name ?: "",
        )
        stopRequested = false
        val isVoiceActive = state.handsFreeContactPath == contact.file.path
        _streamingText.value = "…"
        _uiState.update {
            it.copy(
                messages = if (it.openContact?.file?.path == contact.file.path) updatedMessages else it.messages,
                draftText = "",
                quotedMessage = "",
                isBusy = true,
                streamingContactPath = contact.file.path,
                streamingAuthor = contact.name,
                groupStepProgress = if (contact.isGroup) 0 to contact.members.size else null,
            )
        }
        startForegroundIndicator(contact.name)

        activeTaskJob = viewModelScope.launch {
            var errorText: String? = null
            var durationMs = 0L
            var usedSlot = forcedSlot ?: ModelSlot.FAST
            var routingReason = ""
            // Mantenemos el último reply en memoria para hands-free, evitando
            // un segundo loadMessages() en el finally.
            var lastReplyInMemory: String = ""
            try {
                val totalSteps = if (contact.isGroup) contact.members.size else 1
                repo.recordTaskProgress(contact.name, trimmed, 0, totalSteps, isNew = true)

                if (!contact.isGroup) {
                    val summary = maybeRefreshSummary(contact, previousMessages)
                    val (prepared, rag) = withContext(Dispatchers.Default) {
                        preparePrompt(contact, finalUserText, contact.name)
                    }
                    val citations = rag.citations
                    val effectiveImageFile = imageFile ?: rag.matchedFigureFile?.takeIf { rag.shouldAttachImageToModel }
                    val agent = contact.members.firstOrNull()
                    val isConceptMapRequest = forceConceptMap || ConceptMapParser.isConceptMapIntent(trimmed)
                    val tempOverride = if (isConceptMapRequest) ConceptMapMode.CHAT_DEFAULT_TEMPERATURE else null
                    val topKOverride = if (isConceptMapRequest) ConceptMapMode.topKFor(ConceptMapMode.CHAT_DEFAULT_TEMPERATURE) else null
                    val topPOverride = if (isConceptMapRequest) ConceptMapMode.topPFor(ConceptMapMode.CHAT_DEFAULT_TEMPERATURE) else null
                    val sysOverride = if (isConceptMapRequest) ConceptMapParser.systemInstructionFor(ConceptMapMode.STRICT) else null
                    val effectivePrompt = if (isConceptMapRequest) ConceptMapParser.buildChatPrompt(prepared) else prepared
                    val decision = if (forcedSlot != null && engine.fileFor(forcedSlot).exists()) {
                        ModelRoutingDecision(forcedSlot, "Solicitado (${forcedSlot.shortLabel})")
                    } else {
                        val hasRecentImg = previousMessages.takeLast(3).any { it.imageFileName.isNotEmpty() }
                        resolveRoute(
                            prompt = trimmed,
                            requestedMode = effectiveModelMode(contact, agent),
                            hasImage = effectiveImageFile != null && effectiveImageFile.exists(),
                            hasHeavyRag = citations.isNotEmpty() || effectivePrompt.length > 3600,
                            isStudyMode = contact.isStudyMode,
                            isVoiceMode = isVoiceActive,
                            hasRecentImage = hasRecentImg,
                        )
                    }
                    usedSlot = decision.slot
                    routingReason = if (isConceptMapRequest) {
                        "Mapa conceptual (temp 0.15)"
                    } else if (imageFile == null && rag.shouldAttachImageToModel && rag.matchedFigureFile != null) {
                        "Figura + documento (${decision.reason})"
                    } else decision.reason
                    if (decision.fallbackApplied) {
                        emitToast(decision.reason)
                    }
                    _uiState.update {
                        it.copy(
                            lastRoutingReason = routingReason,
                            modelStatusText = "${decision.slot.shortLabel} · $routingReason",
                        )
                    }

                    if (!stopRequested) {
                        val (rawReply, dur, finalSlot) = runStreamWithFallback(
                            preferredSlot = decision.slot,
                            conversationKey = contact.file.path,
                            agent = agent,
                            recentHistory = previousMessages.takeLast(6),
                            summary = summary,
                            prompt = effectivePrompt,
                            imageFile = effectiveImageFile,
                            forceFreshConversation = citations.isNotEmpty() || forcedSlot != null || isConceptMapRequest || (effectiveImageFile != null),
                            temperatureOverride = tempOverride,
                            topKOverride = topKOverride,
                            topPOverride = topPOverride,
                            systemInstructionOverride = sysOverride,
                        )
                        usedSlot = finalSlot
                        durationMs = dur
                        val figureMarkdown = if (
                            rawReply.isNotBlank() &&
                            rag.matchedFigureRelPath.isNotBlank() &&
                            !rawReply.contains(rag.matchedFigureRelPath)
                        ) {
                            "\n\n![${rag.matchedFigureLabel}](${rag.matchedFigureRelPath})"
                        } else ""
                        val reply = when {
                            rawReply.isBlank() -> ""
                            citations.isNotEmpty() -> "$rawReply$figureMarkdown\n\n📄 Consultado: $citations"
                            else -> "$rawReply$figureMarkdown"
                        }
                        if (reply.isNotBlank()) {
                            lastReplyInMemory = reply
                            val secs = (dur.coerceAtLeast(1L)) / 1000f
                            val estTok = com.example.data.model.TextProcessing.estimateTokens(rawReply)
                            val tps = estTok / secs
                            val after = repo.appendMessage(
                                chatFile = contact.file,
                                text = reply,
                                isUser = false,
                                author = contact.name,
                                modelTag = finalSlot.shortLabel,
                                tokensPerSec = tps,
                            )
                            repo.appendGenerationMetric(
                                com.example.data.model.GenerationMetric(
                                    timestamp = System.currentTimeMillis(),
                                    slotLabel = finalSlot.shortLabel,
                                    routingReason = routingReason,
                                    durationMs = dur,
                                    ttftMs = engine.lastTtftMs,
                                    chars = rawReply.length,
                                    approxTokensPerSec = tps,
                                ),
                            )
                            _uiState.update {
                                if (it.openContact?.file?.path == contact.file.path) it.copy(messages = after) else it
                            }
                        }
                        if (citations.isNotEmpty() || isConceptMapRequest) engine.resetConversation()
                        if (!stopRequested) repo.recordTaskProgress(contact.name, trimmed, 1, 1, isNew = false)
                    }
                } else {
                    val recentContext = previousMessages.takeLast(4).joinToString("\n") { m ->
                        "${if (m.isUser) "Usuario" else m.author}: ${m.text.takeLast(800)}"
                    }
                    val contributions = StringBuilder()
                    for ((idx, agent) in contact.members.withIndex()) {
                        if (stopRequested) break
                        val roleEnd = if (idx == contact.members.lastIndex) {
                            "Da la respuesta final clara y completa al usuario."
                        } else {
                            "Haz tu parte de forma breve y precisa."
                        }
                        val rawPrompt = "Conversación previa:\n$recentContext\n\nTarea: $finalUserText\n\n" +
                            "Aportes del equipo:\n${contributions.takeLast(4000)}\n\n$roleEnd"
                        val (prepared, rag) = withContext(Dispatchers.Default) {
                            preparePrompt(contact, rawPrompt, agent.name, finalUserText)
                        }
                        val citations = rag.citations
                        val effectiveFigureFile = if (idx == contact.members.lastIndex && rag.shouldAttachImageToModel) {
                            rag.matchedFigureFile
                        } else null
                        val decision = resolveRoute(
                            prompt = trimmed,
                            requestedMode = effectiveModelMode(contact, agent),
                            hasImage = effectiveFigureFile != null && effectiveFigureFile.exists(),
                            hasHeavyRag = citations.isNotEmpty(),
                            isStudyMode = contact.isStudyMode,
                            isBackgroundTask = idx < contact.members.lastIndex && agent.modelMode == ModelMode.AUTO,
                        )
                        usedSlot = decision.slot
                        routingReason = decision.reason
                        _streamingText.value = "…"
                        _uiState.update {
                            it.copy(
                                streamingAuthor = agent.name,
                                groupStepProgress = idx to totalSteps,
                                lastRoutingReason = decision.reason,
                                modelStatusText = "${agent.name} (${decision.slot.shortLabel}) · ${idx + 1}/$totalSteps",
                            )
                        }
                        val (rawReply, dur, finalSlot) = runStreamWithFallback(
                            preferredSlot = decision.slot,
                            conversationKey = "${contact.file.path}_${agent.name}_$idx",
                            agent = agent,
                            recentHistory = emptyList(),
                            summary = "",
                            prompt = prepared,
                            imageFile = effectiveFigureFile,
                            forceFreshConversation = true,
                        )
                        usedSlot = finalSlot
                        durationMs += dur
                        val figureMarkdown = if (
                            idx == contact.members.lastIndex &&
                            rawReply.isNotBlank() &&
                            rag.matchedFigureRelPath.isNotBlank() &&
                            !rawReply.contains(rag.matchedFigureRelPath)
                        ) {
                            "\n\n![${rag.matchedFigureLabel}](${rag.matchedFigureRelPath})"
                        } else ""
                        val reply = when {
                            rawReply.isBlank() -> ""
                            citations.isNotEmpty() -> "$rawReply$figureMarkdown\n\n📄 Consultado: $citations"
                            else -> "$rawReply$figureMarkdown"
                        }
                        if (reply.isNotBlank()) {
                            if (idx == contact.members.lastIndex) lastReplyInMemory = reply
                            val secs = (dur.coerceAtLeast(1L)) / 1000f
                            val estTok = com.example.data.model.TextProcessing.estimateTokens(rawReply)
                            val tps = estTok / secs
                            val after = repo.appendMessage(
                                chatFile = contact.file,
                                text = reply,
                                isUser = false,
                                author = agent.name,
                                modelTag = finalSlot.shortLabel,
                                tokensPerSec = tps,
                            )
                            _uiState.update {
                                if (it.openContact?.file?.path == contact.file.path) it.copy(messages = after) else it
                            }
                            contributions.append("${agent.name}: ${rawReply.takeLast(2000)}\n")
                        }
                        if (!stopRequested) {
                            repo.recordTaskProgress(contact.name, trimmed, idx + 1, totalSteps, isNew = false)
                        }
                    }
                }
            } catch (e: Throwable) {
                if (!stopRequested) {
                    errorText = e.message ?: e.toString()
                    val partial = _streamingText.value.trim()
                    if (partial.isNotBlank() && partial != "…") {
                        lastReplyInMemory = partial
                        val after = repo.appendMessage(
                            chatFile = contact.file,
                            text = partial,
                            isUser = false,
                            author = _uiState.value.streamingAuthor,
                            modelTag = usedSlot.shortLabel,
                        )
                        _uiState.update {
                            if (it.openContact?.file?.path == contact.file.path) it.copy(messages = after) else it
                        }
                    }
                }
            } finally {
                stopForegroundIndicator()
                val sec = (durationMs + 500) / 1000
                _streamingText.value = ""
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        streamingContactPath = null,
                        groupStepProgress = null,
                        lastDurationSec = sec,
                        modelStatusText = if (errorText != null) "Error: $errorText"
                        else if (stopRequested) "Respuesta detenida"
                        else "${usedSlot.shortLabel} · ${sec} s" + if (routingReason.isNotBlank()) " · $routingReason" else "",
                        isModelLoaded = engine.isLoaded,
                        loadedSlot = engine.currentLoadedSlot,
                    )
                }
                // Refrescos granulares en lugar de refreshAll():
                // antes se leía TODO el repositorio en cada mensaje enviado.
                refreshChats()
                refreshMetrics()
                _events.tryEmit(UiEvent.NotifyFinished(contact.name, errorText == null, stopRequested))
                if (_uiState.value.handsFreeContactPath == contact.file.path) {
                    if (isAppVisible && errorText == null && !stopRequested) {
                        val lastReply = lastReplyInMemory
                        voiceController.speak(lastReply) {
                            if (isAppVisible && _uiState.value.handsFreeContactPath == contact.file.path) {
                                _events.tryEmit(UiEvent.RequestVoiceInput)
                            }
                        }
                    } else {
                        _uiState.update { it.copy(handsFreeContactPath = null) }
                    }
                }
                if (!isAppVisible) releaseModelIfAllowed()
            }
        }
    }

    private suspend fun runStreamWithFallback(
        preferredSlot: ModelSlot,
        conversationKey: String,
        agent: Agent?,
        recentHistory: List<ChatMessage>,
        summary: String,
        prompt: String,
        imageFile: File?,
        forceFreshConversation: Boolean,
        temperatureOverride: Double? = null,
        topKOverride: Int? = null,
        topPOverride: Double? = null,
        systemInstructionOverride: String? = null,
    ): Triple<String, Long, ModelSlot> {
        return try {
            val (reply, dur) = engine.streamChatTurn(
                slot = preferredSlot,
                maxTokens = maxTokensFor(preferredSlot),
                conversationKey = conversationKey,
                agent = agent,
                recentHistory = recentHistory,
                summary = summary,
                prompt = prompt,
                imageFile = imageFile,
                forceFreshConversation = forceFreshConversation,
                temperatureOverride = temperatureOverride,
                topKOverride = topKOverride,
                topPOverride = topPOverride,
                systemInstructionOverride = systemInstructionOverride,
                onChunk = { chunk -> emitStreamingChunk(chunk) },
                onStatus = { status ->
                    _uiState.update {
                        it.copy(
                            modelStatusText = status,
                            isModelLoaded = engine.isLoaded,
                            loadedSlot = engine.currentLoadedSlot,
                        )
                    }
                },
            )
            emitStreamingChunk(reply, force = true)
            Triple(reply, dur, preferredSlot)
        } catch (err: Throwable) {
            val errMsg = err.message.orEmpty()
            val isImageDecodeError = errMsg.contains("Failed to decode image", ignoreCase = true) ||
                errMsg.contains("No se pudo decodificar la imagen", ignoreCase = true) ||
                (errMsg.contains("INVALID_ARGUMENT", ignoreCase = true) && errMsg.contains("image", ignoreCase = true))
            if (!stopRequested && !isImageDecodeError && preferredSlot == ModelSlot.PRO && engine.isFastPresent) {
                emitToast("E4B sin memoria suficiente · liberando RAM y cambiando a E2B")
                _uiState.update { it.copy(modelStatusText = "Liberando E4B…") }
                engine.releaseMemoryAndSettle(pauseMs = 500L)
                val (reply, dur) = engine.streamChatTurn(
                    slot = ModelSlot.FAST,
                    maxTokens = maxTokensFor(ModelSlot.FAST),
                    conversationKey = conversationKey,
                    agent = agent,
                    recentHistory = recentHistory,
                    summary = summary,
                    prompt = prompt,
                    imageFile = imageFile,
                    forceFreshConversation = true,
                    temperatureOverride = temperatureOverride,
                    topKOverride = topKOverride,
                    topPOverride = topPOverride,
                    systemInstructionOverride = systemInstructionOverride,
                    onChunk = { chunk -> emitStreamingChunk(chunk) },
                    onStatus = { status ->
                        _uiState.update {
                            it.copy(
                                modelStatusText = status,
                                isModelLoaded = engine.isLoaded,
                                loadedSlot = engine.currentLoadedSlot,
                            )
                        }
                    },
                )
                emitStreamingChunk(reply, force = true)
                Triple(reply, dur, ModelSlot.FAST)
            } else {
                throw err
            }
        }
    }

    private suspend fun maybeRefreshSummary(contact: ContactItem, all: List<ChatMessage>): String {
        val older = all.dropLast(12)
        if (older.size < 4) return ""
        val signature = "${all.first().timestamp}_${all.first().text.take(30)}"
        val existing = repo.getSummary(contact.file, signature, older.size)
        if (existing != null && older.size - existing.second < 8) return existing.first

        val summarySlot = if (engine.isFastPresent) ModelSlot.FAST else ModelSlot.PRO
        _uiState.update { it.copy(modelStatusText = "repasando la conversación (${summarySlot.shortLabel})…") }
        val prevText = existing?.first.orEmpty()
        val prevCount = existing?.second ?: 0
        val newSlice = older.drop(prevCount).takeLast(16).joinToString("\n") { m ->
            "${if (m.isUser) "Usuario" else "IA"}: ${m.text.take(400)}"
        }
        val summary = runCatching {
            engine.runSingleTurn(
                slot = summarySlot,
                maxTokens = maxTokensFor(summarySlot),
                prompt = "Resumen anterior: $prevText\n\nMensajes nuevos:\n$newSlice\n\n" +
                    "Escribe un resumen actualizado de máximo 120 palabras con datos, decisiones y pendientes. No inventes.",
                onChunk = {},
            )
        }.getOrDefault("").take(1200)
        if (summary.isNotBlank() && !stopRequested) {
            repo.saveSummary(contact.file, summary, older.size, signature)
        }
        return summary
    }

    fun stopGeneration() {
        stopRequested = true
        engine.cancelActive()
        _uiState.update { it.copy(modelStatusText = "Deteniendo…") }
    }

    fun regenerateLast(contact: ContactItem, forcedSlot: ModelSlot? = null) {
        if (_uiState.value.isBusy) return
        val msgs = repo.loadMessages(contact.file)
        val lastUserIdx = msgs.indexOfLast { it.isUser }
        if (lastUserIdx < 0) return
        val prompt = msgs[lastUserIdx].text
        val img = msgs[lastUserIdx].imageFileName.takeIf { it.isNotEmpty() }?.let { File(repo.photosDir, it) }
        repo.replaceMessages(contact.file, msgs.take(lastUserIdx))
        engine.resetConversation()
        sendMessage(contact, prompt, img, forcedSlot = forcedSlot)
    }

    fun retryMessageWithSlot(contact: ContactItem, aiMessage: ChatMessage, slot: ModelSlot) {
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

    fun editAndResend(contact: ContactItem, msg: ChatMessage, newText: String) {
        if (_uiState.value.isBusy || newText.isBlank()) return
        val msgs = repo.loadMessages(contact.file)
        val idx = msgs.indexOfFirst { it.id == msg.id }
        if (idx < 0) return
        val img = msg.imageFileName.takeIf { it.isNotEmpty() }?.let { File(repo.photosDir, it) }
        repo.replaceMessages(contact.file, msgs.take(idx))
        engine.resetConversation()
        sendMessage(contact, newText.trim(), img)
    }

    fun continueLastResponse(contact: ContactItem) {
        sendMessage(contact, "Continúa tu respuesta anterior justo donde se quedó, sin repetir nada.")
    }

    // ---------- Voice / Hands-Free ----------
    fun startHandsFree(contact: ContactItem) {
        _uiState.update { it.copy(handsFreeContactPath = contact.file.path) }
        emitToast("Modo voz activo: cierra el micrófono para salir")
        _events.tryEmit(UiEvent.RequestVoiceInput)
    }

    fun stopVoice() {
        _uiState.update { it.copy(handsFreeContactPath = null) }
        voiceController.stop()
    }

    fun handleSpeechResult(text: String?) {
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
    private val lastStudyDoc = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun setStudySelection(contact: ContactItem, docs: Set<String>, mix: Boolean, fromPage: Int, toPage: Int) {
        repo.setStudySelection(contact.file, docs, mix, fromPage, toPage)
        lastStudyDoc.remove(contact.file.path)
        if (!_uiState.value.isBusy) engine.resetConversation()
    }

    fun toggleStudyMode(contact: ContactItem) {
        repo.toggleStudyMode(contact.file)
        if (!contact.isStudyMode && _uiState.value.documents.isEmpty()) {
            emitToast("Añade documentos en Biblioteca para aprovechar el modo estudio")
        }
        refreshChats()
    }

    fun setContactTag(contact: ContactItem, tag: String) {
        repo.setTag(contact.file, tag)
        refreshChats()
    }

    fun clearChatMessages(contact: ContactItem) {
        repo.deleteMessages(contact.file)
        if (_uiState.value.openContact?.file?.path == contact.file.path) {
            _uiState.update { it.copy(messages = emptyList()) }
        }
        refreshChats()
    }

    fun archiveCurrentChat(contact: ContactItem, title: String) {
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

    fun openArchived(archived: ArchivedChat) {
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

    fun deleteArchived(archived: ArchivedChat) {
        repo.deleteArchivedChat(archived)
        val remaining = repo.loadArchivedChats().filter { it.isGroup == archived.isGroup }.reversed()
        _uiState.update { it.copy(toolOverlay = ToolOverlay.ArchivedList(archived.isGroup, remaining)) }
        refreshArchivedAndCounts()
    }

    // ---------- Skills & Documents ----------
    fun saveSkill(name: String, guide: String, replaceIndex: Int = -1) {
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

    fun deleteSkill(index: Int) {
        val list = repo.loadSkills().toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            repo.saveSkills(list)
            refreshSkills()
        }
    }

    fun learnSkillFromChat(contact: ContactItem) {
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

    fun importDocumentUri(uri: Uri) {
        val meta = docProcessor.queryDocumentMeta(uri)
        if (meta.extension == "pdf") {
            viewModelScope.launch {
                // El conteo de páginas puede tardar segundos en PDFs grandes.
                // Ahora corre en IO para no bloquear el hilo principal.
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

    fun confirmPdfImport(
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

    fun cancelPdfImport() {
        _uiState.update { it.copy(pendingPdfImport = null) }
    }

    fun importMarkdownUri(uri: Uri) {
        viewModelScope.launch {
            runCatching { docProcessor.parseMarkdownFile(uri) }
                .onSuccess { md -> _uiState.update { it.copy(pendingMarkdownImport = md) } }
                .onFailure { emitToast("No se pudo importar: ${it.message}") }
        }
    }

    fun confirmMarkdownImport(asAgent: Boolean) {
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

    fun dismissMarkdownImport() = _uiState.update { it.copy(pendingMarkdownImport = null) }

    fun setDocumentOwner(doc: DocumentInfo, owner: String) {
        repo.setDocumentOwner(doc.file, owner)
        refreshDocs()
    }

    fun setDocumentFolder(doc: DocumentInfo, folder: String) {
        repo.setDocumentFolder(doc.file, folder)
        refreshDocs()
    }

    fun deleteDocument(doc: DocumentInfo) {
        repo.deleteDocument(doc.file)
        refreshDocs()
    }

    fun scanImageForText(uri: Uri, deleteAfter: Boolean = false) {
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

    fun prepareChatPhoto(contact: ContactItem, uri: Uri, tempFileToDelete: File? = null) {
        viewModelScope.launch {
            runCatching { docProcessor.saveScaledChatPhoto(uri, repo.photosDir) }
                .onSuccess { file -> _uiState.update { it.copy(pendingPhotoSend = PendingPhotoSend(contact, file)) } }
                .onFailure { emitToast("No se pudo abrir la foto: ${it.message}") }
            if (tempFileToDelete != null) {
                runCatching { tempFileToDelete.delete() }
            }
        }
    }

    fun confirmPhotoSend(question: String, forceConceptMap: Boolean = false) {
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

    fun cancelPhotoSend() {
        _uiState.value.pendingPhotoSend?.file?.delete()
        _uiState.update { it.copy(pendingPhotoSend = null) }
    }

    fun inspectCitations(messageText: String) {
        val details = docProcessor.inspectCitations(messageText, repo.docsDir)
        _uiState.update {
            it.copy(toolOverlay = ToolOverlay.TextViewer("Fragmentos consultados", details, saveableAsNote = false))
        }
    }

    // ---------- Model Import & Status ----------
    private fun queryDisplayName(uri: Uri): String {
        val cr = getApplication<Application>().contentResolver
        return runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull().orEmpty()
    }

    fun importModelFile(uri: Uri, slot: ModelSlot) {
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

    fun openModelStatus() {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.ModelStatus(engine.getDeviceMemoryInfo())) }
    }

    fun runSpeedBenchmark() {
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
            // Throttle de actualizaciones de UI: evita recompner el overlay por cada token.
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

    fun openDocumentViewer(doc: DocumentInfo) {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.DocumentViewer(doc)) }
    }

    fun prepareDocumentPdfExport(doc: DocumentInfo) {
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

    fun prepareExport(contact: ContactItem) {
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

    fun finishExport(uri: Uri, asPdf: Boolean) {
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

    fun clearPendingExport() = _uiState.update { it.copy(pendingExportContent = null) }

    // ---------- Reminders ----------
    fun openReminder(contact: ContactItem, text: String) {
        _uiState.update { it.copy(pendingReminder = contact to text) }
    }

    fun clearReminder() = _uiState.update { it.copy(pendingReminder = null) }

    private fun executePrompt(
        title: String,
        prompt: String,
        systemInstruction: String? = null,
        temperature: Double = 0.5,
        topK: Int = 40,
        topP: Double = 0.95,
        preferPro: Boolean = false,
        progressLabel: (String) -> String = { if (it.isBlank()) "Pensando…" else "Generando respuesta…" },
        onSuccess: (String) -> Unit,
    ) {
        if (_uiState.value.isBusy) {
            emitToast("Espera a que termine la tarea actual")
            return
        }
        if (!engine.isModelPresent) {
            emitToast("Primero elige un modelo .litertlm en Tú → Modelos")
            return
        }
        val decision = resolveRoute(
            prompt = prompt,
            requestedMode = if (preferPro) ModelMode.PRO else ModelMode.AUTO,
            hasHeavyRag = preferPro || prompt.length > 3500,
            isBackgroundTask = !preferPro && prompt.length < 1500,
        )
        stopRequested = false
        _uiState.update {
            it.copy(
                isBusy = true,
                lastRoutingReason = decision.reason,
                toolOverlay = ToolOverlay.Busy("$title (${decision.slot.shortLabel})", "Cargando modelo…", true),
            )
        }
        viewModelScope.launch {
            var output = ""
            var err: String? = null
            try {
                output = try {
                    engine.runSingleTurn(
                        slot = decision.slot,
                        maxTokens = maxTokensFor(decision.slot),
                        prompt = prompt,
                        systemInstruction = systemInstruction,
                        temperature = temperature,
                        topK = topK,
                        topP = topP,
                        onChunk = { partial ->
                            _uiState.update { it.copy(toolOverlay = ToolOverlay.Busy("$title (${decision.slot.shortLabel})", progressLabel(partial), true)) }
                        },
                    )
                } catch (e: Throwable) {
                    if (!stopRequested && decision.slot == ModelSlot.PRO && engine.isFastPresent) {
                        emitToast("E4B sin memoria suficiente · cambiando a E2B")
                        engine.releaseMemory()
                        engine.runSingleTurn(
                            slot = ModelSlot.FAST,
                            maxTokens = maxTokensFor(ModelSlot.FAST),
                            prompt = prompt,
                            systemInstruction = systemInstruction,
                            temperature = temperature,
                            topK = topK,
                            topP = topP,
                            onChunk = { partial ->
                                _uiState.update { it.copy(toolOverlay = ToolOverlay.Busy("$title (E2B)", progressLabel(partial), true)) }
                            },
                        )
                    } else throw e
                }
            } catch (e: Throwable) {
                if (!stopRequested) err = e.message ?: "Error al generar"
            } finally {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isModelLoaded = engine.isLoaded,
                        loadedSlot = engine.currentLoadedSlot,
                    )
                }
            }
            if (stopRequested) {
                _uiState.update { it.copy(toolOverlay = null) }
            } else if (err != null || output.isBlank()) {
                _uiState.update { it.copy(toolOverlay = null) }
                emitToast(err ?: "El modelo no respondió")
            } else {
                onSuccess(output)
            }
        }
    }

    fun cancelBusyTool() {
        stopRequested = true
        activeTaskJob?.cancel()
        engine.cancelActive()
        _uiState.update { it.copy(toolOverlay = null, isBusy = false) }
    }

    fun dismissOverlay() {
        val current = _uiState.value.toolOverlay
        if (current == ToolOverlay.ImageStudio && !_uiState.value.imageStudio.isGenerating) {
            imageEngine.stopServer()
        }
        _uiState.update {
            it.copy(
                toolOverlay = null,
                imageStudio = it.imageStudio.copy(runtime = imageEngine.getRuntimeStatus()),
            )
        }
        // Refrescos solo si el overlay pudo haber tocado algo persistente.
        // Antes se llamaba refreshAll() en cada dismiss, incluso para overlays de solo lectura.
        when (current) {
            is ToolOverlay.ImageStudio -> refreshImageGallery()
            is ToolOverlay.NotesList,
            is ToolOverlay.FavoritesList,
            is ToolOverlay.StoriesList,
            is ToolOverlay.TasksList,
            is ToolOverlay.ArchivedList -> {
                refreshArchivedAndCounts()
            }
            is ToolOverlay.SharedTextAction -> {
                // pudo haber guardado como doc, nota o mapa: refrescamos docs y chats
                refreshDocs()
            }
            else -> { /* overlays de solo lectura: no requieren refresh */ }
        }
    }

    // ---------- Tools Launchers ----------
    fun openSourcePicker(title: String, purpose: SourcePurpose) {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.SourcePicker(title, purpose)) }
    }

    fun openDocPicker(title: String, purpose: DocPurpose) {
        if (_uiState.value.documents.isEmpty()) {
            emitToast("Añade documentos en la pestaña Biblioteca")
            return
        }
        _uiState.update { it.copy(toolOverlay = ToolOverlay.DocPicker(title, purpose)) }
    }

    fun handleDocSelected(doc: DocumentInfo, purpose: DocPurpose) {
        val text = runCatching { doc.file.readText() }.getOrDefault("")
        when (purpose) {
            DocPurpose.TRAINER -> startTrainer(text.take(3500))
            DocPurpose.RUSH_HOUR -> {
                val cached = repo.loadRushHourQuestions(doc.name)
                if (cached.isNotEmpty()) {
                    startQuiz(cached, saveable = false, isRushHour = true)
                } else {
                    generateRushHour(doc.name, text)
                }
            }
            DocPurpose.SUMMARY -> executePrompt(
                title = "Resumiendo…",
                prompt = "${text.take(6000)}\n\nResume los puntos clave de este texto en español con formato claro.",
            ) { r ->
                _uiState.update { it.copy(toolOverlay = ToolOverlay.TextViewer("Resumen: ${doc.name}", r)) }
            }
            DocPurpose.COMPARE_FIRST -> {
                _uiState.update {
                    it.copy(
                        pendingCompareDocA = doc,
                        toolOverlay = ToolOverlay.DocPicker("Segundo documento", DocPurpose.COMPARE_SECOND),
                    )
                }
            }
            DocPurpose.COMPARE_SECOND -> {
                val docA = _uiState.value.pendingCompareDocA ?: return
                val textA = runCatching { docA.file.readText() }.getOrDefault("")
                _uiState.update { it.copy(pendingCompareDocA = null) }
                executePrompt(
                    title = "Comparando documentos",
                    prompt = "DOCUMENTO A:\n${textA.take(3500)}\n\nDOCUMENTO B:\n${text.take(3500)}\n\n" +
                        "Lista en español las diferencias y similitudes clave entre A y B. No inventes.",
                ) { r ->
                    _uiState.update { it.copy(toolOverlay = ToolOverlay.TextViewer("${docA.name} vs ${doc.name}", r)) }
                }
            }
            DocPurpose.PROCEDURE -> executePrompt(
                title = "Creando ficha",
                prompt = "${text.take(6000)}\n\nEscribe el procedimiento de este texto como pasos numerados (1. 2. 3.), uno por línea, sin inventar.",
            ) { r ->
                val steps = r.replace("*", "").lines().map { it.trim() }
                    .filter { Regex("^\\d+[.)]").containsMatchIn(it) }
                    .map { it.replaceFirst(Regex("^\\d+[.)]"), "").trim() }
                    .filter { it.isNotEmpty() }
                if (steps.isEmpty()) {
                    _uiState.update { it.copy(toolOverlay = ToolOverlay.TextViewer(doc.name, r)) }
                } else {
                    _uiState.update { it.copy(toolOverlay = ToolOverlay.ProcedureStepper(doc.name, steps)) }
                }
            }
        }
    }

    fun stepProcedure(delta: Int) {
        val cur = _uiState.value.toolOverlay as? ToolOverlay.ProcedureStepper ?: return
        val next = (cur.index + delta).coerceIn(0, cur.steps.lastIndex)
        _uiState.update { it.copy(toolOverlay = cur.copy(index = next)) }
    }

    // ---------- Quiz & Flashcards ----------
    fun resumePendingSession(type: String) {
        when (type) {
            "entrenador" -> {
                val obj = repo.loadTrainerSession() ?: return
                val doneArr = obj.optJSONArray("h")
                val done = List(doneArr?.length() ?: 0) { doneArr!!.optString(it) }
                _uiState.update {
                    it.copy(
                        toolOverlay = ToolOverlay.TrainerRun(
                            material = obj.optString("m"),
                            completed = done,
                            scenario = obj.optString("s"),
                        ),
                    )
                }
            }
            "cuestionario", "horapico" -> {
                val isRush = type == "horapico"
                val obj = repo.loadQuizSession(isRush) ?: return
                val arr = obj.optJSONArray("l") ?: return
                val questions = List(arr.length()) { i ->
                    val qObj = arr.getJSONObject(i)
                    val oArr = qObj.getJSONArray("o")
                    QuizQuestion(
                        text = qObj.getString("q"),
                        options = List(oArr.length()) { oArr.getString(it) },
                        correctIndex = qObj.getInt("c"),
                        evidence = qObj.optString("e", ""),
                    )
                }
                rushHourAccumulatedMs = obj.optLong("t", 0L)
                startQuizAt(questions, obj.optInt("n", 0), obj.optInt("p", 0), obj.optBoolean("g", false), isRush)
            }
        }
    }

    fun startMistakesReview() {
        val mistakes = repo.loadMistakes().shuffled()
        if (mistakes.isEmpty()) {
            emitToast("No tienes errores pendientes por repasar")
            return
        }
        startQuiz(mistakes, saveable = false, isRushHour = false)
    }

    fun generateQuizFromText(text: String, count: Int) {
        val material = text.windowed(800, 800, true).shuffled().take(count.coerceIn(4, 8)).joinToString("\n\n")
        if (material.isBlank()) {
            emitToast("No hay texto suficiente para crear el cuestionario")
            return
        }
        executePrompt(
            title = "Creando cuestionario",
            prompt = "$material\n\nCrea $count preguntas de opción múltiple en español solo con ese texto. " +
                "Usa exactamente este formato, sin nada más:\nP: pregunta\nA) opción\nB) opción\nC) opción\nR: letra correcta\nE: frase copiada del texto que lo demuestra",
            progressLabel = { partial -> "Creando preguntas: ${Regex("R:").findAll(partial).count()} de $count" },
        ) { r ->
            val seen = repo.loadSavedQuizzes().flatMap { q -> q.questions.map { it.text.lowercase() } }.toSet()
            val questions = parseQuizQuestions(r, material).filter { it.text.lowercase() !in seen }.take(count)
            if (questions.isEmpty()) {
                _uiState.update { it.copy(toolOverlay = null) }
                emitToast("No salieron preguntas nuevas. Inténtalo de nuevo.")
            } else {
                startQuiz(questions, saveable = true, isRushHour = false)
            }
        }
    }

    private fun generateRushHour(docName: String, text: String) {
        val material = text.windowed(600, 600, true).shuffled().take(3).joinToString("\n\n")
        executePrompt(
            title = "Preparando Hora pico",
            prompt = "$material\n\nCrea 4 situaciones urgentes de una línea basadas solo en ese texto. Acciones muy cortas. " +
                "Formato exacto, sin nada más:\nP: situación\nA) acción\nB) acción\nC) acción\nR: letra correcta",
            progressLabel = { partial -> "Creando situaciones: ${Regex("R:").findAll(partial).count()} de 4" },
        ) { r ->
            val questions = parseQuizQuestions(r, material)
            if (questions.isEmpty()) {
                _uiState.update { it.copy(toolOverlay = null) }
                emitToast("No se pudieron crear situaciones, inténtalo de nuevo")
            } else {
                repo.saveRushHourQuestions(docName, questions)
                startQuiz(questions, saveable = false, isRushHour = true)
            }
        }
    }

    private fun parseQuizQuestions(raw: String, material: String): List<QuizQuestion> {
        val regex = Regex("P:\\s*(.+)\\s+A\\)\\s*(.+)\\s+B\\)\\s*(.+)\\s+C\\)\\s*(.+)\\s+R:\\s*([ABC])[^\\n]*(?:\\n\\s*E:\\s*(.+))?")
        fun flat(x: String) = x.lowercase().replace(Regex("\\s+"), " ")
        val flatMaterial = flat(material)
        return regex.findAll(raw.replace("*", "")).map { m ->
            val evidence = m.groupValues[6].trim().trim('"', '«', '»', '“', '”', '.', ' ')
            QuizQuestion(
                text = m.groupValues[1].trim(),
                options = m.groupValues.subList(2, 5).map { it.trim() },
                correctIndex = "ABC".indexOf(m.groupValues[5]),
                evidence = if (evidence.length > 15 && flatMaterial.contains(flat(evidence))) evidence else "",
            )
        }.toList()
    }

    fun startQuiz(questions: List<QuizQuestion>, saveable: Boolean, isRushHour: Boolean) {
        rushHourAccumulatedMs = 0L
        startQuizAt(questions, 0, 0, saveable, isRushHour)
    }

    private fun startQuizAt(
        questions: List<QuizQuestion>,
        index: Int,
        score: Int,
        saveable: Boolean,
        isRushHour: Boolean,
    ) {
        if (index >= questions.size) {
            repo.deleteSession(if (isRushHour) "horapico" else "cuestionario")
            _uiState.update {
                it.copy(
                    toolOverlay = ToolOverlay.QuizResult(
                        score = score,
                        total = questions.size,
                        saveable = saveable,
                        questions = questions,
                        elapsedSec = if (isRushHour) rushHourAccumulatedMs / 1000 else null,
                    ),
                )
            }
            refreshMetrics() // solo métricas, no todo
            return
        }
        repo.saveQuizSession(questions, index, score, saveable, isRushHour, rushHourAccumulatedMs)
        lastQuizStartMs = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                toolOverlay = ToolOverlay.QuizRun(
                    questions = questions,
                    index = index,
                    score = score,
                    saveable = saveable,
                    isRushHour = isRushHour,
                    optionOrder = questions[index].options.indices.shuffled(),
                    elapsedMs = rushHourAccumulatedMs,
                ),
            )
        }
    }

    fun answerQuizQuestion(selectedOptionIndex: Int) {
        val run = _uiState.value.toolOverlay as? ToolOverlay.QuizRun ?: return
        if (run.isRushHour) {
            rushHourAccumulatedMs += if (selectedOptionIndex < 0) 20_000L
            else (System.currentTimeMillis() - lastQuizStartMs).coerceIn(0L, 20_000L)
        }
        val q = run.questions[run.index]
        val isCorrect = selectedOptionIndex == q.correctIndex
        repo.recordQuizAnswer(q, isCorrect)
        _uiState.update {
            it.copy(toolOverlay = run.copy(reviewSelectedOption = selectedOptionIndex, elapsedMs = rushHourAccumulatedMs))
        }
    }

    fun nextQuizQuestion() {
        val run = _uiState.value.toolOverlay as? ToolOverlay.QuizRun ?: return
        val q = run.questions[run.index]
        val gotPoint = if (run.reviewSelectedOption == q.correctIndex) 1 else 0
        startQuizAt(run.questions, run.index + 1, run.score + gotPoint, run.saveable, run.isRushHour)
    }

    fun explainCurrentQuizQuestion() {
        val run = _uiState.value.toolOverlay as? ToolOverlay.QuizRun ?: return
        val q = run.questions[run.index]
        val fragment = docProcessor.findBestFragment(
            "${q.text} ${q.options.joinToString(" ")}",
            _uiState.value.documents,
        )
        executePrompt(
            title = "Analizando respuesta",
            prompt = "TEXTO:\n$fragment\n\nPregunta: ${q.text}\nOpciones: ${q.options.joinToString(" / ")}\n" +
                "Respuesta marcada como correcta: ${q.options.getOrElse(q.correctIndex) { "" }}\n\n" +
                "Explica en máximo 70 palabras por qué, solo según el texto.",
        ) { explanation ->
            _uiState.update { it.copy(toolOverlay = run.copy(whyExplanation = explanation)) }
        }
    }

    fun correctQuizQuestion(updated: QuizQuestion) {
        val run = _uiState.value.toolOverlay as? ToolOverlay.QuizRun ?: return
        val old = run.questions[run.index]
        repo.replaceQuestionGlobally(old.text, updated)
        repo.recordQuizAnswer(updated, run.reviewSelectedOption == updated.correctIndex)
        val mutable = run.questions.toMutableList()
        mutable[run.index] = updated
        _uiState.update { it.copy(toolOverlay = run.copy(questions = mutable)) }
    }

    fun deleteQuizQuestion() {
        val run = _uiState.value.toolOverlay as? ToolOverlay.QuizRun ?: return
        val old = run.questions[run.index]
        repo.replaceQuestionGlobally(old.text, null)
        val remaining = run.questions.filterIndexed { i, _ -> i != run.index }
        startQuizAt(remaining, run.index, run.score, run.saveable, run.isRushHour)
    }

    fun saveCompletedQuiz(questions: List<QuizQuestion>) {
        repo.saveQuiz(questions)
        emitToast("Cuestionario guardado ✅")
        refreshMetrics()
    }

    fun openSavedQuizzes() {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.SavedQuizzesList(repo.loadSavedQuizzes())) }
    }

    fun deleteSavedQuiz(index: Int) {
        repo.deleteSavedQuiz(index)
        _uiState.update { it.copy(toolOverlay = ToolOverlay.SavedQuizzesList(repo.loadSavedQuizzes())) }
    }

    fun startFlashcards() {
        val pool = repo.loadSavedQuizzes().flatMap { it.questions }.shuffled()
        if (pool.isEmpty()) {
            emitToast("Guarda un cuestionario primero para crear tarjetas")
            return
        }
        _uiState.update { it.copy(toolOverlay = ToolOverlay.FlashcardsRun(pool, false)) }
    }

    fun flipFlashcard() {
        val cur = _uiState.value.toolOverlay as? ToolOverlay.FlashcardsRun ?: return
        _uiState.update { it.copy(toolOverlay = cur.copy(revealed = !cur.revealed)) }
    }

    fun answerFlashcard(knewIt: Boolean) {
        val cur = _uiState.value.toolOverlay as? ToolOverlay.FlashcardsRun ?: return
        if (cur.queue.isEmpty()) return
        val head = cur.queue.first()
        val nextQueue = if (knewIt) cur.queue.drop(1) else cur.queue.drop(1) + head
        if (nextQueue.isEmpty()) {
            _uiState.update { it.copy(toolOverlay = null) }
            emitToast("¡Repaso de tarjetas completado! 🎉")
        } else {
            _uiState.update { it.copy(toolOverlay = ToolOverlay.FlashcardsRun(nextQueue, false)) }
        }
    }

    // ---------- Trainer ----------
    private fun startTrainer(material: String, completed: List<String> = emptyList(), discarded: String = "") {
        val prompt = buildString {
            appendLine(material)
            appendLine()
            append("Inventa UNA sola situación práctica y breve basada en ese texto y termina preguntando qué haría yo. No des la respuesta.")
            if (completed.isNotEmpty()) append("\nQue sea distinta de estas:\n${completed.joinToString("\n")}")
            if (discarded.isNotEmpty()) append("\nTampoco uses esta: $discarded")
        }
        executePrompt("Preparando escenario", prompt) { scenario ->
            repo.saveTrainerSession(material, completed, scenario)
            _uiState.update {
                it.copy(toolOverlay = ToolOverlay.TrainerRun(material, completed, scenario))
            }
        }
    }

    fun submitTrainerAnswer(answer: String, correction: String = "") {
        val run = _uiState.value.toolOverlay as? ToolOverlay.TrainerRun ?: return
        val prompt = "${run.material}\n\nSituación: ${run.scenario}\nMi respuesta: $answer\n" +
            (if (correction.isBlank()) "" else "Corrección a tener en cuenta: $correction\n") +
            "\nComo entrenador, di en máximo 90 palabras si es correcta según el texto, por qué y qué faltó."
        executePrompt("Evaluando respuesta", prompt) { feedback ->
            _uiState.update {
                it.copy(toolOverlay = run.copy(lastAnswer = answer, feedback = feedback))
            }
        }
    }

    fun nextTrainerScenario() {
        val run = _uiState.value.toolOverlay as? ToolOverlay.TrainerRun ?: return
        if (run.completed.size >= 3) {
            repo.deleteSession("entrenador")
            _uiState.update { it.copy(toolOverlay = null) }
            emitToast("¡Sesión de entrenamiento completada!")
        } else {
            startTrainer(run.material, run.completed + run.scenario)
        }
    }

    fun replaceTrainerScenario() {
        val run = _uiState.value.toolOverlay as? ToolOverlay.TrainerRun ?: return
        startTrainer(run.material, run.completed, run.scenario)
    }
// ---------- Document Q&A & Mind Map ----------
    /**
     * Pregunta sobre un documento. Recibe el texto completo (ya cargado por el caller).
     *
     * IMPORTANTE: este método ya NO guarda el texto completo en `DocQAResult`.
     * Solo guarda la ruta del archivo (`docPath`), que ocupa ~100 bytes. El texto
     * completo se lee on-demand cuando el usuario hace un follow-up
     * (ver `askDocumentByName`).
     *
     * @param docText Texto completo del documento (ya en RAM). Solo se usa para
     *        construir el prompt. NO se guarda en el estado.
     */
    fun askDocument(docName: String, docText: String, question: String) {
        val q = question.trim()
        if (q.isEmpty()) return
        val keywords = TextProcessing.extractKeywords(q)
        // `windowed` crea ~length/1200 strings. Lo hacemos en IO para no bloquear
        // el hilo principal con libros grandes.
        val joined = run {
            // Síncrono es aceptable: si el doc es grande, el caller ya lo leyó en IO.
            // Aquí solo construimos los chunks (CPU-bound pero rápido).
            val chunks = docText.windowed(1500, 1200, true)
                .sortedByDescending { chunk ->
                    val norm = TextProcessing.normalizeForSearch(chunk)
                    keywords.count { it in norm }
                }.take(3)
            chunks.joinToString("\n\n— — —\n\n") to chunks
        }
        val (joinedExcerpts, chunks) = joined
        // Resolvemos la ruta del documento para guardarla en el estado (String corto)
        // en vez del texto completo (1-5 MB).
        val docPath = _uiState.value.documents.firstOrNull { it.name == docName }?.file?.absolutePath.orEmpty()
        executePrompt(
            title = "Consultando documento",
            prompt = "TEXTO:\n${chunks.joinToString("\n…\n")}\n\nPregunta: $q\n\nResponde en español solo con ese texto. Si no está, dilo.",
        ) { answer ->
            _uiState.update {
                it.copy(toolOverlay = ToolOverlay.DocQAResult(docName, docPath, q, answer, joinedExcerpts))
            }
        }
    }

    /**
     * Versión on-demand: NO recibe el texto completo.
     * Lo lee del disco en IO cuando hace falta, evitando retener 1-5 MB en RAM
     * mientras el overlay está abierto.
     *
     * La usa el botón "Preguntar" del overlay `DocQAResult` (follow-up) y
     * `SourcePickerView` para el caso `DOC_QA`.
     */
    fun askDocumentByName(docName: String, question: String) {
        val q = question.trim()
        if (q.isEmpty()) return
        val doc = _uiState.value.documents.firstOrNull { it.name == docName } ?: run {
            emitToast("El documento ya no está disponible")
            return
        }
        viewModelScope.launch {
            val docText = withContext(Dispatchers.IO) {
                runCatching { doc.file.readText() }.getOrDefault("")
            }
            if (docText.isBlank()) {
                emitToast("No se pudo leer el documento")
                return@launch
            }
            askDocument(docName, docText, q)
        }
    }

    fun openConceptMapViewer(map: ConceptMapData) {
        runCatching { repo.saveConceptMapPipeFormat(map.title, map.toPipeFormat()) }
        _uiState.update { it.copy(toolOverlay = ToolOverlay.ConceptMapViewer(map)) }
    }

    fun generateMindMap(
        title: String,
        text: String,
        mode: ConceptMapMode = ConceptMapMode.STRICT,
        temperature: Double = mode.temperature,
        density: ConceptMapDensity = ConceptMapDensity.COMPACT,
    ) {
        val safeTemp = temperature.coerceIn(0.0, 1.2)
        val effectiveMode = ConceptMapMode.fromTemperature(safeTemp)
        val prompt = ConceptMapParser.buildPrompt(text, effectiveMode, density)
        val sys = ConceptMapParser.systemInstructionFor(effectiveMode)
        executePrompt(
            title = "Mapa conceptual (${effectiveMode.label})",
            prompt = prompt,
            systemInstruction = sys,
            temperature = safeTemp,
            topK = ConceptMapMode.topKFor(safeTemp),
            topP = ConceptMapMode.topPFor(safeTemp),
            progressLabel = { partial ->
                val count = partial.lines().count { it.count { c -> c == '|' } >= 3 || it.contains("-->") }
                if (count > 0) "Trazando nodos ($count encontrados)…" else "Analizando conceptos…"
            },
        ) { result ->
            val mapData = ConceptMapParser.parse(
                rawOutput = result,
                sourceTitle = title,
                sourceText = text,
                mode = effectiveMode,
                temperature = safeTemp,
                density = density,
            )
            runCatching { repo.saveConceptMapPipeFormat(mapData.title, mapData.toPipeFormat()) }
            _uiState.update { it.copy(toolOverlay = ToolOverlay.ConceptMapViewer(mapData)) }
        }
    }

    fun shareConceptMapImage(map: ConceptMapData, isDark: Boolean, accentColorArgb: Int) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    renderConceptMapToWebp(getApplication(), map, isDark, accentColorArgb)
                }
            }.onSuccess { file ->
                _events.tryEmit(UiEvent.ShareImage(file, map.title))
            }.onFailure { err ->
                emitToast("No se pudo exportar la imagen: ${err.message ?: "error"}")
            }
        }
    }

    // ---------- Notes ----------
    fun openNotes(tag: String = "") {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.NotesList(repo.loadNotes(), tag)) }
    }

    fun addOrUpdateNote(index: Int, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val notes = repo.loadNotes().toMutableList()
        if (index in notes.indices) notes[index] = clean else notes.add(clean)
        repo.saveNotes(notes)
        val activeTag = (_uiState.value.toolOverlay as? ToolOverlay.NotesList)?.activeTag.orEmpty()
        _uiState.update { it.copy(toolOverlay = ToolOverlay.NotesList(notes, activeTag)) }
    }

    fun deleteNote(index: Int) {
        val notes = repo.loadNotes().filterIndexed { i, _ -> i != index }
        repo.saveNotes(notes)
        val activeTag = (_uiState.value.toolOverlay as? ToolOverlay.NotesList)?.activeTag.orEmpty()
        _uiState.update { it.copy(toolOverlay = ToolOverlay.NotesList(notes, activeTag)) }
    }

    fun saveTextAsDocument(text: String) {
        repo.saveDocument("Texto_${System.currentTimeMillis() / 1000}.txt", text)
        emitToast("Guardado en Biblioteca")
        refreshDocs()
    }

    fun saveTextAsNote(text: String) {
        val updated = repo.loadNotes() + text.trim()
        repo.saveNotes(updated)
        emitToast("Guardado en Notas")
    }

    // ---------- Favorites ----------
    fun addFavorite(text: String, contactName: String) {
        val updated = repo.loadFavorites() + FavoriteItem(text, contactName, System.currentTimeMillis())
        repo.saveFavorites(updated)
        emitToast("Guardado en Favoritos ⭐")
        // Solo actualizamos el contador, no recargamos todo.
        _uiState.update { it.copy(favoritesCount = updated.size) }
    }

    fun openFavorites(query: String = "") {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.FavoritesList(repo.loadFavorites(), query)) }
    }

    fun updateFavoriteTag(item: FavoriteItem, tag: String) {
        val cleanTag = tag.trim().removePrefix("#").replace(' ', '_').lowercase()
        val updated = repo.loadFavorites().map {
            if (it.timestamp == item.timestamp && it.text == item.text) {
                it.copy(tag = if (cleanTag.isEmpty()) "" else "#$cleanTag")
            } else it
        }
        repo.saveFavorites(updated)
        val q = (_uiState.value.toolOverlay as? ToolOverlay.FavoritesList)?.query.orEmpty()
        _uiState.update { it.copy(toolOverlay = ToolOverlay.FavoritesList(updated, q)) }
    }

    fun deleteFavorite(item: FavoriteItem) {
        val updated = repo.loadFavorites().filterNot { it.timestamp == item.timestamp && it.text == item.text }
        repo.saveFavorites(updated)
        val q = (_uiState.value.toolOverlay as? ToolOverlay.FavoritesList)?.query.orEmpty()
        _uiState.update {
            it.copy(
                toolOverlay = ToolOverlay.FavoritesList(updated, q),
                favoritesCount = updated.size,
            )
        }
    }

    // ---------- Archived & Tasks ----------
    fun openArchivedList(isGroup: Boolean) {
        val items = repo.loadArchivedChats().filter { it.isGroup == isGroup }.reversed()
        _uiState.update { it.copy(toolOverlay = ToolOverlay.ArchivedList(isGroup, items)) }
    }

    fun openTasksList() {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.TasksList(repo.loadTasks())) }
    }

    fun clearCompletedTasks() {
        repo.clearCompletedTasks()
        val tasks = repo.loadTasks()
        _uiState.update {
            it.copy(
                toolOverlay = ToolOverlay.TasksList(tasks),
                tasks = tasks,
            )
        }
    }

    fun deleteTask(index: Int) {
        repo.deleteTaskAt(index)
        val tasks = repo.loadTasks()
        _uiState.update {
            it.copy(
                toolOverlay = ToolOverlay.TasksList(tasks),
                tasks = tasks,
            )
        }
    }

    // ---------- Stories ----------
    fun openStories() {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.StoriesList(repo.loadStories())) }
    }

    fun startNewStory(theme: String) {
        val clean = theme.replace('\n', ' ').ifBlank { "Aventura" }
        val file = File(repo.storiesDir, "${System.currentTimeMillis()}.txt")
        continueStory(file, clean, "Empieza la historia.")
    }

    fun continueStory(file: File, theme: String, decision: String) {
        val date = java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale("es")).format(System.currentTimeMillis())
        val before = if (file.exists()) runCatching { file.readText() }.getOrDefault("") else "$theme · $date"
        executePrompt(
            title = "Escribiendo historia",
            prompt = "Eres el narrador de un juego interactivo de $theme en español.\n" +
                "Historia hasta ahora:\n${before.take(300)}\n…\n${before.takeLast(2500)}\n\n" +
                "El jugador decide: $decision\nContinúa en máximo 90 palabras, en párrafos cortos sin líneas en blanco, y termina con tres opciones numeradas.",
            progressLabel = { it.takeLast(140).ifBlank { "Escribiendo…" } },
        ) { chapter ->
            val saved = repo.saveStory(file, "$before\n\n» $decision\n${chapter.replace(Regex("\n\\s*\n"), "\n")}")
            _uiState.update { it.copy(toolOverlay = ToolOverlay.StoryPlay(saved)) }
        }
    }

    fun openStory(story: StoryEntry) {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.StoryPlay(story)) }
    }

    fun deleteStory(story: StoryEntry) {
        story.file.delete()
        _uiState.update { it.copy(toolOverlay = ToolOverlay.StoriesList(repo.loadStories())) }
    }

    // ---------- Local Dream Prompt Studio ----------
    fun openPromptStudio() {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.PromptStudio()) }
    }

    fun generateImagePrompt(idea: String, styles: String) {
        if (idea.isBlank()) return
        executePrompt(
            title = "Creando prompt",
            prompt = if (styles.isBlank()) idea.take(600) else "${idea.take(600)}\nStyle: $styles",
            systemInstruction = "You turn a Spanish idea into an image prompt. Answer with ONE line only: " +
                "short English tags separated by commas, at most 30 tags, most important first. No explanations.",
            temperature = 0.4,
        ) { raw ->
            val line = raw.lines().firstOrNull { it.contains(',') } ?: raw
            val trimmed = TextProcessing.trimPromptTokens("$styles, ${line.substringAfter(':').trim(' ', '"', '*', '.')}")
            _uiState.update { it.copy(toolOverlay = ToolOverlay.PromptStudio(positive = trimmed)) }
        }
    }

    fun launchLocalDream() {
        engine.releaseMemory()
        imageEngine.stopServer()
        _uiState.update { it.copy(isModelLoaded = false, modelStatusText = "Modelo pausado para Local Dream") }
        _events.tryEmit(UiEvent.OpenLocalDream())
    }

    // ---------- Local Image Studio ----------
    fun openImageStudio(initialPrompt: String? = null, initialNegative: String? = null) {
        // Bidirectional RAM swap: free idle LLM before opening/importing heavy image models
        val releasedLlm = if (engine.isLoaded && !_uiState.value.isBusy && _uiState.value.handsFreeContactPath == null) {
            engine.releaseMemory()
            true
        } else {
            false
        }
        _uiState.update { cur ->
            cur.copy(
                toolOverlay = ToolOverlay.ImageStudio,
                isModelLoaded = engine.isLoaded,
                loadedSlot = engine.currentLoadedSlot,
                modelStatusText = if (releasedLlm) "LLM liberado para Estudio de Imagen" else cur.modelStatusText,
                imageStudio = cur.imageStudio.copy(
                    prompt = initialPrompt ?: cur.imageStudio.prompt,
                    negativePrompt = initialNegative ?: cur.imageStudio.negativePrompt,
                    errorText = null,
                ),
            )
        }
        refreshImageStudio()
        if (releasedLlm) refreshMemoryInfo()
    }

    fun closeImageStudio() {
        if (!_uiState.value.imageStudio.isGenerating) {
            imageEngine.stopServer()
        }
        _uiState.update {
            it.copy(
                toolOverlay = null,
                imageStudio = it.imageStudio.copy(runtime = imageEngine.getRuntimeStatus()),
            )
        }
    }

    /**
     * Full refresh de todo el Image Studio. Solo para arranque y openImageStudio.
     * Operaciones normales deben usar refreshImageModels/Gallery/Runtime/Presets.
     */
    fun refreshImageStudio() {
        viewModelScope.launch {
            val data = withContext(Dispatchers.IO) {
                val models = imageRepo.listModels()
                val gallery = imageRepo.loadGallery()
                val trash = imageRepo.loadTrash()
                val albums = imageStore.loadAlbums()
                val vaultConfig = imageStore.loadVaultConfig()
                val runtime = imageEngine.getRuntimeStatus()
                val presets = imageStore.loadPresets()
                val savedSeeds = imageStore.loadSavedSeeds()
                val profiles = imageStore.loadModelProfiles()
                listOf(models, gallery, runtime, presets, savedSeeds, profiles, trash, albums, vaultConfig)
            }
            @Suppress("UNCHECKED_CAST")
            val models = data[0] as List<LocalImageModel>
            @Suppress("UNCHECKED_CAST")
            val gallery = data[1] as List<GeneratedImageRecord>
            val runtime = data[2] as com.example.data.image.ImageRuntimeStatus
            @Suppress("UNCHECKED_CAST")
            val presets = data[3] as List<ImagePreset>
            @Suppress("UNCHECKED_CAST")
            val savedSeeds = data[4] as List<SavedSeedEntry>
            @Suppress("UNCHECKED_CAST")
            val profiles = data[5] as Map<String, ModelProfileMeta>
            @Suppress("UNCHECKED_CAST")
            val trash = data[6] as List<GeneratedImageRecord>
            @Suppress("UNCHECKED_CAST")
            val albums = data[7] as List<com.example.data.image.ImageAlbum>
            val vaultConfig = data[8] as com.example.data.image.ImageVaultConfig
            _uiState.update { cur ->
                val keptSelection = cur.imageStudio.selectedModelId
                    ?.takeIf { id -> models.any { it.id == id } }
                    ?: models.firstOrNull()?.id
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        models = models,
                        selectedModelId = keptSelection,
                        gallery = gallery,
                        trash = trash,
                        albums = albums,
                        vaultConfig = vaultConfig,
                        runtime = runtime,
                        presets = presets,
                        savedSeeds = savedSeeds,
                        modelProfiles = profiles,
                    ),
                )
            }
        }
    }

    /** Solo recarga la lista de modelos (tras importar o eliminar). */
    fun refreshImageModels() {
        viewModelScope.launch {
            val models = withContext(Dispatchers.IO) { imageRepo.listModels() }
            _uiState.update { cur ->
                val keptSelection = cur.imageStudio.selectedModelId
                    ?.takeIf { id -> models.any { it.id == id } }
                    ?: models.firstOrNull()?.id
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        models = models,
                        selectedModelId = keptSelection,
                    ),
                )
            }
        }
    }

    /** Solo recarga galería + papelera (tras generar o borrar imágenes). */
    fun refreshImageGallery() {
        viewModelScope.launch {
            val (gallery, trash) = withContext(Dispatchers.IO) {
                imageRepo.loadGallery() to imageRepo.loadTrash()
            }
            _uiState.update { cur ->
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        gallery = gallery,
                        trash = trash,
                    ),
                )
            }
        }
    }

    /** Solo recarga el runtime del motor de imagen (tras start/stop server). */
    fun refreshImageRuntime() {
        val runtime = imageEngine.getRuntimeStatus()
        _uiState.update { cur ->
            cur.copy(imageStudio = cur.imageStudio.copy(runtime = runtime))
        }
    }

    fun updateImageStudioState(transform: (ImageStudioState) -> ImageStudioState) {
        _uiState.update { it.copy(imageStudio = transform(it.imageStudio)) }
    }

    fun selectImageModel(modelId: String) {
        _uiState.update { cur ->
            cur.copy(imageStudio = cur.imageStudio.copy(selectedModelId = modelId, errorText = null))
        }
    }

    fun importImageModelZip(uri: Uri) {
        if (_uiState.value.imageStudio.isImportingModel || _uiState.value.imageStudio.isGenerating) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    imageStudio = it.imageStudio.copy(
                        isImportingModel = true,
                        importStatusText = "Leyendo archivo .zip…",
                        errorText = null,
                    ),
                )
            }
            try {
                val imported = imageRepo.importModelZip(uri) { msg ->
                    _uiState.update { cur ->
                        cur.copy(imageStudio = cur.imageStudio.copy(importStatusText = msg))
                    }
                }
                val models = withContext(Dispatchers.IO) { imageRepo.listModels() }
                _uiState.update { cur ->
                    cur.copy(
                        imageStudio = cur.imageStudio.copy(
                            models = models,
                            selectedModelId = imported.id,
                            isImportingModel = false,
                            importStatusText = "",
                        ),
                    )
                }
                emitToast("Modelo importado: ${imported.name} (${imported.backend.badgeLabel})")
            } catch (e: Throwable) {
                _uiState.update { cur ->
                    cur.copy(
                        imageStudio = cur.imageStudio.copy(
                            isImportingModel = false,
                            importStatusText = "",
                            errorText = e.message ?: "No se pudo importar el .zip",
                        ),
                    )
                }
                emitToast("Error importando modelo: ${e.message}")
            }
        }
    }

    fun deleteImageModel(model: LocalImageModel) {
        viewModelScope.launch {
            if (_uiState.value.imageStudio.runtime.loadedModelId == model.id) {
                imageEngine.stopServer()
            }
            withContext(Dispatchers.IO) { imageRepo.deleteModel(model) }
            // Solo refrescamos modelos: la galería no cambia.
            refreshImageModels()
            refreshImageRuntime()
            emitToast("Modelo eliminado")
        }
    }

    fun enhanceStudioPromptWithLlm(stylesCsv: String) {
        val idea = _uiState.value.imageStudio.prompt.trim()
        if (idea.isBlank()) return
        pushPromptUndoSnapshot()
        imageEngine.stopServer()
        executePrompt(
            title = "Optimizando prompt",
            prompt = if (stylesCsv.isBlank()) idea.take(600) else "${idea.take(600)}\nStyle: $stylesCsv",
            systemInstruction = "You turn a Spanish or English image idea into a Stable Diffusion 1.5 prompt. " +
                "Answer with ONE line only: short English tags separated by commas, at most 30 tags, most important first. No explanations.",
            temperature = 0.4,
        ) { raw ->
            val line = raw.lines().firstOrNull { it.contains(',') } ?: raw
            val merged = if (stylesCsv.isBlank()) line else "$stylesCsv, $line"
            val trimmed = TextProcessing.trimPromptTokens(merged.substringAfter(':').trim(' ', '"', '*', '.'))
            _uiState.update {
                it.copy(
                    toolOverlay = ToolOverlay.ImageStudio,
                    imageStudio = it.imageStudio.copy(
                        prompt = trimmed,
                        originalIdeaEs = it.imageStudio.originalIdeaEs.ifBlank { idea },
                        errorText = null,
                    ),
                )
            }
        }
    }

    fun enhanceStudioNegativePromptWithLlm(stylesCsv: String) {
        val studio = _uiState.value.imageStudio
        val currentNeg = studio.negativePrompt.trim()
        val positiveCtx = studio.prompt.trim()
        if (currentNeg.isBlank() && positiveCtx.isBlank() && stylesCsv.isBlank()) return
        pushPromptUndoSnapshot()
        imageEngine.stopServer()
        val inputPrompt = buildString {
            if (positiveCtx.isNotBlank()) appendLine("Positive prompt: ${positiveCtx.take(500)}")
            if (stylesCsv.isNotBlank()) appendLine("Style: $stylesCsv")
            if (currentNeg.isNotBlank()) appendLine("Current negative prompt to improve: ${currentNeg.take(500)}")
            else appendLine("Generate a strong negative prompt tailored to the positive prompt and style.")
        }
        executePrompt(
            title = "Optimizando negativo",
            prompt = inputPrompt,
            systemInstruction = "You craft or refine a Stable Diffusion 1.5 negative prompt (things to avoid). " +
                "Translate any Spanish terms to English. Answer with ONE line only: concise English tags separated by commas, " +
                "at most 30 tags, targeting quality issues, anatomy errors, and style mismatches. No explanations.",
            temperature = 0.35,
        ) { raw ->
            val line = raw.lines().firstOrNull { it.contains(',') } ?: raw
            val cleaned = TextProcessing.trimPromptTokens(line.substringAfter(':').trim(' ', '"', '*', '.'))
            if (cleaned.isNotBlank()) {
                _uiState.update {
                    it.copy(
                        toolOverlay = ToolOverlay.ImageStudio,
                        imageStudio = it.imageStudio.copy(negativePrompt = cleaned, errorText = null),
                    )
                }
            }
        }
    }

    fun startImageGeneration() {
        val studio = _uiState.value.imageStudio
        if (studio.isGenerating || studio.isImportingModel) return
        val model = studio.models.firstOrNull { it.id == studio.selectedModelId }
        if (model == null) {
            emitToast("Primero importa un modelo .zip compatible")
            return
        }
        val prompt = studio.prompt.trim()
        if (prompt.isEmpty()) {
            emitToast("Escribe un prompt para generar")
            return
        }
        if (!imageEngine.isBinaryPresent) {
            _uiState.update {
                it.copy(
                    imageStudio = it.imageStudio.copy(
                        errorText = "El motor nativo QNN aún no está incluido en esta vista previa. Sincroniza a GitHub para compilar el APK v7.2 con el motor integrado.",
                    ),
                )
            }
            return
        }

        if (engine.isLoaded) {
            engine.releaseMemory()
            _uiState.update {
                it.copy(isModelLoaded = false, loadedSlot = null, modelStatusText = "RAM cedida al Estudio de Imagen")
            }
        }

        val seed = studio.seedText.toLongOrNull() ?: -1L
        val req = ImageGenerationRequest(
            model = model,
            prompt = prompt,
            negativePrompt = studio.negativePrompt.trim(),
            width = studio.width,
            height = studio.height,
            steps = studio.steps,
            cfg = studio.cfg,
            seed = seed,
            showDiffusionProcess = studio.showLivePreview,
            showDiffusionStride = 2,
        )

        _uiState.update {
            it.copy(
                imageStudio = it.imageStudio.copy(
                    isGenerating = true,
                    progressStep = 0,
                    progressTotalSteps = req.steps,
                    statusText = "Arrancando ${model.backend.badgeLabel}…",
                    livePreviewBytes = null,
                    errorText = null,
                ),
            )
        }

        imageGenJob = viewModelScope.launch {
            try {
                val out = imageEngine.generate(
                    request = req,
                    onStatus = { status ->
                        _uiState.update { cur ->
                            cur.copy(imageStudio = cur.imageStudio.copy(statusText = status, runtime = imageEngine.getRuntimeStatus()))
                        }
                    },
                    onProgress = { step, total, preview ->
                        _uiState.update { cur ->
                            cur.copy(
                                imageStudio = cur.imageStudio.copy(
                                    progressStep = step,
                                    progressTotalSteps = total,
                                    livePreviewBytes = preview ?: cur.imageStudio.livePreviewBytes,
                                ),
                            )
                        }
                    },
                )
                val record = withContext(Dispatchers.IO) {
                    imageRepo.saveGeneratedImage(out.pngBytes, req, out.seed, out.width, out.height, out.durationMs)
                }
                val updatedProfiles = withContext(Dispatchers.IO) {
                    recordModelBenchmark(model.id, out.durationMs, req.steps, record.file.absolutePath)
                }
                // Actualizamos el estado localmente con el nuevo record en vez de recargar
                // TODA la galería (que puede tener cientos de records con thumbnails).
                _uiState.update { cur ->
                    cur.copy(
                        imageStudio = cur.imageStudio.copy(
                            isGenerating = false,
                            livePreviewBytes = null,
                            latestResult = record,
                            gallery = listOf(record) + cur.imageStudio.gallery,
                            modelProfiles = updatedProfiles,
                            statusText = "Listo en ${"%.1f".format(out.durationMs / 1000f)} s",
                            runtime = imageEngine.getRuntimeStatus(),
                        ),
                    )
                }
                emitToast("Imagen creada en ${"%.1f".format(out.durationMs / 1000f)} s")
            } catch (e: kotlinx.coroutines.CancellationException) {
                _uiState.update { cur ->
                    cur.copy(
                        imageStudio = cur.imageStudio.copy(
                            isGenerating = false,
                            livePreviewBytes = null,
                            statusText = "Generación detenida",
                            runtime = imageEngine.getRuntimeStatus(),
                        ),
                    )
                }
                emitToast("Generación detenida")
            } catch (e: Throwable) {
                val msg = e.message ?: "Error al generar imagen"
                _uiState.update { cur ->
                    cur.copy(
                        imageStudio = cur.imageStudio.copy(
                            isGenerating = false,
                            livePreviewBytes = null,
                            errorText = msg,
                            runtime = imageEngine.getRuntimeStatus(),
                        ),
                    )
                }
                emitToast(msg.take(120))
            }
        }
    }

    fun cancelImageGeneration() {
        imageEngine.cancelGeneration()
        imageGenJob?.cancel()
    }

    fun unloadImageServer() {
        if (_uiState.value.imageStudio.isGenerating) {
            emitToast("Detén la generación primero")
            return
        }
        imageEngine.stopServer()
        _uiState.update { cur ->
            cur.copy(imageStudio = cur.imageStudio.copy(runtime = imageEngine.getRuntimeStatus(), statusText = "Motor descargado de RAM"))
        }
        emitToast("Memoria del motor de imagen liberada")
    }

    fun deleteGeneratedImage(record: GeneratedImageRecord) {
        deleteGeneratedImages(listOf(record))
    }

    fun deleteGeneratedImages(records: List<GeneratedImageRecord>) {
        if (records.isEmpty()) return
        val deletedIds = records.mapTo(mutableSetOf()) { it.id }
        viewModelScope.launch {
            val (gallery, trash) = withContext(Dispatchers.IO) {
                imageRepo.softDeleteImages(records)
                imageRepo.loadGallery() to imageRepo.loadTrash()
            }
            _uiState.update { cur ->
                cur.copy(
                    imageStudio = cur.imageStudio.copy(
                        gallery = gallery,
                        trash = trash,
                        lastTrashedBatch = records,
                        latestResult = cur.imageStudio.latestResult?.takeUnless { it.id in deletedIds },
                    ),
                )
            }
            emitToast(
                if (records.size == 1) "Movida a Papelera (30 días)"
                else "${records.size} movidas a Papelera (30 días)",
            )
        }
    }

    fun saveGeneratedImageToGallery(record: GeneratedImageRecord) {
        viewModelScope.launch {
            imageRepo.saveToDeviceGallery(record)
                .onSuccess { emitToast("Guardada en Galería (Pictures/ChatLocal)") }
                .onFailure { emitToast("No se pudo guardar: ${it.message}") }
        }
    }

    fun saveGeneratedImagesToGallery(records: List<GeneratedImageRecord>) {
        if (records.isEmpty()) return
        viewModelScope.launch {
            emitToast("Guardando ${records.size} imágenes…")
            val (saved, failed) = imageRepo.saveMultipleToDeviceGallery(records)
            val msg = when {
                failed == 0 && saved == 1 -> "1 imagen guardada en Galería"
                failed == 0 -> "$saved imágenes guardadas en Galería (Pictures/ChatLocal)"
                else -> "Guardadas $saved, fallaron $failed"
            }
            emitToast(msg)
        }
    }

    fun shareGeneratedImage(record: GeneratedImageRecord) {
        val strip = _uiState.value.imageStudio.stripMetadataOnShare
        if (!strip || !record.file.extension.equals("png", true)) {
            _events.tryEmit(UiEvent.ShareImage(record.file, if (strip) "" else record.prompt))
            return
        }
        viewModelScope.launch {
            val cleanFile = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = record.file.readBytes()
                    val stripped = com.example.data.image.PngMetadataCodec.stripTextMetadata(raw)
                    val out = File(getApplication<Application>().cacheDir, "share_clean_${record.timestamp}.png")
                    out.writeBytes(stripped)
                    out
                }.getOrDefault(record.file)
            }
            _events.tryEmit(UiEvent.ShareImage(cleanFile, ""))
        }
    }

    fun sendGeneratedImageToChat(record: GeneratedImageRecord) {
        viewModelScope.launch {
            val target = _uiState.value.openContact
                ?: _uiState.value.contacts.firstOrNull { !it.isGroup }
            if (target == null) {
                emitToast("Crea un chat primero")
                return@launch
            }
            val copied = withContext(Dispatchers.IO) {
                val dest = File(repo.photosDir, "gen_${record.timestamp}.png")
                record.file.copyTo(dest, overwrite = true)
            }
            imageEngine.stopServer()
            _uiState.update {
                it.copy(
                    toolOverlay = null,
                    pendingPhotoSend = PendingPhotoSend(target, copied),
                )
            }
        }
    }

    // ---------- Storage Cleaner (cleanStorage moved to ChatLocalViewModelSettingsExt.kt) ----------
    fun openStorageCleaner() {
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) { repo.computeStorageStats() }
            _uiState.update { it.copy(toolOverlay = ToolOverlay.StorageCleaner(stats)) }
        }
    }

    // ---------- Quick Templates ----------
    fun addQuickTemplate(name: String, prompt: String) {
        if (name.isBlank() || prompt.isBlank()) return
        repo.addCustomTemplate(name, prompt)
        viewModelScope.launch {
            val templates = withContext(Dispatchers.IO) { repo.loadTemplates() }
            _uiState.update { it.copy(templates = templates) }
        }
    }

    fun deleteQuickTemplate(name: String) {
        repo.deleteCustomTemplate(name)
        viewModelScope.launch {
            val templates = withContext(Dispatchers.IO) { repo.loadTemplates() }
            _uiState.update { it.copy(templates = templates) }
        }
    }

    // ---------- External Shared Text ----------
    fun handleIncomingSharedText(text: String) {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.SharedTextAction(text)) }
    }

    // ---------- Helpers ----------
    fun emitToast(msg: String) {
        _events.tryEmit(UiEvent.Toast(msg))
    }

    fun emitShare(text: String) {
        _events.tryEmit(UiEvent.ShareText(text))
    }

    internal fun updatePinnedNoteInState(note: String) {
        _uiState.update { it.copy(pinnedChatNote = note) }
    }

    internal fun updateImageDiagnosticsState(logs: List<String>, port: Int, qnnBytes: Long) {
        // Cap de logs en RAM para evitar crecimiento sin límite.
        val cappedLogs = if (logs.size > MAX_IMAGE_ENGINE_LOGS_IN_RAM) {
            logs.takeLast(MAX_IMAGE_ENGINE_LOGS_IN_RAM)
        } else logs
        _uiState.update { it.copy(imageEngineLogs = cappedLogs, imageEnginePort = port, imageEngineQnnBytes = qnnBytes) }
    }

    internal fun setPendingExport(title: String, body: String) {
        _uiState.update { it.copy(pendingExportContent = PendingExport(title, body)) }
    }

    internal fun startForegroundIndicator(contactName: String, body: String = "Generando respuesta local…", progress: Int = -1, progressMax: Int = 0) {
        runCatching {
            val app = getApplication<Application>()
            val intent = Intent(app, TrabajoService::class.java)
                .putExtra(TrabajoService.EXTRA_TITLE, contactName)
                .putExtra(TrabajoService.EXTRA_TEXT, body)
                .putExtra(TrabajoService.EXTRA_PROGRESS, progress)
                .putExtra(TrabajoService.EXTRA_PROGRESS_MAX, progressMax)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
        }
    }

    internal fun stopForegroundIndicator() {
        runCatching {
            val app = getApplication<Application>()
            app.stopService(Intent(app, TrabajoService::class.java))
        }
    }

    private fun registerWorkerStopReceiver() {
        val app = getApplication<Application>()
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: Intent?) {
                if (intent?.action != TrabajoService.ACTION_STOP_BROADCAST) return
                if (_uiState.value.isBusy) stopGeneration()
                if (_uiState.value.imageStudio.isGenerating) cancelImageGeneration()
            }
        }
        val filter = android.content.IntentFilter(TrabajoService.ACTION_STOP_BROADCAST)
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(receiver, filter, android.content.Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                app.registerReceiver(receiver, filter)
            }
            workerStopReceiver = receiver
        }
    }

    override fun onCleared() {
        workerStopReceiver?.let { r ->
            runCatching { getApplication<Application>().unregisterReceiver(r) }
        }
        workerStopReceiver = null
        removeThermalListener?.invoke()
        removeThermalListener = null
        idleReleaseJob?.cancel()
        activeTaskJob?.cancel()
        imageGenJob?.cancel()
        imageEngine.stopServer()
        engine.releaseMemory()
        voiceController.shutdown()
        super.onCleared()
    }
}
```[cite: 17]
