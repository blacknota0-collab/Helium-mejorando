package com.example

import com.example.ui.viewmodel.*
import android.Manifest
import android.content.ComponentCallbacks2
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.Trace
import android.provider.MediaStore
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.Coil
import com.example.data.model.ModelSlot
import com.example.data.util.CacheCleaner
import com.example.data.util.RuntimeDiagnostics
import com.example.ui.navigation.ChatLocalRootApp
import com.example.ui.theme.ChatLocalTheme
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.exportBackupZip
import com.example.ui.viewmodel.restoreBackup
import com.example.ui.viewmodel.setBackupFolder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: ChatLocalViewModel by viewModels()
    private var pendingCameraUri: Uri? = null
    private var pendingChatCameraFile: File? = null
    private var pendingModelSlot: ModelSlot = ModelSlot.FAST

    override fun onCreate(savedInstanceState: Bundle?) {
        Trace.beginSection("ChatLocal:Startup")
        try {
            RuntimeDiagnostics.enableDebugStrictMode()
            super.onCreate(savedInstanceState)
            enableEdgeToEdge()
            configureLowRamImageLoader()

            if (savedInstanceState == null) {
                handleIncomingIntent(intent, viewModel)
            }

            // Defer non-critical startup work until frame 1 finishes rendering.
            Looper.myQueue().addIdleHandler {
                if (!isFinishing && !isDestroyed) {
                    CacheCleaner.sweepWithQuota(this, cacheDir)
                    registerDynamicShortcuts()
                    RuntimeDiagnostics.consumeRecentLowMemoryExit(this)?.let {
                        viewModel.emitToast(
                            "La sesión anterior se cerró por poca RAM. Usa el modelo rápido (E2B) si se repite.",
                        )
                    }
                }
                false
            }
        } finally {
            Trace.endSection()
        }

        window.decorView.setOnDragListener { _, event -> handleDrop(event, viewModel) }

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            val notifLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) {}
            LaunchedEffect(Unit) {
                runCatching { reportFullyDrawn() }
                if (Build.VERSION.SDK_INT >= 33) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            val pickModelLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                viewModel.isPickerOpen = false
                uri?.let { viewModel.importModelFile(it, pendingModelSlot) }
            }

            val pickImageModelZipLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                viewModel.isPickerOpen = false
                uri?.let { viewModel.importImageModelZip(it) }
            }

            val pickDocLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                viewModel.isPickerOpen = false
                uri?.let { viewModel.importDocumentUri(it) }
            }

            val pickMdLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                viewModel.isPickerOpen = false
                uri?.let { viewModel.importMarkdownUri(it) }
            }

            val pickPhotoLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.PickVisualMedia(),
            ) { uri ->
                viewModel.isPickerOpen = false
                val target = viewModel.uiState.value.openContact
                if (uri != null && target != null) {
                    viewModel.prepareChatPhoto(target, uri)
                }
            }

            val takeChatPhotoLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.TakePicture(),
            ) { success ->
                viewModel.isPickerOpen = false
                val tempFile = pendingChatCameraFile
                pendingChatCameraFile = null
                val target = viewModel.uiState.value.openContact
                if (success && tempFile != null && tempFile.exists() && target != null) {
                    val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", tempFile)
                    viewModel.prepareChatPhoto(target, uri, tempFileToDelete = tempFile)
                } else {
                    tempFile?.delete()
                }
            }

            val pickOcrGalleryLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.GetContent(),
            ) { uri ->
                viewModel.isPickerOpen = false
                uri?.let { viewModel.scanImageForText(it, deleteAfter = false) }
            }

            val takeOcrPhotoLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.TakePicture(),
            ) { success ->
                viewModel.isPickerOpen = false
                val uri = pendingCameraUri
                pendingCameraUri = null
                if (success && uri != null) {
                    viewModel.scanImageForText(uri, deleteAfter = true)
                } else if (uri != null) {
                    runCatching { contentResolver.delete(uri, null, null) }
                }
            }

            val pickBackupFolderLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree(),
            ) { uri ->
                viewModel.isPickerOpen = false
                uri?.let { viewModel.setBackupFolder(it) }
            }

            val exportBackupZipLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/zip"),
            ) { uri ->
                viewModel.isPickerOpen = false
                uri?.let { viewModel.exportBackupZip(it) }
            }

            val pickRestoreZipLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                viewModel.isPickerOpen = false
                uri?.let { viewModel.restoreBackup(it) }
            }

            val exportTxtLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("text/plain"),
            ) { uri ->
                viewModel.isPickerOpen = false
                uri?.let { viewModel.finishExport(it, asPdf = false) } ?: viewModel.clearPendingExport()
            }

            val exportPdfLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/pdf"),
            ) { uri ->
                viewModel.isPickerOpen = false
                uri?.let { viewModel.finishExport(it, asPdf = true) } ?: viewModel.clearPendingExport()
            }

            val exportMdLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("text/markdown"),
            ) { uri ->
                viewModel.isPickerOpen = false
                uri?.let { viewModel.finishExport(it, asPdf = false) } ?: viewModel.clearPendingExport()
            }

            val voiceLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult(),
            ) { result ->
                viewModel.isPickerOpen = false
                val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                viewModel.handleSpeechResult(spoken)
            }

            fun launchVoice() {
                viewModel.isPickerOpen = true
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                runCatching { voiceLauncher.launch(i) }
                    .onFailure {
                        viewModel.isPickerOpen = false
                        Toast.makeText(this, "Dictado no disponible en este dispositivo", Toast.LENGTH_SHORT).show()
                    }
            }

            fun launchOcrCamera() {
                runCatching {
                    val uri = contentResolver.insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        ContentValues().apply { put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg") },
                    ) ?: error("No se pudo preparar la cámara")
                    pendingCameraUri = uri
                    viewModel.isPickerOpen = true
                    takeOcrPhotoLauncher.launch(uri)
                }.onFailure {
                    viewModel.isPickerOpen = false
                    Toast.makeText(this, "No se pudo abrir la cámara", Toast.LENGTH_SHORT).show()
                }
            }

            fun launchChatCamera() {
                runCatching {
                    val dir = File(cacheDir, "chat_camera").apply { mkdirs() }
                    val file = File(dir, "cap_${System.currentTimeMillis()}.jpg")
                    val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
                    pendingChatCameraFile = file
                    viewModel.isPickerOpen = true
                    takeChatPhotoLauncher.launch(uri)
                }.onFailure {
                    pendingChatCameraFile?.delete()
                    pendingChatCameraFile = null
                    viewModel.isPickerOpen = false
                    Toast.makeText(this, "No se pudo abrir la cámara", Toast.LENGTH_SHORT).show()
                }
            }

            LaunchedEffect(Unit) {
                viewModel.events.collect { event ->
                    dispatchUiEvent(event, viewModel, onRequestVoice = { launchVoice() })
                }
            }

            ChatLocalTheme(
                themeMode = state.settings.themeMode,
                accentIndex = state.settings.accentIndex,
                fontScale = state.settings.fontScale,
            ) {
                ChatLocalRootApp(
                    state = state,
                    viewModel = viewModel,
                    onPickModel = { slot ->
                        pendingModelSlot = slot
                        viewModel.isPickerOpen = true
                        pickModelLauncher.launch(arrayOf("*/*"))
                    },
                    onPickDocument = { viewModel.isPickerOpen = true; pickDocLauncher.launch(arrayOf("*/*")) },
                    onPickMarkdown = { viewModel.isPickerOpen = true; pickMdLauncher.launch(arrayOf("*/*")) },
                    onPickPhoto = {
                        viewModel.isPickerOpen = true
                        pickPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onTakePhoto = { launchChatCamera() },
                    onScanCamera = { launchOcrCamera() },
                    onScanGallery = { viewModel.isPickerOpen = true; pickOcrGalleryLauncher.launch("image/*") },
                    onPickBackupFolder = { viewModel.isPickerOpen = true; pickBackupFolderLauncher.launch(null) },
                    onExportBackupZip = {
                        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
                        viewModel.isPickerOpen = true
                        exportBackupZipLauncher.launch("ChatLocal_$stamp.zip")
                    },
                    onPickRestoreZip = { viewModel.isPickerOpen = true; pickRestoreZipLauncher.launch(arrayOf("application/zip", "*/*")) },
                    onExportTxt = { title -> viewModel.isPickerOpen = true; exportTxtLauncher.launch("$title.txt") },
                    onExportPdf = { title -> viewModel.isPickerOpen = true; exportPdfLauncher.launch("$title.pdf") },
                    onExportMd = { title -> viewModel.isPickerOpen = true; exportMdLauncher.launch("$title.md") },
                    onRequestVoice = { launchVoice() },
                    onPickImageModelZip = {
                        viewModel.isPickerOpen = true
                        pickImageModelZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent, viewModel)
    }

    override fun onStart() {
        super.onStart()
        viewModel.isAppVisible = true
        viewModel.isPickerOpen = false
        viewModel.scheduleIdleRelease()
    }

    override fun onStop() {
        viewModel.onAppStopped()
        runCatching {
            Coil.imageLoader(this).memoryCache?.trimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        }
        super.onStop()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        viewModel.scheduleIdleRelease()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                runCatching { Coil.imageLoader(this).memoryCache?.clear() }
                CacheCleaner.sweep(cacheDir)
                viewModel.onMemoryPressure(level.coerceAtMost(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
            }
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                runCatching { Coil.imageLoader(this).memoryCache?.trimMemory(level) }
                CacheCleaner.sweep(cacheDir)
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                runCatching { Coil.imageLoader(this).memoryCache?.trimMemory(level) }
            }
        }
    }

    override fun onDestroy() {
        pendingCameraUri?.let { runCatching { contentResolver.delete(it, null, null) } }
        pendingChatCameraFile?.let { if (it.exists()) it.delete() }
        pendingCameraUri = null
        pendingChatCameraFile = null
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        super.onLowMemory()
        runCatching { Coil.imageLoader(this).memoryCache?.clear() }
        viewModel.onMemoryPressure(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
    }
}
