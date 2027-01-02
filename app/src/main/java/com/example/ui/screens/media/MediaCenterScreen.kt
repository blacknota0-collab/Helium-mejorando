package com.example.ui.screens.media

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PermMedia
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.example.data.files.FileManagerEngine
import com.example.data.files.ManagedEntry
import com.example.data.security.NetworkShield
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.ExplorerSource
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TeleDriveDatabase
import com.example.data.teledrive.TeleDriveFileDedup
import com.example.data.teledrive.TeleDriveFileOpener
import com.example.data.teledrive.TeleDriveSearchMatcher
import com.example.data.teledrive.TeleDriveValidators
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.MediaCenterTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MediaSourceFilter(val label: String) {
    ALL("Todo"),
    LOCAL("Local"),
    CLOUD("Nube"),
}

private data class UnifiedMediaRow(
    val explorer: ExplorerFileItem,
    val localEntry: ManagedEntry? = null,
) {
    val id: String get() = explorer.id
    val category: ExplorerFileCategory get() = explorer.category
    val isCloud: Boolean get() = explorer.source == ExplorerSource.TELEDRIVE
    val isReadyLocally: Boolean get() = explorer.localPath.isNotBlank() && File(explorer.localPath).exists()
}

private data class ActiveVideoPlayback(
    val title: String,
    val uri: Uri,
    val item: ExplorerFileItem? = null,
)

/**
 * Minimalist unified media center built from scratch for images, videos, and music
 * across local storage and TeleDrive cloud cache.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaCenterScreen(
    initialTab: MediaCenterTab = MediaCenterTab.ALL,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val extra = LocalChatColors.current
    val scope = rememberCoroutineScope()
    val dao = remember { TeleDriveDatabase.getInstance(context.applicationContext).teleDriveDao() }
    val cloudRecent by dao.observeAllRecentCachedFiles(300).collectAsState(initial = emptyList())
    val cloudFolders by dao.observeFolders().collectAsState(initial = emptyList())
    val folderNames = remember(cloudFolders) { cloudFolders.associate { it.chatId to it.title } }

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var sourceFilter by remember { mutableStateOf(MediaSourceFilter.ALL) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isGridView by remember { mutableStateOf(initialTab != MediaCenterTab.MUSIC) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var localItems by remember { mutableStateOf<List<UnifiedMediaRow>>(emptyList()) }

    var downloadingId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableIntStateOf(0) }
    var openMenuId by remember { mutableStateOf<String?>(null) }
    var overflowMenuOpen by remember { mutableStateOf(false) }

    var imageViewerStart by remember { mutableStateOf<Int?>(null) }
    var activeVideo by remember { mutableStateOf<ActiveVideoPlayback?>(null) }
    var showMusicSheet by remember { mutableStateOf(false) }
    var showStreamDialog by remember { mutableStateOf(false) }
    var propertiesItem by remember { mutableStateOf<UnifiedMediaRow?>(null) }
    var pendingDelete by remember { mutableStateOf<UnifiedMediaRow?>(null) }

    var shuffleEnabled by remember { mutableStateOf(false) }
    var repeatMode by remember { mutableStateOf(NeriRepeatMode.OFF) }
    var playbackSpeed by remember { mutableFloatStateOf(NeriPlayerPrefs.loadSpeed(context)) }
    val currentTrack by NeriPlayback.track
    val isPlaying by NeriPlayback.isPlaying

    BackHandler {
        when {
            imageViewerStart != null -> imageViewerStart = null
            activeVideo != null -> activeVideo = null
            showMusicSheet -> showMusicSheet = false
            searchOpen && searchQuery.isNotEmpty() -> searchQuery = ""
            searchOpen -> searchOpen = false
            else -> onBack()
        }
    }

    LaunchedEffect(refreshTick) {
        localItems = withContext(Dispatchers.IO) {
            FileManagerEngine.collectAllLocalFiles(context.applicationContext, showHidden = false)
                .mapNotNull { entry ->
                    val cat = ExplorerFileCategory.classify(entry.name, entry.mimeType)
                    if (cat != ExplorerFileCategory.PHOTO &&
                        cat != ExplorerFileCategory.VIDEO &&
                        cat != ExplorerFileCategory.AUDIO
                    ) return@mapNotNull null
                    UnifiedMediaRow(
                        explorer = ExplorerFileItem(
                            id = "loc_${entry.id}",
                            source = ExplorerSource.APP_LOCAL,
                            fileName = entry.name,
                            mimeType = entry.mimeType,
                            sizeBytes = entry.sizeBytes,
                            dateMs = entry.dateMs,
                            folderPath = entry.parentPath,
                            category = cat,
                            localPath = entry.path,
                            isDownloaded = true,
                            thumbnailLocalPath = entry.thumbnailPath.ifBlank {
                                if (cat == ExplorerFileCategory.PHOTO) entry.path else ""
                            },
                            originLabel = entry.originLabel.ifBlank { "Local" },
                        ),
                        localEntry = entry,
                    )
                }
        }
    }

    val cloudItems = remember(cloudRecent, folderNames) {
        val raw = cloudRecent.mapNotNull { row ->
            val cat = ExplorerFileCategory.classify(row.fileName, row.mimeType)
            if (cat != ExplorerFileCategory.PHOTO &&
                cat != ExplorerFileCategory.VIDEO &&
                cat != ExplorerFileCategory.AUDIO
            ) return@mapNotNull null
            val ready = row.localPath.isNotBlank() && File(row.localPath).exists()
            ExplorerFileItem(
                id = row.id,
                source = ExplorerSource.TELEDRIVE,
                chatId = row.chatId,
                messageId = row.messageId,
                fileId = row.fileId,
                fileName = row.fileName,
                mimeType = row.mimeType,
                sizeBytes = row.sizeBytes,
                dateMs = row.dateMs,
                caption = row.caption,
                folderPath = row.folderPath,
                category = cat,
                localPath = row.localPath,
                isDownloaded = ready || row.isDownloaded,
                thumbnailLocalPath = row.thumbnailLocalPath,
                originLabel = folderNames[row.chatId] ?: "TeleDrive",
            )
        }
        TeleDriveFileDedup.deduplicate(raw).map { UnifiedMediaRow(explorer = it) }
    }

    val visibleItems = remember(localItems, cloudItems, activeTab, sourceFilter, searchQuery) {
        (cloudItems + localItems)
            .filter { row ->
                val matchesTab = when (activeTab) {
                    MediaCenterTab.ALL -> true
                    MediaCenterTab.IMAGES -> row.category == ExplorerFileCategory.PHOTO
                    MediaCenterTab.VIDEOS -> row.category == ExplorerFileCategory.VIDEO
                    MediaCenterTab.MUSIC -> row.category == ExplorerFileCategory.AUDIO
                }
                val matchesSource = when (sourceFilter) {
                    MediaSourceFilter.ALL -> true
                    MediaSourceFilter.LOCAL -> !row.isCloud
                    MediaSourceFilter.CLOUD -> row.isCloud
                }
                matchesTab && matchesSource && TeleDriveSearchMatcher.matches(row.explorer, searchQuery)
            }
            .sortedByDescending { it.explorer.dateMs }
    }

    val imageQueue = remember(visibleItems) {
        visibleItems.filter { it.category == ExplorerFileCategory.PHOTO && it.isReadyLocally }.map { it.explorer }
    }

    val musicQueue = remember(visibleItems) {
        visibleItems.filter { it.category == ExplorerFileCategory.AUDIO }.map { row ->
            val exp = row.explorer
            val (artist, title) = NeriPlayerPrefs.parseArtistAndTitle(
                exp.fileName,
                exp.originLabel.ifBlank { if (row.isCloud) "TeleDrive" else "Local" },
            )
            NeriTrack(
                id = exp.id,
                title = title,
                artist = artist,
                fileName = exp.fileName,
                sizeBytes = exp.sizeBytes,
                mimeType = exp.mimeType,
                dateMs = exp.dateMs,
                localPath = exp.localPath,
                isCloud = row.isCloud,
                isDownloaded = row.isReadyLocally,
                fileId = exp.fileId,
                chatId = exp.chatId,
                originLabel = exp.originLabel,
                coverPath = exp.thumbnailLocalPath,
            )
        }
    }

    fun playMusicTrack(track: NeriTrack) {
        val localFile = File(track.localPath)
        if (!localFile.exists()) {
            Toast.makeText(context, "Descargando audio primero…", Toast.LENGTH_SHORT).show()
            return
        }
        val player = NeriPlayback.player(context)
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(localFile)))
        player.prepare()
        player.play()
        NeriPlayback.track.value = track
        NeriPlayback.lyrics.value = emptyList()
        showMusicSheet = true
    }

    fun skipMusic(delta: Int) {
        if (musicQueue.isEmpty()) return
        val ready = musicQueue.filter { it.localPath.isNotBlank() && File(it.localPath).exists() }
        if (ready.isEmpty()) return
        val currentIdx = ready.indexOfFirst { it.id == currentTrack?.id }
        val nextIdx = when {
            shuffleEnabled && ready.size > 1 -> {
                val candidates = ready.indices.filter { it != currentIdx }
                candidates.random()
            }
            currentIdx < 0 -> 0
            else -> (currentIdx + delta + ready.size) % ready.size
        }
        playMusicTrack(ready[nextIdx])
    }

    DisposableEffect(musicQueue, repeatMode, shuffleEnabled) {
        val player = NeriPlayback.player(context)
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    when (repeatMode) {
                        NeriRepeatMode.ONE -> {
                            player.seekTo(0L)
                            player.play()
                        }
                        NeriRepeatMode.ALL -> skipMusic(1)
                        NeriRepeatMode.OFF -> {
                            val idx = musicQueue.indexOfFirst { it.id == currentTrack?.id }
                            if (idx >= 0 && idx < musicQueue.lastIndex) skipMusic(1)
                        }
                    }
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    fun downloadIfNeeded(item: UnifiedMediaRow, onReady: (ExplorerFileItem) -> Unit) {
        if (item.isReadyLocally) {
            onReady(item.explorer)
            return
        }
        if (item.explorer.fileId == 0) {
            Toast.makeText(context, "Archivo aún no disponible en nube.", Toast.LENGTH_SHORT).show()
            return
        }
        if (downloadingId != null) {
            Toast.makeText(context, "Espera a que termine la descarga actual.", Toast.LENGTH_SHORT).show()
            return
        }
        downloadingId = item.id
        downloadProgress = 0
        scope.launch {
            val res = TdLibClientManager.shared.downloadFile(
                fileId = item.explorer.fileId,
                onProgress = { pct -> downloadProgress = pct },
            )
            downloadingId = null
            res.onSuccess { localPath ->
                withContext(Dispatchers.IO) {
                    dao.markCachedFileDownloaded(item.explorer.id, localPath)
                }
                onReady(item.explorer.copy(localPath = localPath, isDownloaded = true))
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    NetworkShield.scrubSensitiveTokens(err.message ?: "No se pudo descargar."),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun openItem(item: UnifiedMediaRow) {
        downloadIfNeeded(item) { ready ->
            when (ready.category) {
                ExplorerFileCategory.PHOTO -> {
                    val idx = imageQueue.indexOfFirst { it.id == ready.id }
                    if (idx >= 0) {
                        imageViewerStart = idx
                    } else {
                        TeleDriveFileOpener.openExternal(context, ready)
                    }
                }
                ExplorerFileCategory.VIDEO -> {
                    activeVideo = ActiveVideoPlayback(
                        title = ready.fileName,
                        uri = Uri.fromFile(File(ready.localPath)),
                        item = ready,
                    )
                }
                ExplorerFileCategory.AUDIO -> {
                    val track = musicQueue.firstOrNull { it.id == ready.id }?.copy(localPath = ready.localPath, isDownloaded = true)
                        ?: run {
                            val (artist, title) = NeriPlayerPrefs.parseArtistAndTitle(ready.fileName, ready.originLabel.ifBlank { "Local" })
                            NeriTrack(
                                id = ready.id,
                                title = title,
                                artist = artist,
                                fileName = ready.fileName,
                                sizeBytes = ready.sizeBytes,
                                mimeType = ready.mimeType,
                                dateMs = ready.dateMs,
                                localPath = ready.localPath,
                                isCloud = ready.source == ExplorerSource.TELEDRIVE,
                                isDownloaded = true,
                            )
                        }
                    playMusicTrack(track)
                }
                else -> Unit
            }
        }
    }

    fun asManagedEntry(exp: ExplorerFileItem): ManagedEntry = ManagedEntry(
        id = exp.id,
        name = exp.fileName,
        path = exp.localPath,
        parentPath = exp.folderPath,
        isDirectory = false,
        sizeBytes = exp.sizeBytes,
        dateMs = exp.dateMs,
        mimeType = exp.mimeType,
        isCloud = exp.source == ExplorerSource.TELEDRIVE,
        isDownloaded = exp.isDownloaded,
        originLabel = exp.originLabel,
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("media_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                title = {
                    Column {
                        Text("Media", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${visibleItems.size} elementos",
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.mutedText,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { searchOpen = !searchOpen; if (!searchOpen) searchQuery = "" },
                        modifier = Modifier.testTag("media_search_toggle"),
                    ) {
                        Icon(if (searchOpen) Icons.Outlined.Close else Icons.Outlined.Search, contentDescription = "Buscar media")
                    }
                    IconButton(
                        onClick = { isGridView = !isGridView },
                        modifier = Modifier.testTag("media_layout_toggle"),
                    ) {
                        Icon(
                            if (isGridView) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                            contentDescription = if (isGridView) "Lista" else "Cuadrícula",
                        )
                    }
                    IconButton(onClick = { refreshTick++ }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Actualizar")
                    }
                    Box {
                        IconButton(onClick = { overflowMenuOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "Más opciones")
                        }
                        DropdownMenu(expanded = overflowMenuOpen, onDismissRequest = { overflowMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Reproducir enlace HTTPS") },
                                leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                                onClick = { overflowMenuOpen = false; showStreamDialog = true },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            currentTrack?.let { track ->
                Surface(
                    tonalElevation = 3.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, extra.border)
                        .clickable { showMusicSheet = true },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(extra.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = extra.accent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, style = MaterialTheme.typography.labelSmall, color = extra.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { NeriPlayback.toggle() }) {
                            Icon(
                                if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it.take(64) },
                    placeholder = { Text("Buscar foto, video o canción…") },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Limpiar")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("media_search_input"),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MediaCenterTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = {
                            activeTab = tab
                            if (tab == MediaCenterTab.MUSIC) isGridView = false
                        },
                        label = { Text(tab.label, maxLines = 1) },
                        modifier = Modifier.testTag("media_tab_${tab.name.lowercase(Locale.ROOT)}"),
                    )
                }
                Spacer(Modifier.width(4.dp))
                MediaSourceFilter.entries.forEach { src ->
                    if (src != MediaSourceFilter.ALL || sourceFilter != MediaSourceFilter.ALL) {
                        FilterChip(
                            selected = sourceFilter == src,
                            onClick = {
                                sourceFilter = if (sourceFilter == src) MediaSourceFilter.ALL else src
                            },
                            label = { Text(src.label, maxLines = 1) },
                        )
                    }
                }
            }

            if (downloadingId != null) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text("Descargando de TeleDrive… $downloadProgress%", style = MaterialTheme.typography.labelSmall, color = extra.accent)
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(progress = { downloadProgress.coerceIn(0, 100) / 100f }, modifier = Modifier.fillMaxWidth())
                }
            }

            if (visibleItems.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Outlined.PermMedia,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp),
                            tint = extra.mutedText.copy(alpha = 0.6f),
                        )
                        Text("Sin archivos multimedia", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Tus imágenes, videos y música locales o de TeleDrive aparecerán aquí.",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.mutedText,
                        )
                    }
                }
            } else if (isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(visibleItems, key = { it.id }) { item ->
                        MediaGridTile(
                            item = item,
                            menuExpanded = openMenuId == item.id,
                            onOpen = { openItem(item) },
                            onToggleMenu = { openMenuId = if (openMenuId == item.id) null else item.id },
                            onDismissMenu = { openMenuId = null },
                            menuContent = {
                                MediaItemMenu(
                                    item = item,
                                    onDismiss = { openMenuId = null },
                                    onOpen = { openItem(item) },
                                    onSaveToGallery = {
                                        downloadIfNeeded(item) { ready ->
                                            scope.launch {
                                                FileManagerEngine.saveToGallery(context.applicationContext, asManagedEntry(ready))
                                                    .onSuccess { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                                                    .onFailure { Toast.makeText(context, it.message ?: "Error al guardar.", Toast.LENGTH_SHORT).show() }
                                            }
                                        }
                                    },
                                    onShare = {
                                        downloadIfNeeded(item) { ready ->
                                            TeleDriveFileOpener.share(context, ready)
                                                .onFailure { Toast.makeText(context, it.message ?: "Error al compartir.", Toast.LENGTH_SHORT).show() }
                                        }
                                    },
                                    onOpenExternal = {
                                        downloadIfNeeded(item) { ready ->
                                            TeleDriveFileOpener.openExternal(context, ready)
                                                .onFailure { Toast.makeText(context, it.message ?: "Sin app compatible.", Toast.LENGTH_SHORT).show() }
                                        }
                                    },
                                    onProperties = { propertiesItem = item },
                                    onDelete = { pendingDelete = item },
                                )
                            },
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(visibleItems, key = { it.id }) { item ->
                        MediaListTile(
                            item = item,
                            isActiveAudio = currentTrack?.id == item.id,
                            isPlaying = isPlaying,
                            menuExpanded = openMenuId == item.id,
                            onOpen = { openItem(item) },
                            onToggleMenu = { openMenuId = if (openMenuId == item.id) null else item.id },
                            onDismissMenu = { openMenuId = null },
                            menuContent = {
                                MediaItemMenu(
                                    item = item,
                                    onDismiss = { openMenuId = null },
                                    onOpen = { openItem(item) },
                                    onSaveToGallery = {
                                        downloadIfNeeded(item) { ready ->
                                            scope.launch {
                                                FileManagerEngine.saveToGallery(context.applicationContext, asManagedEntry(ready))
                                                    .onSuccess { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                                                    .onFailure { Toast.makeText(context, it.message ?: "Error al guardar.", Toast.LENGTH_SHORT).show() }
                                            }
                                        }
                                    },
                                    onShare = {
                                        downloadIfNeeded(item) { ready ->
                                            TeleDriveFileOpener.share(context, ready)
                                                .onFailure { Toast.makeText(context, it.message ?: "Error al compartir.", Toast.LENGTH_SHORT).show() }
                                        }
                                    },
                                    onOpenExternal = {
                                        downloadIfNeeded(item) { ready ->
                                            TeleDriveFileOpener.openExternal(context, ready)
                                                .onFailure { Toast.makeText(context, it.message ?: "Sin app compatible.", Toast.LENGTH_SHORT).show() }
                                        }
                                    },
                                    onProperties = { propertiesItem = item },
                                    onDelete = { pendingDelete = item },
                                )
                            },
                        )
                        HorizontalDivider(color = extra.border.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }

    imageViewerStart?.let { startIdx ->
        MediaImageViewerDialog(
            items = imageQueue,
            initialIndex = startIdx,
            onDismiss = { imageViewerStart = null },
            onShare = { TeleDriveFileOpener.share(context, it) },
            onSaveToGallery = { item ->
                scope.launch {
                    FileManagerEngine.saveToGallery(context.applicationContext, asManagedEntry(item))
                        .onSuccess { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, it.message ?: "Error al guardar.", Toast.LENGTH_SHORT).show() }
                }
            },
            onOpenExternal = { TeleDriveFileOpener.openExternal(context, it) },
        )
    }

    activeVideo?.let { video ->
        MediaVideoPlayerDialog(
            title = video.title,
            videoUri = video.uri,
            onDismiss = { activeVideo = null },
            onShare = video.item?.let { item -> { TeleDriveFileOpener.share(context, item) } },
            onOpenExternal = video.item?.let { item -> { TeleDriveFileOpener.openExternal(context, item) } },
        )
    }

    if (showMusicSheet && currentTrack != null) {
        MediaMusicPlayerSheet(
            queue = musicQueue,
            currentTrack = currentTrack!!,
            isPlaying = isPlaying,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            speed = playbackSpeed,
            onDismiss = { showMusicSheet = false },
            onTogglePlay = { NeriPlayback.toggle() },
            onPrevious = { skipMusic(-1) },
            onNext = { skipMusic(1) },
            onToggleShuffle = { shuffleEnabled = !shuffleEnabled },
            onCycleRepeat = {
                repeatMode = when (repeatMode) {
                    NeriRepeatMode.OFF -> NeriRepeatMode.ALL
                    NeriRepeatMode.ALL -> NeriRepeatMode.ONE
                    NeriRepeatMode.ONE -> NeriRepeatMode.OFF
                }
            },
            onChangeSpeed = { playbackSpeed = it },
            onSelectTrack = { playMusicTrack(it) },
        )
    }

    if (showStreamDialog) {
        var urlInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showStreamDialog = false },
            title = { Text("Abrir enlace HTTPS") },
            text = {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it.trim() },
                    label = { Text("URL directa (.mp4, .m3u8, .mp3)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = urlInput.trim()
                        if (trimmed.startsWith("https://", ignoreCase = true)) {
                            showStreamDialog = false
                            activeVideo = ActiveVideoPlayback(
                                title = Uri.parse(trimmed).lastPathSegment ?: "Stream HTTPS",
                                uri = Uri.parse(trimmed),
                            )
                        } else {
                            Toast.makeText(context, "Solo se admiten enlaces HTTPS.", Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text("Reproducir") }
            },
            dismissButton = { TextButton(onClick = { showStreamDialog = false }) { Text("Cancelar") } },
        )
    }

    propertiesItem?.let { item ->
        val exp = item.explorer
        val dateStr = remember(exp.dateMs) {
            if (exp.dateMs > 0L) SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(exp.dateMs)) else "—"
        }
        AlertDialog(
            onDismissRequest = { propertiesItem = null },
            title = { Text(exp.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tipo: ${exp.category.label} (${exp.mimeType})", style = MaterialTheme.typography.bodySmall)
                    Text("Tamaño: ${TeleDriveValidators.formatBytes(exp.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                    Text("Origen: ${exp.originLabel.ifBlank { exp.source.label }}", style = MaterialTheme.typography.bodySmall)
                    Text("Fecha: $dateStr", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Estado: ${if (item.isReadyLocally) "Disponible sin conexión" else "En la nube (TeleDrive)"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { propertiesItem = null }) { Text("Cerrar") } },
        )
    }

    pendingDelete?.let { target ->
        val entry = target.localEntry
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Eliminar archivo local") },
            text = { Text("¿Eliminar «${target.explorer.fileName}» de la memoria local?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        if (entry != null) {
                            scope.launch {
                                FileManagerEngine.deleteEntries(context.applicationContext, listOf(entry))
                                    .onSuccess {
                                        Toast.makeText(context, "Eliminado.", Toast.LENGTH_SHORT).show()
                                        refreshTick++
                                    }
                                    .onFailure {
                                        Toast.makeText(context, it.message ?: "No se pudo eliminar.", Toast.LENGTH_SHORT).show()
                                    }
                            }
                        }
                    },
                ) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun MediaGridTile(
    item: UnifiedMediaRow,
    menuExpanded: Boolean,
    onOpen: () -> Unit,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    menuContent: @Composable () -> Unit,
) {
    val thumbPath = item.explorer.thumbnailLocalPath.ifBlank {
        if (item.isReadyLocally && item.category == ExplorerFileCategory.PHOTO) item.explorer.localPath else ""
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (thumbPath.isNotBlank() && File(thumbPath).exists()) {
                AsyncImage(
                    model = File(thumbPath),
                    contentDescription = item.explorer.fileName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        when (item.category) {
                            ExplorerFileCategory.VIDEO -> Icons.Outlined.Videocam
                            ExplorerFileCategory.AUDIO -> Icons.Outlined.MusicNote
                            else -> Icons.Outlined.Image
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }

            if (item.category == ExplorerFileCategory.VIDEO) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier.align(Alignment.Center).size(42.dp),
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = "Reproducir", tint = Color.White, modifier = Modifier.padding(9.dp))
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        when {
                            item.isCloud && item.isReadyLocally -> Icons.Outlined.CloudDone
                            item.isCloud -> Icons.Outlined.Cloud
                            item.category == ExplorerFileCategory.AUDIO -> Icons.Outlined.MusicNote
                            item.category == ExplorerFileCategory.VIDEO -> Icons.Outlined.Videocam
                            else -> Icons.Outlined.Image
                        },
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = item.explorer.fileName,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = onToggleMenu) {
                    Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = "Opciones",
                            tint = Color.White,
                            modifier = Modifier.padding(4.dp).size(18.dp),
                        )
                    }
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = onDismissMenu) {
                    menuContent()
                }
            }
        }
    }
}

@Composable
private fun MediaListTile(
    item: UnifiedMediaRow,
    isActiveAudio: Boolean,
    isPlaying: Boolean,
    menuExpanded: Boolean,
    onOpen: () -> Unit,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    menuContent: @Composable () -> Unit,
) {
    val extra = LocalChatColors.current
    val thumbPath = item.explorer.thumbnailLocalPath.ifBlank {
        if (item.isReadyLocally && item.category == ExplorerFileCategory.PHOTO) item.explorer.localPath else ""
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isActiveAudio) extra.accentSoft.copy(alpha = 0.45f) else Color.Transparent)
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isActiveAudio) extra.accentSoft else MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbPath.isNotBlank() && File(thumbPath).exists()) {
                AsyncImage(
                    model = File(thumbPath),
                    contentDescription = item.explorer.fileName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    when {
                        isActiveAudio && isPlaying -> Icons.Outlined.Pause
                        item.category == ExplorerFileCategory.VIDEO -> Icons.Outlined.Videocam
                        item.category == ExplorerFileCategory.AUDIO -> Icons.Outlined.MusicNote
                        else -> Icons.Outlined.Image
                    },
                    contentDescription = null,
                    tint = if (isActiveAudio) extra.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.explorer.fileName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${TeleDriveValidators.formatBytes(item.explorer.sizeBytes)} · ${item.explorer.originLabel.ifBlank { item.explorer.source.label }}" +
                    if (item.isCloud && !item.isReadyLocally) " · Nube" else "",
                style = MaterialTheme.typography.labelSmall,
                color = extra.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            IconButton(onClick = onToggleMenu) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "Opciones")
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = onDismissMenu) {
                menuContent()
            }
        }
    }
}

@Composable
private fun MediaItemMenu(
    item: UnifiedMediaRow,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onSaveToGallery: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(if (item.category == ExplorerFileCategory.PHOTO) "Ver" else "Reproducir") },
        leadingIcon = { Icon(if (item.category == ExplorerFileCategory.PHOTO) Icons.Outlined.Image else Icons.Outlined.PlayArrow, contentDescription = null) },
        onClick = { onDismiss(); onOpen() },
    )
    if (item.category != ExplorerFileCategory.AUDIO) {
        DropdownMenuItem(
            text = { Text("Guardar en galería") },
            leadingIcon = { Icon(Icons.Outlined.SaveAlt, contentDescription = null) },
            onClick = { onDismiss(); onSaveToGallery() },
        )
    }
    DropdownMenuItem(
        text = { Text("Compartir") },
        leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
        onClick = { onDismiss(); onShare() },
    )
    DropdownMenuItem(
        text = { Text("Abrir con…") },
        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
        onClick = { onDismiss(); onOpenExternal() },
    )
    DropdownMenuItem(
        text = { Text("Propiedades") },
        leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
        onClick = { onDismiss(); onProperties() },
    )
    if (item.localEntry != null && !item.localEntry.readOnly) {
        DropdownMenuItem(
            text = { Text("Eliminar local", color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); onDelete() },
        )
    }
}
