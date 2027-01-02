package com.example.ui.screens.chat

import com.example.ui.viewmodel.*
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.HeliumApplication
import com.example.ui.viewmodel.AttachedFileContext
import com.example.ui.viewmodel.ChatRole
import com.example.ui.viewmodel.EcosystemChatMessage
import com.example.ui.viewmodel.LocalFileChatViewModel
import com.example.ui.viewmodel.LocalFileChatViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatLocalScreen(
    onBack: () -> Unit,
    initialFileName: String? = null,
    initialFileContent: String? = null,
    initialSourcePath: String? = null,
    initialInstruction: String = LocalFileChatViewModel.DEFAULT_FILE_INSTRUCTION,
    autoSendInitial: Boolean = true,
    teleDriveUploader: TeleDriveTxtUploader? = null,
) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as? HeliumApplication }
    val uploader = teleDriveUploader ?: app?.driveSyncRepository
    val vm: LocalFileChatViewModel = viewModel(
        factory = remember(app) {
            app?.let { LocalFileChatViewModelFactory(it) }
                ?: throw IllegalStateException("HeliumApplication no está registrada.")
        },
    )

    val state by vm.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var pendingSafContent by remember { mutableStateOf<String?>(null) }
    var isUploadingBackup by remember { mutableStateOf(false) }

    val safExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val content = pendingSafContent
        pendingSafContent = null
        if (uri == null || content == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                    } ?: error("No se pudo abrir el destino seleccionado.")
                }
            }
            res.onSuccess {
                Toast.makeText(context, "Conversación exportada (.txt).", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "Error al exportar .txt.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(initialFileName, initialFileContent) {
        if (!initialFileName.isNullOrBlank() && initialFileContent != null) {
            vm.sendFileToLocalChat(
                fileName = initialFileName,
                content = initialFileContent,
                instruction = initialInstruction,
                sourcePath = initialSourcePath,
                autoSend = autoSendInitial,
            )
        }
    }

    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.text?.length) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding(),
        topBar = {
            ChatTopExportBar(
                canExport = state.messages.isNotEmpty(),
                isUploadingBackup = isUploadingBackup,
                onBack = onBack,
                onShareTxt = {
                    scope.launch {
                        ChatTxtShareHelper.writeChatTxtToCache(
                            context = context,
                            messages = state.messages,
                        ).onSuccess { exported ->
                            ChatTxtShareHelper.shareTxtFileWithChooser(context, exported)
                                .onFailure { err ->
                                    Toast.makeText(context, err.message ?: "No se pudo compartir.", Toast.LENGTH_SHORT).show()
                                }
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Error al generar .txt.", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onBackupTeleDrive = {
                    val activeUploader = uploader ?: run {
                        Toast.makeText(context, "Respaldo de TeleDrive no disponible.", Toast.LENGTH_SHORT).show()
                        return@ChatTopExportBar
                    }
                    isUploadingBackup = true
                    scope.launch {
                        ChatTxtShareHelper.writeChatTxtToCache(
                            context = context,
                            messages = state.messages,
                        ).onSuccess { exported ->
                            activeUploader.uploadChatTxt(exported, folderName = "Chats Locales") { res ->
                                isUploadingBackup = false
                                val msg = res.getOrElse { it.message ?: "Error al respaldar en TeleDrive." }
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        }.onFailure { err ->
                            isUploadingBackup = false
                            Toast.makeText(context, err.message ?: "Error al preparar el archivo.", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onExportSaf = {
                    pendingSafContent = ChatTxtShareHelper.formatConversationAsTxt(
                        sessionTitle = "Análisis de archivos",
                        messages = state.messages,
                    )
                    safExportLauncher.launch(ChatTxtShareHelper.buildExportFileName())
                },
                onClearSession = { vm.clearSession() },
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AnimatedVisibility(visible = state.attachedFile != null) {
                        state.attachedFile?.let { att ->
                            AttachmentPill(
                                attachment = att,
                                onRemove = { vm.clearAttachedFile() },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.draftText,
                            onValueChange = { vm.onDraftChange(it) },
                            placeholder = { Text("Pregunta sobre el archivo o escribe aquí…") },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("local_chat_input"),
                        )
                        if (state.isGenerating) {
                            FilledIconButton(
                                onClick = { vm.cancelGeneration() },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ),
                                modifier = Modifier.testTag("local_chat_stop_btn"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.StopCircle,
                                    contentDescription = "Detener generación",
                                )
                            }
                        } else {
                            FilledIconButton(
                                onClick = { vm.submitDraft() },
                                enabled = state.draftText.isNotBlank() || state.attachedFile != null,
                                modifier = Modifier.testTag("local_chat_send_btn"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Enviar mensaje",
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        if (state.messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = "Chat Local · Análisis de archivos",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Abre cualquier archivo de texto o código desde Archivos o TeleDrive y pulsa «Analizar en Chat Local» para resumirlo o hacer preguntas en tu dispositivo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = innerPadding.calculateTopPadding() + 10.dp,
                    bottom = innerPadding.calculateBottomPadding() + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.messages, key = { it.id }) { msg ->
                    ChatEcosystemBubble(
                        message = msg,
                        onRetry = { vm.retryMessage(msg.id) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatTopExportBar(
    canExport: Boolean,
    isUploadingBackup: Boolean,
    onBack: () -> Unit,
    onShareTxt: () -> Unit,
    onBackupTeleDrive: () -> Unit,
    onExportSaf: () -> Unit,
    onClearSession: () -> Unit,
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    text = "Chat Local",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (isUploadingBackup) "Respaldando en TeleDrive…" else "LiteRT-LM en dispositivo",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack, modifier = Modifier.testTag("local_chat_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
            }
        },
        actions = {
            IconButton(
                onClick = onShareTxt,
                enabled = canExport,
                modifier = Modifier.testTag("local_chat_share_btn"),
            ) {
                Icon(Icons.Outlined.Share, contentDescription = "Compartir .txt")
            }
            IconButton(
                onClick = onBackupTeleDrive,
                enabled = canExport && !isUploadingBackup,
                modifier = Modifier.testTag("local_chat_teledrive_btn"),
            ) {
                Icon(Icons.Outlined.CloudUpload, contentDescription = "Respaldar en TeleDrive")
            }
            IconButton(
                onClick = onExportSaf,
                enabled = canExport,
                modifier = Modifier.testTag("local_chat_export_btn"),
            ) {
                Icon(Icons.Outlined.Download, contentDescription = "Exportar .txt")
            }
            IconButton(
                onClick = onClearSession,
                enabled = canExport,
                modifier = Modifier.testTag("local_chat_clear_btn"),
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Limpiar chat")
            }
        },
    )
}

@Composable
private fun AttachmentPill(
    attachment: AttachedFileContext,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.AttachFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = attachment.fileName,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (attachment.truncated) {
                    Text(
                        text = "Recortado a ${LocalFileChatViewModel.MAX_PROMPT_CHARS} caracteres",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                    )
                }
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Outlined.Close, contentDescription = "Quitar adjunto")
            }
        }
    }
}

@Composable
private fun ChatEcosystemBubble(
    message: EcosystemChatMessage,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val isUser = message.role == ChatRole.USER

    val containerColor = when {
        message.isError -> MaterialTheme.colorScheme.errorContainer
        isUser -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = when {
        message.isError -> MaterialTheme.colorScheme.onErrorContainer
        isUser -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp,
            ),
            color = containerColor,
            contentColor = contentColor,
            border = if (!isUser && !message.isError) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            } else null,
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                message.attachment?.let { att ->
                    Row(
                        modifier = Modifier
                            .background(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = att.fileName + if (att.truncated) " (recortado)" else "",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                val displayText = when {
                    message.isStreaming && message.text.isEmpty() -> "▍"
                    message.isStreaming -> "${message.text}▍"
                    else -> message.text
                }
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyMedium,
                )

                if (!isUser && !message.isStreaming) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(message.text))
                                Toast.makeText(context, "Respuesta copiada", Toast.LENGTH_SHORT).show()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Copiar", style = MaterialTheme.typography.labelMedium)
                        }
                        if (message.isError) {
                            TextButton(
                                onClick = onRetry,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Reintentar", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
