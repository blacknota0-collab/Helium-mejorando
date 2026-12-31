package com.example.ui.screens.teledrive

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.Intent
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
import com.example.data.teledrive.TeleDriveFileStager
import com.example.data.teledrive.TeleDriveFolderEntity
import com.example.data.teledrive.TeleDrivePaths
import com.example.data.teledrive.TeleDriveRateLimiter
import com.example.data.teledrive.TeleDriveUploadJobEntity
import com.example.data.teledrive.TeleDriveUploadStatus
import com.example.data.teledrive.TeleDriveValidators
import com.example.data.teledrive.TeleDriveVault
import com.example.data.teledrive.TeleDriveVirtualFolderEntity
import com.example.service.TeleDriveUploadService
import com.example.data.util.BiometricAuthHelper
import com.example.ui.screens.video.encontrarActivity
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.runLocalAiForRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeleDriveView(
    hasLocalModel: Boolean,
    viewModel: ChatLocalViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extra = LocalChatColors.current

    val vault = remember(context) { TeleDriveVault(context.applicationContext) }
    val db = remember(context) { TeleDriveDatabase.getInstance(context.applicationContext) }
    val dao = remember(db) { db.teleDriveDao() }
    val router = remember { AiFallbackRouter.shared }

    var vaultState by remember { mutableStateOf(vault.loadSnapshot()) }
    var unlocked by remember { mutableStateOf(!vaultState.biometricLockEnabled) }
    var biometricError by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) }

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

    // Protect vault credentials, 2FA, and cloud files from screenshots and Recents thumbnails.
    DisposableEffect(vaultState.screenShieldEnabled) {
        val window = context.encontrarActivity()?.window
        AppSecurityGuard.applyScreenShield(window, vaultState.screenShieldEnabled)
        onDispose {
            AppSecurityGuard.applyScreenShield(window, false)
        }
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
                    stagingStatus = "Archivo duplicado detectado (${staged.displayName}): ya está en cola o subido."
                } else {
                    withContext(Dispatchers.IO) {
                        val targetChatId = tdStatus.selectedFolderChatId
                        val targetPath = TeleDrivePaths.normalizePath(tdStatus.selectedVirtualFolderPath)
                        dao.insertUploadJob(
                            TeleDriveUploadJobEntity(
                                targetChatId = targetChatId,
                                targetFolderPath = targetPath,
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
                    val destNote = tdStatus.selectedVirtualFolderPath
                        .takeIf { it.isNotBlank() }?.let { " → $it" }.orEmpty()
                    stagingStatus = if (staged.isDangerousExtension) {
                        "Preparado con aviso de riesgo (${staged.displayName}$destNote)."
                    } else {
                        "Listo en cola FIFO (${staged.displayName}, ${TeleDriveValidators.formatBytes(staged.sizeBytes)}$destNote)."
                    }
                }
            }.onFailure { err ->
                stagingStatus = NetworkShield.scrubSensitiveTokens(err.message ?: "Error al preparar el archivo.")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("TeleDrive") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("teledrive_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
            )
        },
    ) { innerPadding ->
        if (!unlocked) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Outlined.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(16.dp))
                Text("Bóveda bloqueada", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (!biometricError.isNullOrBlank()) {
                    Spacer(Modifier.size(8.dp))
                    Text(biometricError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.size(16.dp))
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
                ) {
                    Text("Desbloquear con huella o PIN")
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val tabTitles = listOf("Archivos", "Subir", "IA", "Ajustes")
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = {
                            selectedTab = index
                            rateMetrics = TeleDriveRateLimiter.shared.snapshot()
                            cooldowns = router.cooldownSnapshot()
                        },
                        text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("teledrive_tab_$index"),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (selectedTab) {
                    0 -> TeleDriveExplorerTab(
                        tdStatus = tdStatus,
                        folders = folders,
                        virtualFolders = virtualFolders,
                        cachedRecentFiles = cachedRecentFiles,
                        onSelectFolder = { folder ->
                            tdManager.selectFolder(folder.chatId, folder.title, "")
                        },
                        onGoToUploadTab = { selectedTab = 1 },
                    )

                    1 -> TeleDriveCloudQueueTab(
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
                        onSubmitPhone = { phone ->
                            scope.launch {
                                tdManager.submitPhoneNumber(phone).onFailure {
                                    tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty())
                                }
                            }
                        },
                        onSubmitCode = { code ->
                            scope.launch {
                                tdManager.submitAuthCode(code).onFailure {
                                    tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty())
                                }
                            }
                        },
                        onSubmitPassword = { pw ->
                            scope.launch {
                                tdManager.submitTwoFactorPassword(pw).onFailure {
                                    tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty())
                                }
                            }
                        },
                        onRefreshFolders = {
                            scope.launch {
                                tdFeedback = "Cargando canales…"
                                tdManager.loadChatsAndCacheFolders(context.applicationContext)
                                    .onSuccess { list -> tdFeedback = "${list.size} chats/canales sincronizados." }
                                    .onFailure { err -> tdFeedback = NetworkShield.scrubSensitiveTokens(err.message.orEmpty()) }
                                rateMetrics = TeleDriveRateLimiter.shared.snapshot()
                            }
                        },
                        onSelectFolder = { folder ->
                            tdManager.selectFolder(folder.chatId, folder.title, "")
                            tdFeedback = "Carpeta destino: ${folder.title}"
                        },
                        onSelectVirtualPath = { path ->
                            tdManager.selectVirtualFolderPath(path)
                            structureFeedback = if (path.isBlank()) {
                                "Destino: raíz de ${tdStatus.selectedFolderTitle}"
                            } else {
                                "Destino: ${tdStatus.selectedFolderTitle} / $path"
                            }
                        },
                        onCreateChannel = { rawName ->
                            scope.launch {
                                isProvisioning = true
                                structureFeedback = "Creando canal privado «$rawName»…"
                                tdManager.createPrivateChannel(context.applicationContext, rawName)
                                    .onSuccess { folder ->
                                        structureFeedback = "Canal privado creado: ${folder.title}"
                                    }
                                    .onFailure { err ->
                                        structureFeedback = NetworkShield.scrubSensitiveTokens(err.message.orEmpty())
                                    }
                                isProvisioning = false
                                rateMetrics = TeleDriveRateLimiter.shared.snapshot()
                            }
                        },
                        onCreateVirtualFolder = { rawName ->
                            val chatId = tdStatus.selectedFolderChatId
                            if (chatId == 0L) return@TeleDriveCloudQueueTab
                            scope.launch {
                                val cleanName = TeleDrivePaths.sanitizeSegment(rawName)
                                val parentPath = TeleDrivePaths.normalizePath(tdStatus.selectedVirtualFolderPath)
                                val fullPath = TeleDrivePaths.joinPath(parentPath, cleanName)
                                if (cleanName.isEmpty() || fullPath.isEmpty()) return@launch
                                val msg = withContext(Dispatchers.IO) {
                                    val parentId = if (parentPath.isEmpty()) 0L else {
                                        dao.findVirtualFolder(chatId, parentPath)?.id ?: 0L
                                    }
                                    val inserted = dao.insertVirtualFolder(
                                        TeleDriveVirtualFolderEntity(
                                            chatId = chatId,
                                            parentId = parentId,
                                            name = cleanName,
                                            fullPath = fullPath,
                                        ),
                                    )
                                    if (inserted > 0L) {
                                        "Carpeta creada: $fullPath"
                                    } else {
                                        "Ya existía la carpeta: $fullPath"
                                    }
                                }
                                tdManager.selectVirtualFolderPath(fullPath)
                                structureFeedback = msg
                            }
                        },
                        onDeleteVirtualFolder = { folder ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    dao.deleteVirtualFolderSubtree(folder.chatId, folder.fullPath)
                                }
                                val active = tdStatus.selectedVirtualFolderPath
                                if (active == folder.fullPath || active.startsWith("${folder.fullPath}/")) {
                                    val parent = folder.fullPath.substringBeforeLast('/', missingDelimiterValue = "")
                                    tdManager.selectVirtualFolderPath(parent)
                                }
                                structureFeedback = "Carpeta eliminada de la vista local: ${folder.fullPath}"
                            }
                        },
                        onCreateStarterStructure = {
                            scope.launch {
                                isProvisioning = true
                                structureFeedback = "Preparando estructura base segura…"
                                tdManager.createStarterStructure(
                                    context = context.applicationContext,
                                    existingFolders = folders,
                                    onProgress = { msg -> structureFeedback = msg },
                                ).onSuccess { summary ->
                                    structureFeedback = summary
                                }.onFailure { err ->
                                    structureFeedback = NetworkShield.scrubSensitiveTokens(err.message.orEmpty())
                                }
                                isProvisioning = false
                                rateMetrics = TeleDriveRateLimiter.shared.snapshot()
                            }
                        },
                        onStartUploadQueue = {
                            val destId = tdStatus.selectedFolderChatId
                            val destPath = tdStatus.selectedVirtualFolderPath
                            val intent = Intent(context, TeleDriveUploadService::class.java).apply {
                                putExtra(TeleDriveUploadService.EXTRA_TARGET_CHAT_ID, destId)
                                putExtra(TeleDriveUploadService.EXTRA_TARGET_FOLDER_PATH, destPath)
                            }
                            runCatching {
                                ContextCompat.startForegroundService(context, intent)
                                tdFeedback = "Subida en segundo plano iniciada con límites anti-baneo."
                            }.onFailure { err ->
                                tdFeedback = NetworkShield.scrubSensitiveTokens(err.message.orEmpty())
                            }
                        },
                        onLogOut = {
                            scope.launch {
                                tdManager.logOut().onFailure {
                                    tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty())
                                }
                            }
                        },
                        onStageFile = { filePicker.launch(arrayOf("*/*")) },
                        onCleanupStaging = {
                            scope.launch {
                                val removed = withContext(Dispatchers.IO) {
                                    TeleDriveFileStager.cleanupOrphanStagingFiles(context.applicationContext, maxAgeMs = 0L)
                                }
                                stagingStatus = "Caché temporal limpiado ($removed archivos)."
                            }
                        },
                        onRetryJob = { job ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    dao.updateJobStatus(job.id, TeleDriveUploadStatus.PENDING.name, 0, "")
                                }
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

                    2 -> TeleDriveCloudAiTab(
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
                            }.onFailure { err ->
                                testFeedback = NetworkShield.scrubSensitiveTokens(err.message ?: "No se pudo guardar.")
                            }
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
                                    localFallback = if (hasLocalModel) {
                                        { sys, usr -> viewModel.runLocalAiForRouter(sys, usr) }
                                    } else {
                                        null
                                    },
                                )
                                routerRunning = false
                                cooldowns = router.cooldownSnapshot()
                                res.onSuccess { out ->
                                    routerAnswer = out.text
                                    routerEngineLabel = out.engineLabel
                                    routerAttempts = out.attemptsSummary
                                }.onFailure { err ->
                                    testFeedback = NetworkShield.scrubSensitiveTokens(err.message ?: "Sin respuesta.")
                                }
                            }
                        },
                    )

                    3 -> TeleDriveSettingsTab(
                        vault = vaultState,
                        biometricAvailable = biometricAvailable,
                        feedback = settingsFeedback,
                        onSaveTelegramCredentials = { apiId, apiHash ->
                            runCatching {
                                vault.saveTelegramCredentials(apiId, apiHash)
                            }.onSuccess {
                                vaultState = vault.loadSnapshot()
                                settingsFeedback = "Credenciales de Telegram guardadas cifradas en Keystore."
                            }.onFailure { err ->
                                settingsFeedback = NetworkShield.scrubSensitiveTokens(err.message ?: "Error al guardar.")
                            }
                        },
                        onToggleBiometric = { enabled ->
                            vault.setBiometricLockEnabled(enabled)
                            vaultState = vault.loadSnapshot()
                            settingsFeedback = if (enabled) "Bloqueo biométrico activado." else "Bloqueo biométrico desactivado."
                        },
                        onToggleScreenShield = { enabled ->
                            vault.setScreenShieldEnabled(enabled)
                            vaultState = vault.loadSnapshot()
                            settingsFeedback = if (enabled) {
                                "Blindaje anti-capturas activado en TeleDrive."
                            } else {
                                "Blindaje anti-capturas desactivado."
                            }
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
            }
        }
    }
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

    // Anti-ban metrics card
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extra.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Monitor anti-FLOOD_WAIT", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Permitidas: $rateAllowed · Espaciadas/frenadas: $rateThrottled · FLOOD_WAIT: $floodHits" +
                    if (globalPauseSec > 0L) " · Pausa global: ${globalPauseSec}s" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (globalPauseSec > 0L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // Safe staging controls
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = onStageFile,
            modifier = Modifier.weight(1f).testTag("teledrive_stage_file_button"),
        ) {
            Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Preparar archivo")
        }
        OutlinedButton(
            onClick = onCleanupStaging,
            modifier = Modifier.testTag("teledrive_clean_cache_button"),
        ) {
            Icon(Icons.Outlined.CleaningServices, contentDescription = "Limpiar temporales", modifier = Modifier.size(18.dp))
        }
    }

    if (!stagingStatus.isNullOrBlank()) {
        Text(stagingStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }

    // FIFO Queue list
    Text(
        "Cola FIFO segura (${jobs.size})",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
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
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (job.isDangerousExtension) {
                                Icon(
                                    Icons.Outlined.WarningAmber,
                                    contentDescription = "Archivo de riesgo",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                job.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val progressSuffix = if (job.status == TeleDriveUploadStatus.UPLOADING.name) {
                            " (${job.progressPercent}%)"
                        } else {
                            ""
                        }
                        Text(
                            "${TeleDriveValidators.formatBytes(job.sizeBytes)} · SHA-256 ${job.sha256.take(10)}… · ${job.status}$progressSuffix",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (job.targetFolderPath.isNotBlank()) {
                            Text(
                                "Destino: ${job.targetFolderPath}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (job.errorMessage.isNotBlank()) {
                            Text(
                                job.errorMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    if (job.status == TeleDriveUploadStatus.FAILED.name ||
                        job.status == TeleDriveUploadStatus.PAUSED_FLOOD_WAIT.name ||
                        job.status == TeleDriveUploadStatus.PAUSED_TIMEOUT.name
                    ) {
                        IconButton(
                            onClick = { onRetryJob(job) },
                            modifier = Modifier.testTag("teledrive_retry_job_${job.id}"),
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Reintentar subida")
                        }
                    }
                    IconButton(onClick = { onDeleteJob(job) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Quitar de la cola")
                    }
                }
            }
        }
    }
}
