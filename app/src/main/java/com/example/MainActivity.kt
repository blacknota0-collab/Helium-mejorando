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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.ComponentCallbacks2
import androidx.core.content.FileProvider
import androidx.core.content.edit
import coil.Coil
import coil.ImageLoader
import coil.memory.MemoryCache
import com.example.data.model.Agent
import com.example.data.model.ContactItem
import com.example.data.model.ModelSlot
import com.example.ui.screens.AgentEditorDialog
import com.example.ui.screens.AgentGeneratorDialog
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ContactOptionsDialog
import com.example.ui.screens.ContactsListScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MarkdownImportDialog
import com.example.ui.screens.NewGroupDialog
import com.example.ui.screens.PdfImportModeDialog
import com.example.ui.screens.PhotoQuestionDialog
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ReminderDialog
import com.example.ui.screens.ToolOverlayHost
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.ChatLocalTheme
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainTab
import com.example.ui.viewmodel.UiEvent
import com.example.ui.viewmodel.createGroup
import com.example.ui.viewmodel.deleteAgentOrGroup
import com.example.ui.viewmodel.deleteCustomCatalogAgent
import com.example.ui.viewmodel.duplicateAgent
import com.example.ui.viewmodel.duplicateCustomCatalogAgent
import com.example.ui.viewmodel.exportBackupZip
import com.example.ui.viewmodel.exportCustomCatalogAgentsJson
import com.example.ui.viewmodel.importCustomCatalogAgentsJson
import com.example.ui.viewmodel.restoreBackup
import com.example.ui.viewmodel.saveAgent
import com.example.ui.viewmodel.saveGeneratedAgentToCatalog
import com.example.ui.viewmodel.saveGeneratedAgents
import com.example.ui.viewmodel.setBackupFolder
import com.example.ui.viewmodel.togglePinned
import com.example.ui.viewmodel.updateCustomCatalogAgent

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
        val safeNetworkClient = okhttp3.OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(false)
            .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .dns(
                object : okhttp3.Dns {
                    override fun lookup(hostname: String): List<java.net.InetAddress> {
                        val addresses = java.net.InetAddress.getAllByName(hostname)
                        if (com.example.data.video.VideoSecurityPolicy.isPrivateOrLocalHost(hostname) ||
                            addresses.isEmpty() ||
                            addresses.any { com.example.data.video.VideoSecurityPolicy.isRestrictedInetAddress(it) }
                        ) {
                            throw java.net.UnknownHostException("Host bloqueado por seguridad: $hostname")
                        }
                        return addresses.toList()
                    }
                },
            )
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                if (!com.example.data.video.VideoSecurityPolicy.isSafeHttpsUrl(req.url.toString())) {
                    throw java.io.IOException("Carga de imagen bloqueada: solo se permite HTTPS público en puertos seguros.")
                }
                chain.proceed(req)
            }
            .build()

        val loader = ImageLoader.Builder(this)
            .okHttpClient(safeNetworkClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.08) // 8% (era 10%) — reserva más RAM para KV-cache del LLM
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
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val rawUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                val uri = rawUri?.takeIf { it.scheme.equals("content", ignoreCase = true) }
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

private data class NavDest(
    val tab: MainTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val mainDestinations = listOf(
    NavDest(MainTab.CHATS, "Chats", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    NavDest(MainTab.GROUPS, "Grupos", Icons.Rounded.Groups, Icons.Outlined.Groups),
    NavDest(MainTab.TOOLS, "Herramientas", Icons.Rounded.Build, Icons.Outlined.Build),
    NavDest(MainTab.LIBRARY, "Biblioteca", Icons.Rounded.FolderCopy, Icons.Outlined.FolderCopy),
    NavDest(MainTab.PROFILE, "Tú", Icons.Rounded.Person, Icons.Outlined.PersonOutline),
)

@Composable
private fun ChatLocalRootApp(
    state: com.example.ui.viewmodel.MainUiState,
    viewModel: ChatLocalViewModel,
    onPickModel: (ModelSlot) -> Unit,
    onPickDocument: () -> Unit,
    onPickMarkdown: () -> Unit,
    onPickPhoto: () -> Unit,
    onTakePhoto: () -> Unit,
    onScanCamera: () -> Unit,
    onScanGallery: () -> Unit,
    onPickBackupFolder: () -> Unit,
    onExportBackupZip: () -> Unit,
    onPickRestoreZip: () -> Unit,
    onExportTxt: (String) -> Unit,
    onExportPdf: (String) -> Unit,
    onExportMd: (String) -> Unit,
    onRequestVoice: () -> Unit,
    onPickImageModelZip: () -> Unit,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current

    var showAgentEditor by remember { mutableStateOf<Pair<Boolean, Agent?>>(false to null) }
    var showAgentGenerator by remember { mutableStateOf(false) }
    var showNewGroup by remember { mutableStateOf(false) }
    var showLibraryAddSheet by remember { mutableStateOf(false) }
    var showNewSkillDialog by remember { mutableStateOf(false) }
    var contactForOptions by remember { mutableStateOf<ContactItem?>(null) }
    var contactForTag by remember { mutableStateOf<ContactItem?>(null) }

    BackHandler(enabled = state.toolOverlay == null && state.openContact != null) {
        viewModel.closeChat()
    }
    BackHandler(enabled = state.toolOverlay == null && state.openContact == null && state.activeTab != MainTab.CHATS) {
        viewModel.selectTab(MainTab.CHATS)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val isWide = maxWidth >= 600.dp
        val useSplitPane = when (state.settings.splitPaneMode) {
            2 -> true
            1 -> isWide
            else -> false
        } && (state.activeTab == MainTab.CHATS || state.activeTab == MainTab.GROUPS) && state.openContact != null

        val showFullChat = state.openContact != null && !useSplitPane

        if (showFullChat) {
            ChatScreen(
                contact = state.openContact,
                state = state,
                viewModel = viewModel,
                showBackButton = true,
                onPickPhoto = onPickPhoto,
                onTakePhoto = onTakePhoto,
                onPickDocument = onPickDocument,
                onRequestVoice = onRequestVoice,
            )
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                floatingActionButton = {
                    val showFab = !useSplitPane && (
                        state.activeTab == MainTab.CHATS ||
                            state.activeTab == MainTab.GROUPS ||
                            state.activeTab == MainTab.LIBRARY
                        )
                    if (showFab) {
                        FloatingActionButton(
                            onClick = {
                                when (state.activeTab) {
                                    MainTab.CHATS -> showAgentEditor = true to null
                                    MainTab.GROUPS -> showNewGroup = true
                                    MainTab.LIBRARY -> showLibraryAddSheet = true
                                }
                            },
                            containerColor = extra.accent,
                            contentColor = extra.onAccent,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.testTag("main_fab"),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Crear nuevo")
                        }
                    }
                },
                bottomBar = {
                    if (!isWide) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                        ) {
                            mainDestinations.forEach { dest ->
                                val selected = state.activeTab == dest.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = {
                                        Icon(
                                            if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label,
                                        )
                                    },
                                    label = { Text(dest.label, maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = extra.accent,
                                        selectedTextColor = extra.accent,
                                        indicatorColor = extra.accentSoft,
                                    ),
                                    modifier = Modifier.testTag("nav_${dest.tab.name.lowercase()}"),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .statusBarsPadding(),
                ) {
                    if (isWide) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight(),
                        ) {
                            Spacer(Modifier.padding(top = 12.dp))
                            mainDestinations.forEach { dest ->
                                val selected = state.activeTab == dest.tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = { Icon(if (selected) dest.selectedIcon else dest.unselectedIcon, contentDescription = dest.label) },
                                    label = { Text(dest.label, maxLines = 1) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = extra.accent,
                                        selectedTextColor = extra.accent,
                                        indicatorColor = extra.accentSoft,
                                    ),
                                )
                            }
                        }
                    }

                    val activePaneWeight = if (useSplitPane) 0.38f else 1f
                    Box(modifier = Modifier.weight(activePaneWeight).fillMaxHeight()) {
                        AnimatedContent(
                            targetState = state.activeTab,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                            label = "main_tab_transition",
                        ) { tab ->
                            when (tab) {
                                MainTab.CHATS -> ContactsListScreen(
                                    state = state,
                                    isGroupTab = false,
                                    onSearchChange = { viewModel.updateHomeSearch(it) },
                                    onSelectTag = { viewModel.setTagFilter(it) },
                                    onOpenContact = { viewModel.openChat(it) },
                                    onLongPressContact = { contactForOptions = it },
                                    onOpenSearchResult = { res -> viewModel.openChat(res.contact, state.homeSearchQuery, 0) },
                                    onOpenTools = { viewModel.selectTab(MainTab.TOOLS) },
                                    onOpenFavorites = { viewModel.openFavorites() },
                                    onOpenArchived = { viewModel.openArchivedList(isGroup = false) },
                                    onOpenAgentGenerator = { showAgentGenerator = true },
                                )
                                MainTab.GROUPS -> ContactsListScreen(
                                    state = state,
                                    isGroupTab = true,
                                    onSearchChange = { viewModel.updateHomeSearch(it) },
                                    onSelectTag = { viewModel.setTagFilter(it) },
                                    onOpenContact = { viewModel.openChat(it) },
                                    onLongPressContact = { contactForOptions = it },
                                    onOpenSearchResult = { res -> viewModel.openChat(res.contact, state.homeSearchQuery, 0) },
                                    onOpenTools = { viewModel.selectTab(MainTab.TOOLS) },
                                    onOpenFavorites = { viewModel.openFavorites() },
                                    onOpenArchived = { viewModel.openArchivedList(isGroup = true) },
                                    onOpenAgentGenerator = { showAgentGenerator = true },
                                )
                                MainTab.TOOLS -> ToolsScreen(
                                    state = state,
                                    viewModel = viewModel,
                                    onScanOcrCamera = onScanCamera,
                                    onScanOcrGallery = onScanGallery,
                                    onOpenAgentGenerator = { showAgentGenerator = true },
                                )
                                MainTab.LIBRARY -> LibraryScreen(state = state, viewModel = viewModel)
                                MainTab.PROFILE -> ProfileScreen(
                                    state = state,
                                    viewModel = viewModel,
                                    onPickModel = onPickModel,
                                    onPickBackupFolder = onPickBackupFolder,
                                    onExportBackupZip = onExportBackupZip,
                                    onPickRestoreZip = onPickRestoreZip,
                                )
                            }
                        }
                    }

                    if (useSplitPane) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(extra.border),
                        )
                        Box(modifier = Modifier.weight(0.62f).fillMaxHeight()) {
                            ChatScreen(
                                contact = state.openContact,
                                state = state,
                                viewModel = viewModel,
                                showBackButton = false,
                                onPickPhoto = onPickPhoto,
                                onTakePhoto = onTakePhoto,
                                onPickDocument = onPickDocument,
                                onRequestVoice = onRequestVoice,
                            )
                        }
                    }
                }
            }
        }

        // Full-screen tool overlay host
        AnimatedVisibility(
            visible = state.toolOverlay != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            state.toolOverlay?.let { overlay ->
                ToolOverlayHost(
                    overlay = overlay,
                    state = state,
                    viewModel = viewModel,
                    onScanCamera = onScanCamera,
                    onScanGallery = onScanGallery,
                    onPickImageModelZip = onPickImageModelZip,
                )
            }
        }
    }

    // Dialogs & Sheets
    if (showAgentEditor.first) {
        AgentEditorDialog(
            initialAgent = showAgentEditor.second,
            onSave = { agent, isEdit -> viewModel.saveAgent(agent, isEdit) },
            onDismiss = { showAgentEditor = false to null },
        )
    }

    if (showAgentGenerator) {
        AgentGeneratorDialog(
            existingAgents = state.agents,
            customCatalogAgents = state.customCatalogAgents,
            onSaveSelected = { generated -> viewModel.saveGeneratedAgents(generated) },
            onSaveToCatalog = { agent, isFromRandom ->
                viewModel.saveGeneratedAgentToCatalog(agent, isFromRandom)
            },
            onUpdateCustomAgent = { updated -> viewModel.updateCustomCatalogAgent(updated) },
            onDuplicateCustomAgent = { id -> viewModel.duplicateCustomCatalogAgent(id) },
            onDeleteCustomAgent = { id -> viewModel.deleteCustomCatalogAgent(id) },
            onImportCustomJson = { json -> viewModel.importCustomCatalogAgentsJson(json) },
            onExportCustomJson = { viewModel.exportCustomCatalogAgentsJson() },
            onShowToast = { msg -> viewModel.emitToast(msg) },
            onDismiss = { showAgentGenerator = false },
        )
    }

    if (showNewGroup) {
        NewGroupDialog(
            agents = state.agents,
            onCreate = { name, members -> viewModel.createGroup(name, members) },
            onDismiss = { showNewGroup = false },
        )
    }

    contactForOptions?.let { contact ->
        ContactOptionsDialog(
            contact = contact,
            onTogglePin = { viewModel.togglePinned(contact) },
            onTag = { contactForTag = contact },
            onEditAgent = { showAgentEditor = true to contact.members.firstOrNull() },
            onDuplicateAgent = {
                contact.members.firstOrNull()?.let { viewModel.duplicateAgent(it) }
            },
            onClearMessages = { viewModel.clearChatMessages(contact) },
            onDelete = { viewModel.deleteAgentOrGroup(contact) },
            onDismiss = { contactForOptions = null },
        )
    }

    contactForTag?.let { contact ->
        var tag by remember(contact) { mutableStateOf(contact.tag) }
        AlertDialog(
            onDismissRequest = { contactForTag = null },
            title = { Text("Etiqueta para ${contact.name}") },
            text = {
                OutlinedTextField(
                    value = tag,
                    onValueChange = { tag = it },
                    placeholder = { Text("Trabajo, Estudio, Personal…") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setContactTag(contact, tag)
                    contactForTag = null
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.setContactTag(contact, "")
                    contactForTag = null
                }) { Text("Quitar") }
            },
        )
    }

    if (showLibraryAddSheet) {
        AlertDialog(
            onDismissRequest = { showLibraryAddSheet = false },
            title = { Text("Añadir a Biblioteca") },
            text = {
                Column {
                    ListItem(
                        headlineContent = { Text("Añadir documento") },
                        supportingContent = { Text("PDF, DOCX, TXT, MD, CSV o imagen con OCR") },
                        modifier = Modifier.clickable {
                            showLibraryAddSheet = false
                            onPickDocument()
                        },
                    )
                    ListItem(
                        headlineContent = { Text("Nueva skill compartida") },
                        supportingContent = { Text("Guía corta reutilizable por todos los agentes") },
                        modifier = Modifier.clickable {
                            showLibraryAddSheet = false
                            showNewSkillDialog = true
                        },
                    )
                    ListItem(
                        headlineContent = { Text("Importar archivo .md") },
                        supportingContent = { Text("Convertir en agente o skill") },
                        modifier = Modifier.clickable {
                            showLibraryAddSheet = false
                            onPickMarkdown()
                        },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showLibraryAddSheet = false }) { Text("Cerrar") } },
        )
    }

    if (showNewSkillDialog) {
        var name by remember { mutableStateOf("") }
        var guide by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewSkillDialog = false },
            title = { Text("Nueva skill") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Título") }, singleLine = true)
                    OutlinedTextField(value = guide, onValueChange = { guide = it }, label = { Text("Guía (máx. 600)") }, minLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveSkill(name, guide)
                    showNewSkillDialog = false
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { showNewSkillDialog = false }) { Text("Cancelar") } },
        )
    }

    state.pendingMarkdownImport?.let { md ->
        MarkdownImportDialog(
            md = md,
            onImportAsAgent = { viewModel.confirmMarkdownImport(asAgent = true) },
            onImportAsSkill = { viewModel.confirmMarkdownImport(asAgent = false) },
            onDismiss = { viewModel.dismissMarkdownImport() },
        )
    }

    state.pendingPdfImport?.let { pending ->
        PdfImportModeDialog(
            displayName = pending.displayName,
            sizeBytes = pending.sizeBytes,
            totalPages = pending.totalPages,
            onSelectMode = { mode, startPage, endPage ->
                viewModel.confirmPdfImport(mode, startPage, endPage)
            },
            onDismiss = { viewModel.cancelPdfImport() },
        )
    }

    state.pendingPhotoSend?.let { pending ->
        PhotoQuestionDialog(
            photoFile = pending.file,
            onSend = { q -> viewModel.confirmPhotoSend(q) },
            onCreateConceptMap = { viewModel.confirmPhotoSend("", forceConceptMap = true) },
            onDismiss = { viewModel.cancelPhotoSend() },
        )
    }

    state.pendingReminder?.let { (contact, initialText) ->
        ReminderDialog(
            contact = contact,
            initialText = initialText,
            onSendToChat = { text -> viewModel.sendMessage(contact, text) },
            onDismiss = { viewModel.clearReminder() },
        )
    }

    state.pendingExportContent?.let { pending ->
        val baseTitle = pending.baseName
        val isDocExport = pending.imageBaseDir == viewModel.repo.docsDir
        AlertDialog(
            onDismissRequest = { viewModel.clearPendingExport() },
            title = { Text(if (isDocExport) "Exportar documento" else "Exportar conversación") },
            text = {
                Column {
                    if (!isDocExport) {
                        ListItem(
                            headlineContent = { Text("Archivo de texto (.txt)") },
                            modifier = Modifier.clickable { onExportTxt(baseTitle) },
                        )
                        ListItem(
                            headlineContent = { Text("Markdown (.md)") },
                            supportingContent = { Text("Ideal para Obsidian, Notion o GitHub") },
                            modifier = Modifier.clickable { onExportMd(baseTitle) },
                        )
                    }
                    ListItem(
                        headlineContent = { Text("Documento PDF (.pdf)") },
                        supportingContent = if (isDocExport) {
                            { Text("Formato A4 con títulos y figuras WebP incrustadas") }
                        } else null,
                        modifier = Modifier.clickable { onExportPdf(baseTitle) },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.clearPendingExport() }) { Text("Cancelar") } },
        )
    }
}
