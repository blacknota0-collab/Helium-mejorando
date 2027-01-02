@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.data.ai.LocalInferenceEngine
import com.example.data.backup.BackupManager
import com.example.data.docs.DocumentProcessor
import com.example.data.image.ImageModelRepository
import com.example.data.image.ImageStudioStore
import com.example.data.image.LocalImageEngine
import com.example.data.repository.LocalStoreRepository
import com.example.data.voice.VoiceController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce

internal const val MAX_GENERATION_METRICS_IN_RAM = 50
internal const val MAX_IMAGE_ENGINE_LOGS_IN_RAM = 200
internal const val GLOBAL_SEARCH_DEBOUNCE_MS = 250L

class ChatLocalViewModel(internal val app: Application) : AndroidViewModel(app) {

    val repo = LocalStoreRepository(app)

    val engine = LocalInferenceEngine(app, repo.fastModelFile, repo.proModelFile, repo.cacheDir)

    internal val docProcessorDelegate = lazy { DocumentProcessor(app) }

    val docProcessor: DocumentProcessor by docProcessorDelegate

    internal val backupManagerDelegate = lazy { BackupManager(app, repo) }

    val backupManager: BackupManager by backupManagerDelegate

    internal val voiceControllerDelegate = lazy {
        VoiceController(app).apply {
            setSpeechRate(repo.loadSettings().ttsSpeed)
        }
    }

    val voiceController: VoiceController by voiceControllerDelegate

    internal val imageRepoDelegate = lazy { ImageModelRepository(app) }

    val imageRepo: ImageModelRepository by imageRepoDelegate

    internal val imageStoreDelegate = lazy { ImageStudioStore(app) }

    val imageStore: ImageStudioStore by imageStoreDelegate

    internal val imageEngineDelegate = lazy { LocalImageEngine(app) }

    val imageEngine: LocalImageEngine by imageEngineDelegate

    val videoRepository: com.example.data.video.VideoRepository by lazy {
        val db = com.example.data.video.VideoDatabase.getInstance(app)
        com.example.data.video.VideoRepository(db.progresoVideoDao(), db.fuenteVideoDao())
    }

    internal val _uiState = MutableStateFlow(MainUiState())

    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    internal val _streamingText = MutableStateFlow("")

    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    @Volatile

    internal var lastStreamEmitAtMs: Long = 0L

    internal val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)

    val events = _events.asSharedFlow()



    // Flujo dedicado para la búsqueda global: permite debounce + cancelación.

    internal val homeSearchQueryFlow = MutableStateFlow("")

    internal var idleReleaseJob: Job? = null

    internal var activeTaskJob: Job? = null

    internal var imageGenJob: Job? = null

    @Volatile internal var stopRequested: Boolean = false

    @Volatile var isAppVisible: Boolean = true

    @Volatile var isPickerOpen: Boolean = false

    internal var lastQuizStartMs = 0L

    internal var rushHourAccumulatedMs = 0L

    internal var removeThermalListener: (() -> Unit)? = null

    internal var workerStopReceiver: android.content.BroadcastReceiver? = null

    internal val lastStudyDoc = java.util.concurrent.ConcurrentHashMap<String, String>()

    internal var returnToSpace = false

    init {
        initialize()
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

        if (imageEngineDelegate.isInitialized()) {
            imageEngine.stopServer()
        }

        engine.releaseMemory()

        if (voiceControllerDelegate.isInitialized()) {
            voiceController.shutdown()
        }

        super.onCleared()

    }

}
