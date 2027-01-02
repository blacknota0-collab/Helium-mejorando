package com.example.ui.screens

import com.example.ui.viewmodel.*
import com.example.ui.viewmodel.addFavorite
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.core.content.ContextCompat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.graphics.Bitmap
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.ChatMessage
import com.example.data.model.ContactItem
import com.example.data.model.ModelMode
import com.example.data.model.ModelSlot
import com.example.data.model.TextProcessing
import com.example.data.voice.ReminderParser
import com.example.data.voice.SpeechDictationController
import com.example.ui.components.AgentAvatar
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.components.StreamingPulseIndicator
import com.example.ui.components.chat.MessageBubble
import com.example.ui.components.chat.StarterSuggestions
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.setPinnedChatNote
import kotlinx.coroutines.launch
import java.io.File
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    contact: ContactItem,
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    showBackButton: Boolean,
    onPickPhoto: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickDocument: () -> Unit,
    onRequestVoice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val dateFormat = remember { DateFormat.getMediumDateFormat(context) }
    val timeFormat = remember { DateFormat.getTimeFormat(context) }

    var showMoreMenu by remember { mutableStateOf(false) }
    var showModelMenu by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showTemplatesBar by remember { mutableStateOf(false) }
    var showAddTemplateDialog by remember { mutableStateOf(false) }
    var showArchiveDialog by remember { mutableStateOf(false) }
    var showReplyLengthDialog by remember { mutableStateOf(false) }
    var showPinnedNoteDialog by remember { mutableStateOf(false) }
    var showStudyDialog by remember { mutableStateOf(false) }
    var messageForActions by remember { mutableStateOf<ChatMessage?>(null) }
    var messageToEdit by remember { mutableStateOf<ChatMessage?>(null) }
    var confirmDeleteSelected by remember { mutableStateOf(false) }
    var isListeningVoice by remember { mutableStateOf(false) }
    var baseDraftBeforeVoice by remember { mutableStateOf("") }

    val speechDictation = remember(context) {
        SpeechDictationController(
            context = context,
            onPartialResult = { partial ->
                val merged = if (baseDraftBeforeVoice.isBlank()) partial else "$baseDraftBeforeVoice $partial"
                viewModel.updateDraft(merged)
            },
            onFinalResult = { spoken ->
                val merged = if (baseDraftBeforeVoice.isBlank()) spoken else "$baseDraftBeforeVoice $spoken"
                viewModel.updateDraft(merged)
            },
            onListeningChanged = { listening -> isListeningVoice = listening },
            onError = { err -> Toast.makeText(context, err, Toast.LENGTH_SHORT).show() },
        )
    }
    DisposableEffect(speechDictation) {
        onDispose { speechDictation.destroy() }
    }

    val startDictationOrFallback = {
        if (isListeningVoice) {
            speechDictation.stopListening()
        } else if (speechDictation.isAvailable()) {
            baseDraftBeforeVoice = state.draftText.trim()
            speechDictation.startListening()
        } else {
            onRequestVoice()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startDictationOrFallback()
        } else {
            Toast.makeText(context, "Activa el permiso de micrófono para dictar", Toast.LENGTH_SHORT).show()
        }
    }

    val onToggleVoiceDictation = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted || !speechDictation.isAvailable()) {
            startDictationOrFallback()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val isStreamingHere = state.streamingContactPath == contact.file.path

    // Search match indices inside this chat
    val matchIndices = remember(state.messages, state.chatSearchQuery) {
        val q = TextProcessing.normalizeForSearch(state.chatSearchQuery.trim())
        if (q.isEmpty()) emptyList()
        else state.messages.mapIndexedNotNull { idx, msg ->
            if (TextProcessing.normalizeForSearch(msg.text).contains(q)) idx else null
        }
    }
    val activeMatchMsgIdx = matchIndices.getOrNull(state.chatSearchActiveIdx)

    // Scroll to bottom when new messages arrive
    LaunchedEffect(state.messages.size, isStreamingHere) {
        if (!state.isSearchingChat && state.messages.isNotEmpty()) {
            val target = state.messages.size + if (isStreamingHere) 1 else 0
            listState.animateScrollToItem(target.coerceAtLeast(0))
        }
    }

    // Jump to active search match
    LaunchedEffect(activeMatchMsgIdx) {
        if (activeMatchMsgIdx != null) {
            listState.animateScrollToItem(activeMatchMsgIdx)
        }
    }

    val showScrollDown by remember {
        derivedStateOf {
            listState.canScrollForward
        }
    }

    val isSelecting = state.selectedMessageIds.isNotEmpty()
    val haptics = LocalHapticFeedback.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    when {
                        isSelecting -> {
                            viewModel.clearMessageSelection()
                            true
                        }
                        state.isSearchingChat -> {
                            viewModel.toggleChatSearch(false)
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
    ) {
        // Top Header (switches smoothly between Normal, Search, and Multi-Select)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            when {
                isSelecting -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { viewModel.clearMessageSelection() }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cancelar selección")
                        }
                        Text(
                            text = "${state.selectedMessageIds.size}",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = {
                            val text = viewModel.getSelectedMessagesText()
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("mensajes", text))
                            Toast.makeText(context, "Copiado", Toast.LENGTH_SHORT).show()
                            viewModel.clearMessageSelection()
                        }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar")
                        }
                        IconButton(onClick = {
                            viewModel.emitShare(viewModel.getSelectedMessagesText())
                            viewModel.clearMessageSelection()
                        }) {
                            Icon(Icons.Outlined.Share, contentDescription = "Compartir")
                        }
                        IconButton(onClick = { confirmDeleteSelected = true }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Borrar")
                        }
                        if (state.selectedMessageIds.size == 1) {
                            IconButton(onClick = {
                                val id = state.selectedMessageIds.first()
                                messageForActions = state.messages.firstOrNull { it.id == id }
                                viewModel.clearMessageSelection()
                            }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Más")
                            }
                        }
                    }
                }
                state.isSearchingChat -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { viewModel.toggleChatSearch(false) }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cerrar búsqueda")
                        }
                        OutlinedTextField(
                            value = state.chatSearchQuery,
                            onValueChange = { viewModel.updateChatSearchQuery(it) },
                            placeholder = { Text("Buscar en este chat…") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        if (state.chatSearchQuery.isNotBlank()) {
                            Text(
                                text = if (matchIndices.isEmpty()) "0/0" else "${state.chatSearchActiveIdx + 1}/${matchIndices.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = extra.mutedText,
                            )
                        }
                        IconButton(onClick = { viewModel.stepChatSearch(-1, matchIndices.size) }) {
                            Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Anterior")
                        }
                        IconButton(onClick = { viewModel.stepChatSearch(1, matchIndices.size) }) {
                            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Siguiente")
                        }
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showBackButton) {
                            IconButton(
                                onClick = { viewModel.closeChat() },
                                modifier = Modifier.testTag("chat_back_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                            }
                        } else {
                            Spacer(Modifier.width(12.dp))
                        }
                        AgentAvatar(
                            name = contact.name,
                            agent = contact.members.firstOrNull()?.takeIf { !contact.isGroup },
                            isGroup = contact.isGroup,
                            size = 40.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = contact.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (contact.isStudyMode && state.settings.fontScale < 1.2f) {
                                    Surface(color = extra.accentSoft, shape = RoundedCornerShape(6.dp)) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = extra.accent, modifier = Modifier.size(12.dp))
                                            Text("Estudio", style = MaterialTheme.typography.labelSmall, color = extra.accent)
                                        }
                                    }
                                }
                            }
                            Text(
                                text = state.modelStatusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isStreamingHere) extra.accent else extra.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box {
                            Surface(
                                color = extra.accentSoft,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showModelMenu = true }
                                    .testTag("chat_model_mode_button"),
                            ) {
                                Text(
                                    text = state.openChatModelMode.shortLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = extra.accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                )
                            }
                            DropdownMenu(expanded = showModelMenu, onDismissRequest = { showModelMenu = false }) {
                                ModelMode.entries.forEach { mode ->
                                    val suffix = if (state.openChatModelMode == mode) " ✓" else ""
                                    DropdownMenuItem(
                                        text = { Text("${mode.label}$suffix") },
                                        onClick = {
                                            showModelMenu = false
                                            viewModel.setChatModelMode(contact, mode)
                                        },
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { viewModel.toggleChatSearch(true) }) {
                            Icon(Icons.Outlined.Search, contentDescription = "Buscar en el chat")
                        }
                        Box {
                            IconButton(
                                onClick = { showMoreMenu = true },
                                modifier = Modifier.testTag("chat_more_button"),
                            ) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Más opciones")
                            }
                            DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Conversación por voz") },
                                    onClick = { showMoreMenu = false; viewModel.startHandsFree(contact) },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (contact.isStudyMode) "Documentos de estudio" else "Modo estudio") },
                                    onClick = { showMoreMenu = false; showStudyDialog = true },
                                )
                                if (state.isModelLoaded && !isStreamingHere) {
                                    DropdownMenuItem(
                                        text = { Text("Liberar RAM ahora") },
                                        onClick = { showMoreMenu = false; viewModel.releaseMemoryNow() },
                                    )
                                }
                                if (contact.isStudyMode) {
                                    DropdownMenuItem(
                                        text = { Text("Salir del modo estudio") },
                                        onClick = { showMoreMenu = false; viewModel.toggleStudyMode(contact) },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Crear recordatorio") },
                                    onClick = { showMoreMenu = false; viewModel.openReminder(contact, state.draftText) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Crear skill de este chat") },
                                    onClick = { showMoreMenu = false; viewModel.learnSkillFromChat(contact) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Archivar conversación") },
                                    onClick = { showMoreMenu = false; showArchiveDialog = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.pinnedChatNote.isBlank()) "Fijar nota en este chat" else "Editar nota fijada") },
                                    onClick = { showMoreMenu = false; showPinnedNoteDialog = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Exportar TXT / MD / PDF") },
                                    onClick = { showMoreMenu = false; viewModel.prepareExport(contact) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Largo de respuestas") },
                                    onClick = { showMoreMenu = false; showReplyLengthDialog = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Estudio de imagen") },
                                    onClick = { showMoreMenu = false; viewModel.openImageStudio() },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Pinned note banner
        AnimatedVisibility(visible = state.pinnedChatNote.isNotBlank()) {
            Surface(
                color = extra.accentSoft.copy(alpha = 0.72f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showPinnedNoteDialog = true },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.PushPin, contentDescription = "Nota fijada", tint = extra.accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = state.pinnedChatNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.setPinnedChatNote(contact, "") }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Quitar nota fijada", tint = extra.mutedText, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Group progress indicator bar
        val progress = state.groupStepProgress
        if (isStreamingHere && progress != null && progress.second > 0) {
            LinearProgressIndicator(
                progress = { (progress.first.toFloat() / progress.second).coerceIn(0f, 1f) },
                color = extra.accent,
                trackColor = extra.accentSoft,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Message list
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (state.settings.compactMode) 4.dp else 10.dp),
            ) {
                if (state.messages.isEmpty() && !isStreamingHere) {
                    item(contentType = "starter") {
                        StarterSuggestions(
                            contact = contact,
                            onPick = { prompt -> viewModel.sendMessage(contact, prompt) },
                        )
                    }
                }

                itemsIndexed(
                    items = state.messages,
                    key = { _, m -> m.id },
                    contentType = { _, m -> if (m.isUser) "user_message" else "ai_message" },
                ) { idx, msg ->
                    val prevTimestamp = state.messages.getOrNull(idx - 1)?.timestamp ?: 0L
                    val showDayDivider = msg.timestamp > 0L && (
                        prevTimestamp == 0L ||
                            dateFormat.format(Date(prevTimestamp)) != dateFormat.format(Date(msg.timestamp))
                        )
                    if (showDayDivider) {
                        val dayLabel = if (DateUtils.isToday(msg.timestamp)) "Hoy" else dateFormat.format(Date(msg.timestamp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(50),
                            ) {
                                Text(
                                    text = dayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extra.mutedText,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    val isSelected = msg.id in state.selectedMessageIds
                    val isSearchActive = activeMatchMsgIdx == idx
                    MessageBubble(
                        message = msg,
                        showAuthor = contact.isGroup && !msg.isUser,
                        timeText = if (msg.timestamp > 0L) timeFormat.format(Date(msg.timestamp)) else "",
                        photoFile = msg.imageFileName.takeIf { it.isNotEmpty() }?.let { File(viewModel.repo.photosDir, it) },
                        isSelected = isSelected,
                        searchQuery = state.chatSearchQuery,
                        isActiveMatch = isSearchActive,
                        compact = state.settings.compactMode,
                        onClick = {
                            if (isSelecting) viewModel.toggleMessageSelection(msg.id)
                            else messageForActions = msg
                        },
                        onLongClick = {
                            viewModel.toggleMessageSelection(msg.id)
                        },
                        onExpandConceptMap = { map ->
                            viewModel.openConceptMapViewer(map)
                        },
                        docsDir = viewModel.repo.docsDir,
                    )
                }

                if (isStreamingHere) {
                    item(key = "streaming_bubble", contentType = "streaming_bubble") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp),
                                color = extra.otherBubble,
                                modifier = Modifier
                                    .widthIn(max = 320.dp)
                                    .border(1.dp, extra.accent.copy(alpha = 0.4f), RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)),
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                    StreamingPulseIndicator(author = state.streamingAuthor)
                                    val streamingText by viewModel.streamingText.collectAsStateWithLifecycle()
                                    Spacer(Modifier.height(6.dp))
                                    if (streamingText.isNotBlank() && streamingText != "…") {
                                        Text(
                                            text = streamingText,
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                    } else {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.88f)
                                                    .height(10.dp)
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(extra.mutedText.copy(alpha = 0.16f)),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.62f)
                                                    .height(10.dp)
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(extra.mutedText.copy(alpha = 0.12f)),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Scroll to bottom FAB
            androidx.compose.animation.AnimatedVisibility(
                visible = showScrollDown,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp),
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            val total = state.messages.size + if (isStreamingHere) 1 else 0
                            if (total > 0) listState.animateScrollToItem(total)
                        }
                    },
                    containerColor = extra.accent,
                    contentColor = extra.onAccent,
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Ir al final")
                }
            }
        }

        // Quote Banner
        AnimatedVisibility(visible = state.quotedMessage.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Reply, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = state.quotedMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.mutedText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.clearQuote() }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Quitar cita", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Quick Templates strip
        AnimatedVisibility(visible = showTemplatesBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.templates.forEach { tpl ->
                    SuggestionChip(
                        onClick = {
                            val updated = if (state.draftText.isBlank()) tpl.prompt else "${tpl.prompt}\n${state.draftText}"
                            viewModel.updateDraft(updated)
                        },
                        label = { Text(tpl.name) },
                    )
                }
                SuggestionChip(
                    onClick = { showAddTemplateDialog = true },
                    label = { Text("＋ Plantilla") },
                )
            }
        }

        // Active voice dictation banner
        AnimatedVisibility(visible = isListeningVoice) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Escuchando… habla ahora (toca el micrófono para detener)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Composer bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                IconButton(
                    onClick = { showAttachSheet = true },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Adjuntar", tint = extra.accent)
                }

                IconButton(
                    onClick = {
                        if (contact.isGroup) {
                            Toast.makeText(context, "Las fotos van en chats individuales", Toast.LENGTH_SHORT).show()
                        } else onTakePhoto()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .testTag("chat_camera_button"),
                ) {
                    Icon(Icons.Outlined.PhotoCamera, contentDescription = "Tomar foto", tint = extra.accent)
                }

                OutlinedTextField(
                    value = state.draftText,
                    onValueChange = { viewModel.updateDraft(it) },
                    placeholder = { Text("Mensaje…") },
                    maxLines = 5,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedContainerColor = MaterialTheme.colorScheme.background,
                        focusedBorderColor = extra.accent,
                        unfocusedBorderColor = extra.border,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input"),
                )

                IconButton(
                    onClick = { onToggleVoiceDictation() },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (isListeningVoice) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        .testTag("chat_mic_button"),
                ) {
                    Icon(
                        imageVector = if (isListeningVoice) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (isListeningVoice) "Detener dictado" else "Dictar por voz",
                        tint = if (isListeningVoice) MaterialTheme.colorScheme.error else extra.accent,
                    )
                }

                val sendAction = {
                    if (isListeningVoice) speechDictation.stopListening()
                    val text = state.draftText.trim()
                    when {
                        isStreamingHere -> {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.stopGeneration()
                        }
                        text.isEmpty() -> Unit
                        ReminderParser.isReminderIntent(text) -> {
                            viewModel.updateDraft("")
                            viewModel.openReminder(contact, text)
                        }
                        else -> viewModel.sendMessage(contact, text)
                    }
                }
                IconButton(
                    onClick = sendAction,
                    enabled = isStreamingHere || state.draftText.isNotBlank(),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isStreamingHere -> MaterialTheme.colorScheme.error
                                state.draftText.isNotBlank() -> extra.accent
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                        )
                        .testTag("chat_send_button"),
                ) {
                    Icon(
                        imageVector = if (isStreamingHere) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                        contentDescription = if (isStreamingHere) "Detener generación" else "Enviar",
                        tint = when {
                            isStreamingHere -> MaterialTheme.colorScheme.onError
                            state.draftText.isNotBlank() -> extra.onAccent
                            else -> extra.mutedText
                        },
                    )
                }
            }
        }
    }

    // Attachment bottom sheet
    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                ListItem(
                    headlineContent = { Text("Tomar foto con cámara") },
                    supportingContent = { Text("Captura nítida y ligera para Gemma 4 / OCR") },
                    modifier = Modifier.clickable {
                        showAttachSheet = false
                        if (contact.isGroup) {
                            Toast.makeText(context, "Las fotos van en chats individuales", Toast.LENGTH_SHORT).show()
                        } else onTakePhoto()
                    },
                )
                ListItem(
                    headlineContent = { Text("Elegir foto de galería") },
                    supportingContent = { Text("Optimización automática antes de enviar") },
                    modifier = Modifier.clickable {
                        showAttachSheet = false
                        if (contact.isGroup) {
                            Toast.makeText(context, "Las fotos van en chats individuales", Toast.LENGTH_SHORT).show()
                        } else onPickPhoto()
                    },
                )
                ListItem(
                    headlineContent = { Text("Añadir documento") },
                    supportingContent = { Text("PDF, DOCX, TXT, MD, CSV o imagen con OCR") },
                    modifier = Modifier.clickable {
                        showAttachSheet = false
                        onPickDocument()
                    },
                )
                ListItem(
                    headlineContent = { Text(if (showTemplatesBar) "Ocultar plantillas rápidas" else "Mostrar plantillas rápidas") },
                    supportingContent = { Text("Resume, corrige, traduce o añade tus atajos") },
                    modifier = Modifier.clickable {
                        showAttachSheet = false
                        showTemplatesBar = !showTemplatesBar
                    },
                )
            }
        }
    }

    // Message actions sheet
    messageForActions?.let { msg ->
        val codeOnly = remember(msg.text) { TextProcessing.extractCodeBlocks(msg.text) }
        val isLastMsg = state.messages.lastOrNull()?.id == msg.id
        ModalBottomSheet(onDismissRequest = { messageForActions = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                ListItem(
                    headlineContent = { Text("Responder / citar") },
                    modifier = Modifier.clickable {
                        viewModel.setQuotedMessage(msg.text)
                        messageForActions = null
                    },
                )
                ListItem(
                    headlineContent = { Text("Guardar en favoritos") },
                    modifier = Modifier.clickable {
                        viewModel.addFavorite(msg.text, contact.name)
                        messageForActions = null
                    },
                )
                ListItem(
                    headlineContent = { Text("Copiar texto") },
                    modifier = Modifier.clickable {
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("mensaje", msg.text))
                        Toast.makeText(context, "Copiado", Toast.LENGTH_SHORT).show()
                        messageForActions = null
                    },
                )
                if (codeOnly.isNotEmpty()) {
                    ListItem(
                        headlineContent = { Text("Copiar solo código") },
                        modifier = Modifier.clickable {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("código", codeOnly))
                            Toast.makeText(context, "Código copiado", Toast.LENGTH_SHORT).show()
                            messageForActions = null
                        },
                    )
                }
                ListItem(
                    headlineContent = { Text("Compartir") },
                    modifier = Modifier.clickable {
                        viewModel.emitShare(msg.text)
                        messageForActions = null
                    },
                )
                ListItem(
                    headlineContent = { Text("Leer en voz alta") },
                    modifier = Modifier.clickable {
                        if (!viewModel.voiceController.isReady) {
                            Toast.makeText(context, "Preparando la voz, intenta de nuevo", Toast.LENGTH_SHORT).show()
                        } else {
                            viewModel.voiceController.speak(msg.text)
                        }
                        messageForActions = null
                    },
                )
                ListItem(
                    headlineContent = { Text("Silenciar voz") },
                    modifier = Modifier.clickable {
                        viewModel.stopVoice()
                        messageForActions = null
                    },
                )
                if (msg.text.contains("📄 Consultado: ")) {
                    ListItem(
                        headlineContent = { Text("Ver fragmentos consultados") },
                        modifier = Modifier.clickable {
                            viewModel.inspectCitations(msg.text)
                            messageForActions = null
                        },
                    )
                }
                if (msg.isUser && !state.isBusy) {
                    ListItem(
                        headlineContent = { Text("Editar y reenviar") },
                        modifier = Modifier.clickable {
                            messageToEdit = msg
                            messageForActions = null
                        },
                    )
                }
                if (!msg.isUser && !state.isBusy) {
                    if (isLastMsg) {
                        ListItem(
                            headlineContent = { Text("Continuar respuesta") },
                            modifier = Modifier.clickable {
                                viewModel.continueLastResponse(contact)
                                messageForActions = null
                            },
                        )
                    }
                    if (state.isProModelPresent && msg.modelTag != ModelSlot.PRO.shortLabel) {
                        ListItem(
                            leadingContent = { Icon(Icons.Rounded.AutoAwesome, null, tint = extra.accent) },
                            headlineContent = { Text("Profundizar con E4B") },
                            supportingContent = { Text("Rehacer esta respuesta con el modelo potente") },
                            modifier = Modifier.clickable {
                                viewModel.retryMessageWithSlot(contact, msg, ModelSlot.PRO)
                                messageForActions = null
                            },
                        )
                    }
                    ListItem(
                        headlineContent = { Text("Regenerar última respuesta") },
                        modifier = Modifier.clickable {
                            viewModel.regenerateLast(contact)
                            messageForActions = null
                        },
                    )
                }
            }
        }
    }

    // Edit & resend dialog
    messageToEdit?.let { msg ->
        var edited by remember(msg) { mutableStateOf(msg.text) }
        AlertDialog(
            onDismissRequest = { messageToEdit = null },
            title = { Text("Editar y reenviar") },
            text = {
                OutlinedTextField(
                    value = edited,
                    onValueChange = { edited = it },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.editAndResend(contact, msg, edited)
                    messageToEdit = null
                }) { Text("Reenviar") }
            },
            dismissButton = {
                TextButton(onClick = { messageToEdit = null }) { Text("Cancelar") }
            },
        )
    }

    if (confirmDeleteSelected) {
        AlertDialog(
            onDismissRequest = { confirmDeleteSelected = false },
            title = { Text("¿Borrar ${state.selectedMessageIds.size} mensaje(s)?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSelectedMessages()
                    confirmDeleteSelected = false
                }) { Text("Borrar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteSelected = false }) { Text("Cancelar") }
            },
        )
    }

    if (showArchiveDialog) {
        var title by remember {
            mutableStateOf(state.messages.firstOrNull()?.text?.take(40).orEmpty().ifBlank { contact.name })
        }
        AlertDialog(
            onDismissRequest = { showArchiveDialog = false },
            title = { Text("Archivar conversación") },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.archiveCurrentChat(contact, title)
                    showArchiveDialog = false
                }) { Text("Archivar") }
            },
            dismissButton = {
                TextButton(onClick = { showArchiveDialog = false }) { Text("Cancelar") }
            },
        )
    }

    if (showReplyLengthDialog) {
        AlertDialog(
            onDismissRequest = { showReplyLengthDialog = false },
            title = { Text("Largo de respuestas") },
            text = {
                Column {
                    listOf(0 to "Normales", 1 to "Cortas (máx. 80 palabras)", 2 to "Detalladas con ejemplos").forEach { (mode, label) ->
                        ListItem(
                            headlineContent = { Text(label) },
                            modifier = Modifier.clickable {
                                viewModel.setReplyLengthOverride(contact, mode)
                                showReplyLengthDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showReplyLengthDialog = false }) { Text("Cerrar") }
            },
        )
    }

    if (showAddTemplateDialog) {
        var name by remember { mutableStateOf("") }
        var prompt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddTemplateDialog = false },
            title = { Text("Nueva plantilla rápida") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre corto") }, singleLine = true)
                    OutlinedTextField(value = prompt, onValueChange = { prompt = it }, label = { Text("Instrucción") }, minLines = 2)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addQuickTemplate(name, prompt)
                    showAddTemplateDialog = false
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showAddTemplateDialog = false }) { Text("Cancelar") }
            },
        )
    }
    if (showStudyDialog) {
        StudyDocsDialog(
            documents = state.documents,
            initialSelection = viewModel.repo.getStudyDocs(contact.file),
            initialMix = viewModel.repo.getStudyMix(contact.file),
            initialFrom = viewModel.repo.getStudyFrom(contact.file),
            initialTo = viewModel.repo.getStudyTo(contact.file),
            onDismiss = { showStudyDialog = false },
            onSave = { docs, mix, from, to, prompt ->
                showStudyDialog = false
                if (!contact.isStudyMode) viewModel.toggleStudyMode(contact)
                viewModel.setStudySelection(contact, docs, mix, from, to)
                if (prompt != null) viewModel.sendMessage(contact.copy(isStudyMode = true), prompt)
            },
        )
    }
    if (showPinnedNoteDialog) {
        var noteText by remember(state.pinnedChatNote) { mutableStateOf(state.pinnedChatNote) }
        AlertDialog(
            onDismissRequest = { showPinnedNoteDialog = false },
            title = { Text("Nota fijada en ${contact.name}") },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it.take(240) },
                    label = { Text("Recordatorio o regla rápida (máx. 240)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setPinnedChatNote(contact, noteText)
                    showPinnedNoteDialog = false
                }) { Text("Guardar") }
            },
            dismissButton = {
                Row {
                    if (state.pinnedChatNote.isNotBlank()) {
                        TextButton(onClick = {
                            viewModel.setPinnedChatNote(contact, "")
                            showPinnedNoteDialog = false
                        }) { Text("Quitar", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = { showPinnedNoteDialog = false }) { Text("Cancelar") }
                }
            },
        )
    }
}

