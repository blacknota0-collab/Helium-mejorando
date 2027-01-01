package com.example.ui.screens.teledrive

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.ai.cloud.AiFallbackRouter
import com.example.data.ai.cloud.CloudAiProvider
import com.example.data.ai.cloud.CloudChatMessage
import com.example.data.security.AppSecurityGuard
import com.example.data.security.NetworkShield
import com.example.data.teledrive.TdAuthState
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TdLibStatusSnapshot
import com.example.data.teledrive.TeleDriveDatabase
import com.example.data.teledrive.TeleDriveDrivePrefs
import com.example.data.teledrive.TeleDriveFileStager
import com.example.data.teledrive.TeleDriveFolderEntity
import com.example.data.teledrive.TeleDrivePaths
import com.example.data.teledrive.TeleDriveRateLimiter
import com.example.data.teledrive.TeleDriveSection
import com.example.data.teledrive.TeleDriveUploadJobEntity
import com.example.data.teledrive.TeleDriveUploadStatus
import com.example.data.teledrive.TeleDriveValidators
import com.example.data.teledrive.TeleDriveVault
import com.example.data.teledrive.TeleDriveVirtualFolderEntity
import com.example.data.util.BiometricAuthHelper
import com.example.service.TeleDriveUploadService
import com.example.ui.screens.video.encontrarActivity
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.runLocalAiForRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun TeleDriveView(
    hasLocalModel: Boolean,
    viewModel: ChatLocalViewModel,
    onBack: () -> Unit,
    onOpenFileManager: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val vault = remember(context) { TeleDriveVault(context.applicationContext) }
    val db = remember(context) { TeleDriveDatabase.getInstance(context.applicationContext) }
    val dao = remember(db) { db.teleDriveDao() }
    val router = remember { AiFallbackRouter.shared }

    var vaultState by remember { mutableStateOf(vault.loadSnapshot()) }
    var unlocked by remember { mutableStateOf(!vaultState.biometricLockEnabled) }
    var biometricError by remember { mutableStateOf<String?>(null) }

    var section by remember { mutableStateOf(TeleDriveSection.DRIVE) }
    var searchQuery by remember { mutableStateOf("") }
    var fabMenuOpen by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewChannelDialog by remember { mutableStateOf(false) }

    var isGridView by remember { mutableStateOf(TeleDriveDrivePrefs.isGridView(context)) }
    var starredIds by remember { mutableStateOf(TeleDriveDrivePrefs.loadStarredIds(context)) }
    var trashedIds by remember { mutableStateOf(TeleDriveDrivePrefs.loadTrashedIds(context)) }
    var movedPaths by remember { mutableStateOf(TeleDriveDrivePrefs.loadMovedPaths(context)) }

    var rateMetrics by remember { mutableStateOf(TeleDriveRateLimiter.shared.snapshot()) }
    var cooldowns by remember { mutableStateOf(router.cooldownSnapshot()) }
    var stagingStatus by remember { mutableStateOf<String?>(null) }
    var settingsFeedback by remember { mutableStateOf<String?>(null) }
    var testingProvider by remember { mutableStateOf<CloudAiProvider?>(null) }
    var testFeedback by remember { mutableStateOf<String?>(null) }
    var routerRunning by remember { mutableStateOf(false) }
    var routerAnswer by remember { mutableStateOf<String?>(null) }
    var routerEngineLabel by remember { mutableStateOf<String?>(null) }
    var routerAttempts by remember { mutableStateOf<List<String>>(emptyList()) }

    val jobs by dao.observeUploadJobs().collectAsState(initial = emptyList())
    val folders by dao.observeFolders().collectAsState(initial = emptyList())
    val cachedRecentFiles by dao.observeAllRecentCachedFiles(150).collectAsState(initial = emptyList())
    val tdManager = remember { TdLibClientManager.shared }
    val tdStatus by tdManager.status.collectAsState()
    val virtualFolders by remember(dao, tdStatus.selectedFolderChatId) {
        dao.observeVirtualFolders(tdStatus.selectedFolderChatId)
    }.collectAsState(initial = emptyList())
    var tdFeedback by remember { mutableStateOf<String?>(null) }
    var structureFeedback by remember { mutableStateOf<String?>(null) }
    var isProvisioning by remember { mutableStateOf(false) }
    val biometricAvailable = remember(context) { BiometricAuthHelper.canUseNativeBiometricPrompt(context) }

    val selectableChannels = remember(folders) {
        folders.filter { it.chatId != TdLibClientManager.TELEGRAM_SERVICE_CHAT_ID }
            .sortedWith(
                compareByDescending<TeleDriveFolderEntity> { it.title == "Mensajes guardados" }
                    .thenBy { it.title.lowercase(Locale.ROOT) },
            )
    }
    val activeJobs = remember(jobs) {
        jobs.filter {
            it.status == TeleDriveUploadStatus.PENDING.name || it.status == TeleDriveUploadStatus.UPLOADING.name
        }
    }

    BackHandler {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            searchQuery.isNotEmpty() -> searchQuery = ""
            section != TeleDriveSection.DRIVE -> section = TeleDriveSection.DRIVE
            else -> onBack()
        }
    }

    DisposableEffect(vaultState.screenShieldEnabled) {
        val window = context.encontrarActivity()?.window
        AppSecurityGuard.applyScreenShield(window, vaultState.screenShieldEnabled)
        onDispose { AppSecurityGuard.applyScreenShield(window, false) }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            vault.ensureTdLibDbKeyExists()
            TeleDriveFileStager.cleanupOrphanStagingFiles(context.applicationContext)
        }
        vaultState = vault.loadSnapshot()
        if (vaultState.biometricLockEnabled && biometricAvailable) {
            val activity = context.encontrarActivity()
            if (activity != null) {
                BiometricAuthHelper.promptUnlock(
                    activity = activity,
                    title = "Desbloquear TeleDrive",
                    subtitle = "Protege tus credenciales de Telegram y claves IA",
                    onSuccess = { unlocked = true },
                    onError = { msg -> biometricError = msg.ifBlank { "Autenticación cancelada." } },
                )
            }
        } else {
            unlocked = true
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            stagingStatus = "Copiando por bloques de 8 KB y calculando SHA-256…"
            val res = TeleDriveFileStager.stageUri(context.applicationContext, uri)
            res.onSuccess { staged ->
                val dup = withContext(Dispatchers.IO) { dao.findExistingBySha256(staged.sha256) }
                if (dup != null) {
                    TeleDriveFileStager.deleteStagedFileSafely(context.applicationContext, staged.file.absolutePath)
                    stagingStatus = "Duplicado detectado (${staged.displayName}): ya está en cola o subido."
                } else {
                    withContext(Dispatchers.IO) {
                        dao.insertUploadJob(
                            TeleDriveUploadJobEntity(
                                targetChatId = tdStatus.selectedFolderChatId,
                                targetFolderPath = TeleDrivePaths.normalizePath(tdStatus.selectedVirtualFolderPath),
                                displayName = staged.displayName,
                                localStagingPath = staged.file.absolutePath,
                                mimeType = staged.mimeType,
                                sizeBytes = staged.sizeBytes,
                                sha256 = staged.sha256,
                                isDangerousExtension = staged.isDangerousExtension,
                                status = TeleDriveUploadStatus.PENDING.name,
                            ),
                        )
                    }
                    stagingStatus = "Listo en cola FIFO: ${staged.displayName} (${TeleDriveValidators.formatBytes(staged.sizeBytes)})"
                    section = TeleDriveSection.TRANSFERS
                }
            }.onFailure { err ->
                stagingStatus = NetworkShield.scrubSensitiveTokens(err.message ?: "Error al preparar el archivo.")
            }
        }
    }

    val createVirtualFolderFn: (String) -> Unit = { rawName ->
        val chatId = tdStatus.selectedFolderChatId
        if (chatId != 0L) {
            scope.launch {
                val cleanName = TeleDrivePaths.sanitizeSegment(rawName)
                val parentPath = TeleDrivePaths.normalizePath(tdStatus.selectedVirtualFolderPath)
                val fullPath = TeleDrivePaths.joinPath(parentPath, cleanName)
                if (cleanName.isNotEmpty() && fullPath.isNotEmpty()) {
                    val msg = withContext(Dispatchers.IO) {
                        val parentId = if (parentPath.isEmpty()) 0L else dao.findVirtualFolder(chatId, parentPath)?.id ?: 0L
                        val inserted = dao.insertVirtualFolder(
                            TeleDriveVirtualFolderEntity(chatId = chatId, parentId = parentId, name = cleanName, fullPath = fullPath),
                        )
                        if (inserted > 0L) "Carpeta creada: $fullPath" else "Ya existía: $fullPath"
                    }
                    tdManager.selectVirtualFolderPath(fullPath)
                    structureFeedback = msg
                }
            }
        } else {
            structureFeedback = "Conecta Telegram y selecciona un canal primero."
        }
    }

    if (!unlocked) {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                Text("Bóveda bloqueada", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (!biometricError.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(biometricError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        val activity = context.encontrarActivity() ?: return@Button
                        BiometricAuthHelper.promptUnlock(
                            activity = activity,
                            title = "Desbloquear TeleDrive",
                            subtitle = "Confirma tu identidad para acceder",
                            onSuccess = { unlocked = true },
                            onError = { msg -> biometricError = msg },
                        )
                    },
                    modifier = Modifier.testTag("teledrive_unlock_button"),
                ) { Text("Desbloquear con huella o PIN") }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onBack) { Text("Volver") }
            }
        }
        return
    }

    val isDriveView = section in setOf(TeleDriveSection.DRIVE, TeleDriveSection.RECENT, TeleDriveSection.STARRED, TeleDriveSection.TRASH)

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            TeleDriveWorkspaceDrawerContent(
                activeSection = section,
                authState = tdStatus.authState,
                selectedChatId = tdStatus.selectedFolderChatId,
                channels = selectableChannels,
                cloudCount = cachedRecentFiles.size,
                starredCount = starredIds.size,
                trashCount = trashedIds.size,
                activeTransfersCount = activeJobs.size,
                onSelectSection = { next ->
                    section = next
                    rateMetrics = TeleDriveRateLimiter.shared.snapshot()
                    cooldowns = router.cooldownSnapshot()
                    scope.launch { drawerState.close() }
                },
                onSelectChannel = { folder ->
                    tdManager.selectFolder(folder.chatId, folder.title, "")
                    section = TeleDriveSection.DRIVE
                    scope.launch { drawerState.close() }
                },
                onQuickUpload = {
                    scope.launch { drawerState.close() }
                    filePicker.launch(arrayOf("*/*"))
                },
                onNewChannel = {
                    scope.launch { drawerState.close() }
                    showNewChannelDialog = true
                },
                onOpenLocalFileManager = {
                    scope.launch { drawerState.close() }
                    onOpenFileManager()
                },
            )
        },
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.navigationBars,
            topBar = {
                // Google Drive / senapati484/teledrive rounded search pill header
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("teledrive_menu_button"),
                            ) {
                                Icon(Icons.Outlined.Menu, contentDescription = "Abrir menú de TeleDrive")
                            }
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = if (isDriveView) "Buscar en TeleDrive (.jpg, .zip…)" else section.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = {
                                        searchQuery = it.take(64)
                                        if (!isDriveView && it.isNotEmpty()) section = TeleDriveSection.RECENT
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth().testTag("teledrive_search_pill"),
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda")
                                }
                            } else {
                                IconButton(onClick = onBack, modifier = Modifier.testTag("teledrive_back_button")) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Salir de TeleDrive")
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                Column {
                    // Sticky live Transfer mini-bar whenever uploads are active
                    if (activeJobs.isNotEmpty() && section != TeleDriveSection.TRANSFERS) {
                        val first = activeJobs.first()
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { section = TeleDriveSection.TRANSFERS },
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Outlined.CloudUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${activeJobs.size} en cola · ${first.displayName}" +
                                            if (first.status == TeleDriveUploadStatus.UPLOADING.name) " (${first.progressPercent}%)" else "",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text("Ver", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                }
                                if (first.status == TeleDriveUploadStatus.UPLOADING.name) {
                                    LinearProgressIndicator(progress = { first.progressPercent / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
                                }
                            }
                        }
                    }

                    NavigationBar {
                        NavigationBarItem(
                            selected = section == TeleDriveSection.DRIVE,
                            onClick = { section = TeleDriveSection.DRIVE },
                            icon = { Icon(if (section == TeleDriveSection.DRIVE) Icons.Filled.CloudQueue else Icons.Outlined.CloudQueue, contentDescription = null) },
                            label = { Text("Unidad", maxLines = 1) },
                            modifier = Modifier.testTag("td_nav_drive"),
                        )
                        NavigationBarItem(
                            selected = section == TeleDriveSection.RECENT,
                            onClick = { section = TeleDriveSection.RECENT },
                            icon = { Icon(if (section == TeleDriveSection.RECENT) Icons.Filled.History else Icons.Outlined.History, contentDescription = null) },
                            label = { Text("Recientes", maxLines = 1) },
                            modifier = Modifier.testTag("td_nav_recent"),
                        )
                        NavigationBarItem(
                            selected = section == TeleDriveSection.STARRED,
                            onClick = { section = TeleDriveSection.STARRED },
                            icon = { Icon(if (section == TeleDriveSection.STARRED) Icons.Filled.Star else Icons.Outlined.StarOutline, contentDescription = null) },
                            label = { Text("Favoritos", maxLines = 1) },
                            modifier = Modifier.testTag("td_nav_starred"),
                        )
                        NavigationBarItem(
                            selected = section == TeleDriveSection.TRANSFERS,
                            onClick = {
                                section = TeleDriveSection.TRANSFERS
                                rateMetrics = TeleDriveRateLimiter.shared.snapshot()
                            },
                            icon = {
                                BadgedBox(badge = { if (activeJobs.isNotEmpty()) Badge { Text(activeJobs.size.toString()) } }) {
                                    Icon(if (section == TeleDriveSection.TRANSFERS) Icons.Filled.SwapVert else Icons.Outlined.SwapVert, contentDescription = null)
                                }
                            },
                            label = { Text("Cola", maxLines = 1) },
                            modifier = Modifier.testTag("td_nav_transfers"),
                        )
                        NavigationBarItem(
                            selected = section == TeleDriveSection.SETTINGS,
                            onClick = { section = TeleDriveSection.SETTINGS },
                            icon = { Icon(if (section == TeleDriveSection.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings, contentDescription = null) },
                            label = { Text("Ajustes", maxLines = 1) },
                            modifier = Modifier.testTag("td_nav_settings"),
                        )
                    }
                }
            },
            floatingActionButton = {
                if (isDriveView) {
                    Box {
                        FloatingActionButton(
                            onClick = { fabMenuOpen = true },
                            modifier = Modifier.testTag("teledrive_fab_new"),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Nuevo en TeleDrive")
                        }
                        DropdownMenu(expanded = fabMenuOpen, onDismissRequest = { fabMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Subir archivo") },
                                leadingIcon = { Icon(Icons.Outlined.CloudUpload, contentDescription = null) },
                                onClick = { fabMenuOpen = false; filePicker.launch(arrayOf("*/*")) },
                            )
                            DropdownMenuItem(
                                text = { Text("Nueva carpeta") },
                                leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
                                onClick = { fabMenuOpen = false; showNewFolderDialog = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Nuevo canal privado") },
                                leadingIcon = { Icon(Icons.Outlined.Tag, contentDescription = null) },
                                onClick = { fabMenuOpen = false; showNewChannelDialog = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Gestor de archivos local") },
                                leadingIcon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null) },
                                onClick = { fabMenuOpen = false; onOpenFileManager() },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (section) {
                    TeleDriveSection.DRIVE,
                    TeleDriveSection.RECENT,
                    TeleDriveSection.STARRED,
                    TeleDriveSection.TRASH,
                    -> TeleDriveDriveView(
                        section = section,
                        searchQuery = searchQuery,
                        tdStatus = tdStatus,
                        folders = folders,
                        virtualFolders = virtualFolders,
                        cachedRecentFiles = cachedRecentFiles,
                        starredIds = starredIds,
                        trashedIds = trashedIds,
                        movedPaths = movedPaths,
                        isGridView = isGridView,
                        onToggleGrid = {
                            isGridView = !isGridView
                            TeleDriveDrivePrefs.setGridView(context, isGridView)
                        },
                        onToggleStar = { id -> starredIds = TeleDriveDrivePrefs.toggleStar(context, id) },
                        onMoveToTrash = { id -> trashedIds = TeleDriveDrivePrefs.moveToTrash(context, id) },
                        onRestoreFromTrash = { id -> trashedIds = TeleDriveDrivePrefs.restoreFromTrash(context, id) },
                        onEmptyTrash = { trashedIds = TeleDriveDrivePrefs.emptyTrash(context) },
                        onMoveToFolder = { id, path -> movedPaths = TeleDriveDrivePrefs.setMovedPath(context, id, path) },
                        onSelectFolder = { folder -> tdManager.selectFolder(folder.chatId, folder.title, "") },
                        onGoToConnect = { section = TeleDriveSection.TRANSFERS },
                        onCreateVirtualFolder = createVirtualFolderFn,
                    )

                    TeleDriveSection.TRANSFERS -> TeleDriveCloudQueueTab(
                        tdStatus = tdStatus,
                        folders = folders,
                        virtualFolders = virtualFolders,
                        isProvisioning = isProvisioning,
                        structureFeedback = structureFeedback,
                        hasCredentials = vaultState.hasTelegramApiId && vaultState.hasTelegramApiHash,
                        dbKeyFingerprint = vaultState.tdLibDbKeyFingerprint,
                        tdFeedback = tdFeedback,
                        rateAllowed = rateMetrics.allowedRequests,
                        rateThrottled = rateMetrics.throttledRequests,
                        floodHits = rateMetrics.floodWaitHits,
                        globalPauseSec = rateMetrics.globalPauseRemainingSec,
                        stagingStatus = stagingStatus,
                        jobs = jobs,
                        onStartTdLib = {
                            tdFeedback = null
                            tdManager.startIfReady(context.applicationContext).onFailure {
                                tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty())
                            }
                        },
                        onSubmitPhone = { phone -> scope.launch { tdManager.submitPhoneNumber(phone).onFailure { tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) } } },
                        onSubmitCode = { code -> scope.launch { tdManager.submitAuthCode(code).onFailure { tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) } } },
                        onSubmitPassword = { pw -> scope.launch { tdManager.submitTwoFactorPassword(pw).onFailure { tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) } } },
                        onRefreshFolders = {
                            scope.launch {
                                tdFeedback = "Cargando canales…"
                                tdManager.loadChatsAndCacheFolders(context.applicationContext)
                                    .onSuccess { tdFeedback = "${it.size} chats/canales sincronizados." }
                                    .onFailure { tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) }
                                rateMetrics = TeleDriveRateLimiter.shared.snapshot()
                            }
                        },
                        onSelectFolder = { folder ->
                            tdManager.selectFolder(folder.chatId, folder.title, "")
                            tdFeedback = "Carpeta destino: ${folder.title}"
                        },
                        onSelectVirtualPath = { path ->
                            tdManager.selectVirtualFolderPath(path)
                            structureFeedback = if (path.isBlank()) "Destino: raíz de ${tdStatus.selectedFolderTitle}" else "Destino: ${tdStatus.selectedFolderTitle} / $path"
                        },
                        onCreateChannel = { rawName ->
                            scope.launch {
                                isProvisioning = true
                                structureFeedback = "Creando canal privado «$rawName»…"
                                tdManager.createPrivateChannel(context.applicationContext, rawName)
                                    .onSuccess { structureFeedback = "Canal privado creado: ${it.title}" }
                                    .onFailure { structureFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) }
                                isProvisioning = false
                            }
                        },
                        onCreateVirtualFolder = createVirtualFolderFn,
                        onDeleteVirtualFolder = { folder ->
                            scope.launch {
                                withContext(Dispatchers.IO) { dao.deleteVirtualFolderSubtree(folder.chatId, folder.fullPath) }
                                structureFeedback = "Carpeta eliminada de la vista local: ${folder.fullPath}"
                            }
                        },
                        onCreateStarterStructure = {
                            scope.launch {
                                isProvisioning = true
                                structureFeedback = "Preparando estructura base segura…"
                                tdManager.createStarterStructure(context.applicationContext, folders) { structureFeedback = it }
                                    .onSuccess { structureFeedback = it }
                                    .onFailure { structureFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) }
                                isProvisioning = false
                            }
                        },
                        onStartUploadQueue = {
                            val intent = Intent(context, TeleDriveUploadService::class.java).apply {
                                putExtra(TeleDriveUploadService.EXTRA_TARGET_CHAT_ID, tdStatus.selectedFolderChatId)
                                putExtra(TeleDriveUploadService.EXTRA_TARGET_FOLDER_PATH, tdStatus.selectedVirtualFolderPath)
                            }
                            runCatching {
                                ContextCompat.startForegroundService(context, intent)
                                tdFeedback = "Subida en segundo plano iniciada con límites anti-baneo."
                            }.onFailure { tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) }
                        },
                        onLogOut = { scope.launch { tdManager.logOut().onFailure { tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) } } },
                        onStageFile = { filePicker.launch(arrayOf("*/*")) },
                        onCleanupStaging = {
                            scope.launch {
                                val removed = withContext(Dispatchers.IO) { TeleDriveFileStager.cleanupOrphanStagingFiles(context.applicationContext, maxAgeMs = 0L) }
                                stagingStatus = "Caché temporal limpiado ($removed archivos)."
                            }
                        },
                        onRetryJob = { job ->
                            scope.launch {
                                withContext(Dispatchers.IO) { dao.updateJobStatus(job.id, TeleDriveUploadStatus.PENDING.name, 0, "") }
                                tdFeedback = "Reintentando ${job.displayName} en cola FIFO."
                            }
                        },
                        onDeleteJob = { job ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    TeleDriveFileStager.deleteStagedFileSafely(context.applicationContext, job.localStagingPath)
                                    dao.deleteUploadJob(job.id)
                                }
                            }
                        },
                    )

                    TeleDriveSection.AI -> TeleDriveCloudAiTab(
                        vault = vaultState,
                        cooldowns = cooldowns,
                        testingProvider = testingProvider,
                        testFeedback = testFeedback,
                        routerRunning = routerRunning,
                        routerAnswer = routerAnswer,
                        routerEngineLabel = routerEngineLabel,
                        routerAttempts = routerAttempts,
                        hasLocalModel = hasLocalModel,
                        onSaveKey = { provider, rawKey, model ->
                            runCatching {
                                if (rawKey.isNotBlank()) vault.saveProviderKey(provider, rawKey)
                                vault.setProviderModel(provider, model)
                            }.onSuccess {
                                vaultState = vault.loadSnapshot()
                                testFeedback = "${provider.displayName} guardado cifrado en Keystore."
                            }.onFailure { testFeedback = NetworkShield.scrubSensitiveTokens(it.message ?: "No se pudo guardar.") }
                        },
                        onRemoveKey = { provider ->
                            vault.removeProviderKey(provider)
                            router.clearCooldown(provider)
                            vaultState = vault.loadSnapshot()
                            cooldowns = router.cooldownSnapshot()
                            testFeedback = "Clave de ${provider.displayName} eliminada."
                        },
                        onToggleEnabled = { provider, enabled ->
                            vault.setProviderEnabled(provider, enabled)
                            vaultState = vault.loadSnapshot()
                        },
                        onPingProvider = { provider ->
                            val key = vault.getProviderKey(provider) ?: return@TeleDriveCloudAiTab
                            val model = vaultState.providerModels[provider] ?: provider.defaultModel
                            testingProvider = provider
                            testFeedback = null
                            scope.launch {
                                val res = router.testProvider(provider, key, model)
                                testingProvider = null
                                cooldowns = router.cooldownSnapshot()
                                testFeedback = res.fold(
                                    onSuccess = { "${provider.displayName} OK ($model): $it" },
                                    onFailure = { "${provider.displayName}: ${NetworkShield.scrubSensitiveTokens(it.message.orEmpty())}" },
                                )
                            }
                        },
                        onClearCooldown = { provider ->
                            router.clearCooldown(provider)
                            cooldowns = router.cooldownSnapshot()
                        },
                        onRunFallbackPrompt = { prompt ->
                            routerRunning = true
                            routerAnswer = null
                            routerEngineLabel = null
                            routerAttempts = emptyList()
                            scope.launch {
                                val res = router.completeWithFallback(
                                    providerOrder = vaultState.providerOrder,
                                    keyLookup = { p -> vault.getProviderKey(p) },
                                    enabledLookup = { p -> vaultState.providerEnabled[p] ?: true },
                                    modelLookup = { p -> vaultState.providerModels[p] ?: p.defaultModel },
                                    systemPrompt = "Responde de forma clara, breve y en español.",
                                    messages = listOf(CloudChatMessage(role = "user", content = prompt)),
                                    localFallback = if (hasLocalModel) { { sys, usr -> viewModel.runLocalAiForRouter(sys, usr) } } else null,
                                )
                                routerRunning = false
                                cooldowns = router.cooldownSnapshot()
                                res.onSuccess { out ->
                                    routerAnswer = out.text
                                    routerEngineLabel = out.engineLabel
                                    routerAttempts = out.attemptsSummary
                                }.onFailure { testFeedback = NetworkShield.scrubSensitiveTokens(it.message ?: "Sin respuesta.") }
                            }
                        },
                    )

                    TeleDriveSection.SETTINGS -> TeleDriveSettingsTab(
                        vault = vaultState,
                        biometricAvailable = biometricAvailable,
                        feedback = settingsFeedback,
                        onSaveTelegramCredentials = { apiId, apiHash ->
                            runCatching { vault.saveTelegramCredentials(apiId, apiHash) }
                                .onSuccess {
                                    vaultState = vault.loadSnapshot()
                                    settingsFeedback = "Credenciales guardadas cifradas en Keystore."
                                }
                                .onFailure { settingsFeedback = NetworkShield.scrubSensitiveTokens(it.message ?: "Error al guardar.") }
                        },
                        onToggleBiometric = { enabled ->
                            vault.setBiometricLockEnabled(enabled)
                            vaultState = vault.loadSnapshot()
                            settingsFeedback = if (enabled) "Bloqueo biométrico activado." else "Bloqueo biométrico desactivado."
                        },
                        onToggleScreenShield = { enabled ->
                            vault.setScreenShieldEnabled(enabled)
                            vaultState = vault.loadSnapshot()
                            settingsFeedback = if (enabled) "Blindaje anti-capturas activado." else "Blindaje anti-capturas desactivado."
                        },
                        onRotateDbKey = {
                            vault.rotateTdLibDbKey()
                            vaultState = vault.loadSnapshot()
                            settingsFeedback = "Nueva clave aleatoria de 32 bytes generada para TDLib."
                        },
                        onClearAllSecrets = {
                            vault.clearAllSecrets()
                            vault.ensureTdLibDbKeyExists()
                            vaultState = vault.loadSnapshot()
                            settingsFeedback = "Bóveda vaciada y reiniciada con nueva clave local."
                        },
                    )
                }
                Spacer(Modifier.height(72.dp))
            }
        }
    }

    if (showNewFolderDialog) {
        SimpleNameInputDialog(
            title = "Nueva carpeta en TeleDrive",
            label = "Nombre de carpeta",
            onDismiss = { showNewFolderDialog = false },
            onConfirm = { name -> showNewFolderDialog = false; createVirtualFolderFn(name) },
        )
    }

    if (showNewChannelDialog) {
        SimpleNameInputDialog(
            title = "Crear canal privado",
            label = "Nombre del canal (ej. Backups)",
            onDismiss = { showNewChannelDialog = false },
            onConfirm = { name ->
                showNewChannelDialog = false
                scope.launch {
                    isProvisioning = true
                    tdManager.createPrivateChannel(context.applicationContext, name)
                        .onSuccess { structureFeedback = "Canal creado: ${it.title}"; section = TeleDriveSection.DRIVE }
                        .onFailure { structureFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) }
                    isProvisioning = false
                }
            },
        )
    }
}

@Composable
private fun SimpleNameInputDialog(
    title: String,
    label: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(40) },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(enabled = text.trim().isNotEmpty(), onClick = { onConfirm(text.trim()) }) { Text("Crear") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun TeleDriveCloudQueueTab(
    tdStatus: TdLibStatusSnapshot,
    folders: List<TeleDriveFolderEntity>,
    virtualFolders: List<TeleDriveVirtualFolderEntity>,
    isProvisioning: Boolean,
    structureFeedback: String?,
    hasCredentials: Boolean,
    dbKeyFingerprint: String,
    tdFeedback: String?,
    rateAllowed: Int,
    rateThrottled: Int,
    floodHits: Int,
    globalPauseSec: Long,
    stagingStatus: String?,
    jobs: List<TeleDriveUploadJobEntity>,
    onStartTdLib: () -> Unit,
    onSubmitPhone: (String) -> Unit,
    onSubmitCode: (String) -> Unit,
    onSubmitPassword: (String) -> Unit,
    onRefreshFolders: () -> Unit,
    onSelectFolder: (TeleDriveFolderEntity) -> Unit,
    onSelectVirtualPath: (String) -> Unit,
    onCreateChannel: (String) -> Unit,
    onCreateVirtualFolder: (String) -> Unit,
    onDeleteVirtualFolder: (TeleDriveVirtualFolderEntity) -> Unit,
    onCreateStarterStructure: () -> Unit,
    onStartUploadQueue: () -> Unit,
    onLogOut: () -> Unit,
    onStageFile: () -> Unit,
    onCleanupStaging: () -> Unit,
    onRetryJob: (TeleDriveUploadJobEntity) -> Unit,
    onDeleteJob: (TeleDriveUploadJobEntity) -> Unit,
) {
    val extra = LocalChatColors.current

    TeleDriveAuthCard(
        tdStatus = tdStatus,
        folders = folders,
        hasCredentials = hasCredentials,
        dbKeyFingerprint = dbKeyFingerprint,
        actionFeedback = tdFeedback,
        onStartTdLib = onStartTdLib,
        onSubmitPhone = onSubmitPhone,
        onSubmitCode = onSubmitCode,
        onSubmitPassword = onSubmitPassword,
        onRefreshFolders = onRefreshFolders,
        onSelectFolder = onSelectFolder,
        onStartUploadQueue = onStartUploadQueue,
        onLogOut = onLogOut,
    )

    if (tdStatus.authState == TdAuthState.READY) {
        TeleDriveStructureSection(
            tdStatus = tdStatus,
            virtualFolders = virtualFolders,
            isProvisioning = isProvisioning,
            structureFeedback = structureFeedback,
            onSelectVirtualPath = onSelectVirtualPath,
            onCreateChannel = onCreateChannel,
            onCreateVirtualFolder = onCreateVirtualFolder,
            onDeleteVirtualFolder = onDeleteVirtualFolder,
            onCreateStarterStructure = onCreateStarterStructure,
        )
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extra.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Monitor anti-FLOOD_WAIT", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Permitidas: $rateAllowed · Espaciadas/frenadas: $rateThrottled · FLOOD_WAIT: $floodHits" +
                    if (globalPauseSec > 0L) " · Pausa global: ${globalPauseSec}s" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (globalPauseSec > 0L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Button(onClick = onStageFile, modifier = Modifier.weight(1f).testTag("teledrive_stage_file_button")) {
            Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Preparar archivo")
        }
        OutlinedButton(onClick = onCleanupStaging, modifier = Modifier.testTag("teledrive_clean_cache_button")) {
            Icon(Icons.Outlined.CleaningServices, contentDescription = "Limpiar temporales", modifier = Modifier.size(18.dp))
        }
    }

    if (!stagingStatus.isNullOrBlank()) {
        Text(stagingStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }

    Text("Cola FIFO segura (${jobs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    if (jobs.isEmpty()) {
        Text(
            "Todavía no hay archivos preparados. Al elegir uno, se copia por bloques de 8 KB sin llenar la RAM y se calcula su huella SHA-256 para evitar duplicados.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        jobs.forEach { job ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extra.border),
                modifier = Modifier.fillMaxWidth().testTag("teledrive_job_${job.id}"),
            ) {
                Column {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (job.isDangerousExtension) {
                                    Icon(Icons.Outlined.WarningAmber, contentDescription = "Archivo de riesgo", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(job.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            val pctText = if (job.status == TeleDriveUploadStatus.UPLOADING.name) " (${job.progressPercent}%)" else ""
                            Text(
                                "${TeleDriveValidators.formatBytes(job.sizeBytes)} · SHA-256 ${job.sha256.take(10)}… · ${job.status}$pctText",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (job.targetFolderPath.isNotBlank()) {
                                Text("Destino: ${job.targetFolderPath}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            if (job.errorMessage.isNotBlank()) {
                                Text(job.errorMessage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                        if (job.status == TeleDriveUploadStatus.FAILED.name ||
                            job.status == TeleDriveUploadStatus.PAUSED_FLOOD_WAIT.name ||
                            job.status == TeleDriveUploadStatus.PAUSED_TIMEOUT.name
                        ) {
                            IconButton(onClick = { onRetryJob(job) }, modifier = Modifier.testTag("teledrive_retry_job_${job.id}")) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Reintentar subida")
                            }
                        }
                        IconButton(onClick = { onDeleteJob(job) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Quitar de la cola")
                        }
                    }
                    if (job.status == TeleDriveUploadStatus.UPLOADING.name) {
                        LinearProgressIndicator(progress = { job.progressPercent / 100f }, modifier = Modifier.fillMaxWidth().height(3.dp))
                    }
                }
            }
        }
    }
}
