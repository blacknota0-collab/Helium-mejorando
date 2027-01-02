package com.example.ui.screens.files

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.security.NetworkShield
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TeleDriveDao
import com.example.data.teledrive.TeleDriveDrivePrefs
import com.example.data.teledrive.TeleDriveFileStager
import com.example.data.teledrive.TeleDrivePaths
import com.example.data.teledrive.TeleDriveRateLimiter
import com.example.data.teledrive.TeleDriveUploadJobEntity
import com.example.data.teledrive.TeleDriveUploadStatus
import com.example.data.teledrive.TeleDriveVault
import com.example.data.teledrive.TeleDriveVirtualFolderEntity
import com.example.data.util.BiometricAuthHelper
import com.example.service.TeleDriveUploadService
import com.example.ui.screens.teledrive.TeleDriveCloudQueueTab
import com.example.ui.screens.teledrive.TeleDriveSettingsTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Integrated TeleDrive panel hosted inside the unified File Manager so users
 * manage Telegram login, channels, virtual folders, upload queue, and vault
 * security without leaving the file explorer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileManagerCloudSheet(
    dao: TeleDriveDao,
    activeTab: Int,
    onChangeTab: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val tdManager = remember { TdLibClientManager.shared }
    val tdStatus by tdManager.status.collectAsState()
    val folders by dao.observeFolders().collectAsState(initial = emptyList())
    val jobs by dao.observeUploadJobs().collectAsState(initial = emptyList())
    val virtualFolders by remember(tdStatus.selectedFolderChatId) {
        if (tdStatus.selectedFolderChatId != 0L) {
            dao.observeVirtualFolders(tdStatus.selectedFolderChatId)
        } else {
            flowOf(emptyList())
        }
    }.collectAsState(initial = emptyList())

    val vault = remember(context) { TeleDriveVault(context.applicationContext) }
    var vaultState by remember { mutableStateOf(vault.loadSnapshot()) }
    val biometricAvailable = remember(context) { BiometricAuthHelper.canUseNativeBiometricPrompt(context) }

    var uploadVideosAsDocument by remember { mutableStateOf(TeleDriveDrivePrefs.isUploadVideosAsDocument(context)) }
    var rateMetrics by remember { mutableStateOf(TeleDriveRateLimiter.shared.snapshot()) }
    var isProvisioning by remember { mutableStateOf(false) }
    var tdFeedback by remember { mutableStateOf<String?>(null) }
    var structureFeedback by remember { mutableStateOf<String?>(null) }
    var stagingStatus by remember { mutableStateOf<String?>(null) }
    var settingsFeedback by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            var added = 0
            var skipped = 0
            stagingStatus = "Preparando ${uris.size} archivo(s)…"
            uris.forEach { uri ->
                TeleDriveFileStager.stageUri(context.applicationContext, uri)
                    .onSuccess { staged ->
                        val dup = withContext(Dispatchers.IO) { dao.findExistingBySha256(staged.sha256) }
                        if (dup != null) {
                            TeleDriveFileStager.deleteStagedFileSafely(context.applicationContext, staged.file.absolutePath)
                            skipped++
                        } else {
                            withContext(Dispatchers.IO) {
                                dao.insertUploadJob(
                                    TeleDriveUploadJobEntity(
                                        targetChatId = tdStatus.selectedFolderChatId,
                                        targetFolderPath = tdStatus.selectedVirtualFolderPath,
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
                            added++
                        }
                    }
            }
            stagingStatus = buildString {
                append("$added encolado(s)")
                if (skipped > 0) append(" · $skipped duplicado(s) omitido(s)")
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Nube TeleDrive",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("fm_cloud_sheet_close"),
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cerrar panel de nube")
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = activeTab == 0,
                    onClick = {
                        onChangeTab(0)
                        rateMetrics = TeleDriveRateLimiter.shared.snapshot()
                    },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    modifier = Modifier.testTag("fm_cloud_tab_queue"),
                ) { Text("Cuenta y cola") }
                SegmentedButton(
                    selected = activeTab == 1,
                    onClick = { onChangeTab(1) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    modifier = Modifier.testTag("fm_cloud_tab_vault"),
                ) { Text("Bóveda") }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (activeTab == 0) {
                    TeleDriveCloudQueueTab(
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
                        uploadVideosAsDocument = uploadVideosAsDocument,
                        jobs = jobs,
                        onToggleVideosAsDocument = { enabled ->
                            uploadVideosAsDocument = enabled
                            TeleDriveDrivePrefs.setUploadVideosAsDocument(context, enabled)
                            stagingStatus = if (enabled) {
                                "Videos en modo Documento (sin compresión)."
                            } else {
                                "Modo streaming con respaldo automático."
                            }
                        },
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
                                    .onSuccess { tdFeedback = "${it.size} chats/canales sincronizados." }
                                    .onFailure { tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) }
                                rateMetrics = TeleDriveRateLimiter.shared.snapshot()
                            }
                        },
                        onSelectFolder = { folder ->
                            tdManager.selectFolder(folder.chatId, folder.title, "")
                            tdFeedback = "Destino: ${folder.title}"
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
                                structureFeedback = "Creando canal «$rawName»…"
                                tdManager.createPrivateChannel(context.applicationContext, rawName)
                                    .onSuccess { structureFeedback = "Canal creado: ${it.title}" }
                                    .onFailure { structureFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) }
                                isProvisioning = false
                            }
                        },
                        onCreateVirtualFolder = createVirtualFolderFn,
                        onDeleteVirtualFolder = { folder ->
                            scope.launch {
                                withContext(Dispatchers.IO) { dao.deleteVirtualFolderSubtree(folder.chatId, folder.fullPath) }
                                structureFeedback = "Carpeta eliminada: ${folder.fullPath}"
                            }
                        },
                        onCreateStarterStructure = {
                            scope.launch {
                                isProvisioning = true
                                structureFeedback = "Preparando estructura base…"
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
                                tdFeedback = "Subida en segundo plano iniciada."
                            }.onFailure { tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) }
                        },
                        onLogOut = {
                            scope.launch {
                                tdManager.logOut().onFailure { tdFeedback = NetworkShield.scrubSensitiveTokens(it.message.orEmpty()) }
                            }
                        },
                        onStageFiles = { filePicker.launch(arrayOf("*/*")) },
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
                                withContext(Dispatchers.IO) { dao.updateJobStatus(job.id, TeleDriveUploadStatus.PENDING.name, 0, "") }
                                tdFeedback = "Reintentando ${job.displayName}."
                            }
                        },
                        onRetryAllFailed = {
                            scope.launch {
                                val count = withContext(Dispatchers.IO) { dao.retryAllFailedJobs() }
                                stagingStatus = if (count > 0) "$count archivo(s) devueltos a la cola." else "No había errores."
                            }
                        },
                        onClearCompleted = {
                            scope.launch {
                                withContext(Dispatchers.IO) { dao.clearFinishedJobs() }
                                stagingStatus = "Completados eliminados del historial."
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
                } else {
                    TeleDriveSettingsTab(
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
                            settingsFeedback = "Nueva clave de 32 bytes generada."
                        },
                        onClearAllSecrets = {
                            vault.clearAllSecrets()
                            vault.ensureTdLibDbKeyExists()
                            vaultState = vault.loadSnapshot()
                            settingsFeedback = "Bóveda reiniciada con nueva clave local."
                        },
                    )
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}
