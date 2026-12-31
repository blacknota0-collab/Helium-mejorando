package com.example

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.ComponentCallbacks2
import androidx.core.content.FileProvider
import androidx.core.content.edit
import coil.Coil
import coil.ImageLoader
import coil.memory.MemoryCache
import com.example.data.model.ModelSlot
import com.example.data.security.AppSecurityGuard
import com.example.data.util.DeviceCapabilityHelper
import com.example.ui.navigation.ChatLocalRootApp
import com.example.ui.theme.ChatLocalTheme
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainTab
import com.example.ui.viewmodel.UiEvent
import com.example.ui.viewmodel.exportBackupZip
import com.example.ui.viewmodel.openFileManager
import com.example.ui.viewmodel.restoreBackup
import com.example.ui.viewmodel.setBackupFolder

class MainActivity : ComponentActivity() {
    private val viewModel: ChatLocalViewModel by viewModels()
    private var pendingCameraUri: Uri? = null
    private var pendingChatCameraFile: java.io.File? = null
    private var pendingModelSlot: ModelSlot = ModelSlot.FAST

    override fun onCreate(savedInstanceState: Bundle?) {
        android.os.Trace.beginSection("ChatLocal:Startup")
        try {
            com.example.data.util.RuntimeDiagnostics.enableDebugStrictMode()
            super.onCreate(savedInstanceState)
            enableEdgeToEdge()
            configureLowRamImageLoader()

            if (savedInstanceState == null) {
                handleIncomingIntent(intent)
            }

            // Defer non-critical startup work until the main thread finishes drawing frame 1.
            android.os.Looper.myQueue().addIdleHandler {
                if (!isFinishing && !isDestroyed) {
                    com.example.data.util.CacheCleaner.sweepWithQuota(this, cacheDir)
                    registerDynamicShortcuts()
                    com.example.data.util.RuntimeDiagnostics.consumeRecentLowMemoryExit(this)?.let {
                        viewModel.emitToast(
                            "La sesión anterior se cerró por poca RAM. Usa el modelo rápido (E2B) si se repite.",
                        )
                    }
                }
                false // run once
            }
        } finally {
            android.os.Trace.endSection()
        }

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            // Request notification permission on Android 13+ and inform ART startup completed.
            val notifLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) {}
            LaunchedEffect(Unit) {
                runCatching { reportFullyDrawn() }
                if (Build.VERSION.SDK_INT >= 33) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            // Activity result launchers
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
                    val dir = java.io.File(cacheDir, "chat_camera").apply { mkdirs() }
                    val file = java.io.File(dir, "cap_${System.currentTimeMillis()}.jpg")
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
                    when (event) {
                        is UiEvent.Toast -> Toast.makeText(this@MainActivity, event.message, Toast.LENGTH_SHORT).show()
                        is UiEvent.ShareText -> {
                            startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, event.text),
                                    "Compartir",
                                ),
                            )
                        }
                        is UiEvent.ShareImage -> {
                            runCatching {
                                val uri = FileProvider.getUriForFile(
                                    this@MainActivity,
                                    "${packageName}.fileprovider",
                                    event.file,
                                )
                                val mime = if (event.file.extension.equals("webp", true)) "image/webp" else "image/png"
                                val send = Intent(Intent.ACTION_SEND)
                                    .setType(mime)
                                    .putExtra(Intent.EXTRA_STREAM, uri)
                                    .putExtra(Intent.EXTRA_TEXT, event.text)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                startActivity(Intent.createChooser(send, "Compartir imagen"))
                            }.onFailure {
                                Toast.makeText(this@MainActivity, "No se pudo compartir la imagen", Toast.LENGTH_SHORT).show()
                            }
                        }
                        is UiEvent.OpenLocalDream -> {
                            val intent = packageManager.getLaunchIntentForPackage(event.packageName)
                            if (intent == null) {
                                Toast.makeText(this@MainActivity, "No encontré Local Dream instalado", Toast.LENGTH_LONG).show()
                            } else {
                                startActivity(intent)
                            }
                        }
                        is UiEvent.NotifyFinished -> {
                            if (viewModel.isAppVisible) {
                                if (viewModel.uiState.value.openContact?.name != event.contactName) {
                                    val msg = when {
                                        !event.success -> "Hubo un error"
                                        event.stopped -> "Respuesta detenida"
                                        else -> "Respuesta lista"
                                    }
                                    Toast.makeText(this@MainActivity, "${event.contactName}: $msg", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                postCompletionNotification(event.contactName, event.success, event.stopped)
                            }
                        }
                        UiEvent.RequestVoiceInput -> launchVoice()
                    }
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
                        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", java.util.Locale.US).format(java.util.Date())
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
        handleIncomingIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        viewModel.isAppVisible = true
        viewModel.isPickerOpen = false
        viewModel.scheduleIdleRelease()
    }

    override fun onStop() {
    viewModel.onAppStopped()
    // Libera el caché de imagen apenas la UI se oculta: si no hay generación activa,
    // el sistema puede reclamar esos MB para el modelo o para otras apps.
    runCatching {
        Coil.imageLoader(this).memoryCache?.trimMemory(
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN,
        )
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
        level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
            runCatching { Coil.imageLoader(this).memoryCache?.clear() }
            com.example.data.util.CacheCleaner.sweep(cacheDir)
            viewModel.onMemoryPressure(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        }
        level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> {
            runCatching { Coil.imageLoader(this).memoryCache?.clear() }
            com.example.data.util.CacheCleaner.sweep(cacheDir)
            viewModel.onMemoryPressure(level)
        }
        level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
            runCatching { Coil.imageLoader(this).memoryCache?.clear() }
            com.example.data.util.CacheCleaner.sweep(cacheDir)
            viewModel.onMemoryPressure(level)
        }
        level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
            // Trim UI bitmaps & stale temp caches right away, keeping active LLM warm until idle TTL.
            runCatching { Coil.imageLoader(this).memoryCache?.trimMemory(level) }
            com.example.data.util.CacheCleaner.sweep(cacheDir)
        }
        level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
            runCatching { Coil.imageLoader(this).memoryCache?.trimMemory(level) }
        }
    }
}

override fun onDestroy() {
    // Limpia archivos temporales de cámara para no dejar basura en cacheDir
    // si el proceso muere entre la captura y el envío.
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

    private fun configureLowRamImageLoader() {
        val safeNetworkClient = com.example.data.security.NetworkShield.createSafeImageClient()
        val nativeProfile = DeviceCapabilityHelper.inspect(this)
        val ramBudgetBytes = (nativeProfile.coilMemoryBudgetMb * 1024L * 1024L).toInt()

        val loader = ImageLoader.Builder(this)
            .okHttpClient(safeNetworkClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(ramBudgetBytes)
                    .build()
            }
            .diskCache {
                coil.disk.DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(32L * 1024 * 1024) // 32 MB en disco
                    .build()
            }
            .allowRgb565(true)
            .crossfade(false)           // crossfade mantiene 2 bitmaps vivos → ahorra 2-4 MB/imagen
            .respectCacheHeaders(false) // menos allocs por response
            .build()
        Coil.setImageLoader(loader)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return

        when (intent.action) {
            "atajo.nota" -> {
                intent.action = Intent.ACTION_MAIN
                viewModel.openNotes()
            }
            "atajo.quiz" -> {
                intent.action = Intent.ACTION_MAIN
                runCatching { getSystemService(ShortcutManager::class.java)?.reportShortcutUsed("quiz") }
                viewModel.selectTab(MainTab.TOOLS)
            }
            "atajo.nuevo" -> {
                intent.action = Intent.ACTION_MAIN
                runCatching { getSystemService(ShortcutManager::class.java)?.reportShortcutUsed("nuevo") }
                viewModel.uiState.value.contacts.firstOrNull { !it.isGroup }?.let { viewModel.openChat(it) }
            }
            "atajo.estudio" -> {
                intent.action = Intent.ACTION_MAIN
                viewModel.openImageStudio()
            }
            "atajo.archivos" -> {
                intent.action = Intent.ACTION_MAIN
                viewModel.openFileManager()
            }
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val rawUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                // Block confused-deputy attempts bouncing our own FileProvider URIs back via ACTION_SEND.
                val uri = rawUri?.takeIf {
                    it.scheme.equals("content", ignoreCase = true) &&
                        !AppSecurityGuard.isOwnFileProviderUri(this, it)
                }
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.take(100_000)
                when {
                    uri != null && intent.type?.startsWith("image/") == true -> viewModel.scanImageForText(uri)
                    uri != null -> viewModel.importDocumentUri(uri)
                    !text.isNullOrBlank() -> viewModel.handleIncomingSharedText(text)
                }
            }
        }
    }

    private fun registerDynamicShortcuts() {
    val sp = getSharedPreferences("chatlocal_boot", MODE_PRIVATE)
    if (sp.getBoolean("shortcuts_registered", false)) return
    runCatching {
        val sm = getSystemService(ShortcutManager::class.java) ?: return@runCatching
        fun buildShortcut(id: String, label: String) = ShortcutInfo.Builder(this, id)
            .setShortLabel(label)
            .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
            .setIntent(Intent(this, MainActivity::class.java).setAction("atajo.$id"))
            .build()
        sm.dynamicShortcuts = listOf(
            buildShortcut("nuevo", "Nuevo mensaje"),
            buildShortcut("quiz", "Cuestionario"),
        )
        sp.edit { putBoolean("shortcuts_registered", true) }
    }
}

    private fun postCompletionNotification(contactName: String, success: Boolean, stopped: Boolean) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel("r", "Respuestas", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val openPending = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(this, "r")
        val msg = when {
            !success -> "Hubo un error"
            stopped -> "Respuesta detenida"
            else -> "Respuesta lista"
        }
        manager.notify(
            1,
            builder.setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(contactName)
                .setContentText(msg)
                .setContentIntent(openPending)
                .setAutoCancel(true)
                .build(),
        )
    }
}

