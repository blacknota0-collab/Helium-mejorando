package com.example.ui.screens.media

import android.media.audiofx.Equalizer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.files.FileManagerEngine
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.ExplorerSource
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TeleDriveDatabase
import com.example.data.teledrive.TeleDriveFileDedup
import com.example.data.teledrive.TeleDriveValidators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

private val neriAudioExts = setOf("mp3", "m4a", "flac", "wav", "ogg", "opus", "aac", "wma", "amr")

/**
 * Native Android Media3 ExoPlayer music hub inspired by NeriPlayer:
 * plays audio files from both app-local storage and TeleDrive (deduplicated via
 * [TeleDriveFileDedup]) with LRC lyrics, native Equalizer, playback speed, sleep timer,
 * favorites, playlists, shuffle/repeat, and a persistent mini-player bar.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeriPlayerScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { TeleDriveDatabase.getInstance(context).teleDriveDao() }
    val cloudRecent by dao.observeAllRecentCachedFiles(200).collectAsState(initial = emptyList())
    val cloudFolders by dao.observeFolders().collectAsState(initial = emptyList())
    val folderNames = remember(cloudFolders) { cloudFolders.associate { it.chatId to it.title } }

    var sourceFilter by remember { mutableStateOf(NeriSourceFilter.ALL) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var favorites by remember { mutableStateOf(NeriPlayerPrefs.loadFavorites(context)) }
    var playlists by remember { mutableStateOf(NeriPlayerPrefs.loadPlaylists(context)) }
    var activePlaylistId by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var localTracks by remember { mutableStateOf<List<NeriTrack>>(emptyList()) }
    var downloadingTrackId by remember { mutableStateOf<String?>(null) }

    var currentTrack by remember { mutableStateOf<NeriTrack?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var shuffleEnabled by remember { mutableStateOf(false) }
    var repeatMode by remember { mutableStateOf(NeriRepeatMode.OFF) }
    var speed by remember { mutableStateOf(NeriPlayerPrefs.loadSpeed(context)) }
    var sleepMinutesLeft by remember { mutableStateOf<Int?>(null) }
    var lyrics by remember { mutableStateOf<List<LyricLine>>(emptyList()) }

    var showNowPlaying by remember { mutableStateOf(false) }
    var showEq by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showNewPlaylist by remember { mutableStateOf(false) }
    var openMenuTrackId by remember { mutableStateOf<String?>(null) }

    val eqBandLabels = remember { mutableStateListOf<String>() }
    val eqBandGains = remember { mutableStateListOf<Float>() }
    var nativeEq by remember { mutableStateOf<Equalizer?>(null) }

    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            playbackParameters = PlaybackParameters(speed)
        }
    }

    // Bind ExoPlayer lifecycle & listeners cleanly.
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    durationMs = player.duration.coerceAtLeast(0L)
                    if (nativeEq == null && player.audioSessionId != 0) {
                        runCatching {
                            val eq = Equalizer(0, player.audioSessionId).apply { enabled = true }
                            nativeEq = eq
                            eqBandLabels.clear()
                            eqBandGains.clear()
                            for (b in 0 until eq.numberOfBands) {
                                val hz = eq.getCenterFreq(b.toShort()) / 1000
                                eqBandLabels += if (hz >= 1000) "${hz / 1000}kHz" else "${hz}Hz"
                                eqBandGains += eq.getBandLevel(b.toShort()) / 100f
                            }
                        }
                    }
                }
            }
        }
        player.addListener(listener)
        onDispose {
            runCatching { nativeEq?.release() }
            player.removeListener(listener)
            player.release()
        }
    }

    // Poll playback position smoothly only while playing.
    LaunchedEffect(isPlaying, player) {
        while (isPlaying) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.coerceAtLeast(0L)
            delay(350L)
        }
    }

    // Sleep timer countdown.
    LaunchedEffect(sleepMinutesLeft) {
        val mins = sleepMinutesLeft ?: return@LaunchedEffect
        if (mins <= 0) {
            player.pause()
            sleepMinutesLeft = null
            Toast.makeText(context, "Reproducción detenida por temporizador.", Toast.LENGTH_SHORT).show()
            return@LaunchedEffect
        }
        delay(60_000L)
        sleepMinutesLeft = mins - 1
    }

    // Load local audio files safely from app-owned directories (zero broad permissions).
    LaunchedEffect(refreshTick) {
        localTracks = withContext(Dispatchers.IO) {
            FileManagerEngine.collectAllLocalFiles(context, showHidden = false)
                .filter { entry ->
                    val ext = entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    entry.mimeType.startsWith("audio/", true) || ext in neriAudioExts
                }
                .map { entry ->
                    val (artist, title) = NeriPlayerPrefs.parseArtistAndTitle(entry.name, entry.originLabel.ifBlank { "App local" })
                    NeriTrack(
                        id = entry.id,
                        title = title,
                        artist = artist,
                        fileName = entry.name,
                        sizeBytes = entry.sizeBytes,
                        mimeType = entry.mimeType,
                        dateMs = entry.dateMs,
                        localPath = entry.path,
                        isCloud = false,
                        isDownloaded = true,
                        originLabel = entry.originLabel,
                    )
                }
        }
    }

    // Deduplicated TeleDrive audio library.
    val cloudTracks = remember(cloudRecent, folderNames) {
        val rawExplorer = cloudRecent.filter { row ->
            val ext = row.fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            row.mimeType.startsWith("audio/", true) || ext in neriAudioExts
        }.map { row ->
            val ok = row.isDownloaded && row.localPath.isNotBlank() && File(row.localPath).exists()
            ExplorerFileItem(
                id = row.id,
                source = ExplorerSource.TELEDRIVE,
                chatId = row.chatId,
                messageId = row.messageId,
                fileId = row.fileId,
                fileName = row.fileName,
                mimeType = row.mimeType,
                sizeBytes = row.sizeBytes,
                dateMs = row.dateMs.takeIf { it > 0L } ?: row.cachedAtMs,
                category = ExplorerFileCategory.AUDIO,
                localPath = if (ok) row.localPath else "",
                isDownloaded = ok,
                thumbnailLocalPath = row.thumbnailLocalPath,
                originLabel = folderNames[row.chatId] ?: "TeleDrive",
            )
        }
        TeleDriveFileDedup.deduplicate(rawExplorer).map { item ->
            val cleanName = TeleDriveFileDedup.cleanDisplayName(item.fileName)
            val (artist, title) = NeriPlayerPrefs.parseArtistAndTitle(cleanName, item.originLabel.ifBlank { "TeleDrive" })
            NeriTrack(
                id = item.id,
                title = title,
                artist = artist,
                fileName = cleanName,
                sizeBytes = item.sizeBytes,
                mimeType = item.mimeType,
                dateMs = item.dateMs,
                localPath = item.localPath,
                isCloud = true,
                isDownloaded = item.isDownloaded,
                fileId = item.fileId,
                chatId = item.chatId,
                originLabel = item.originLabel,
                coverPath = item.thumbnailLocalPath,
            )
        }
    }

    val allTracks = remember(localTracks, cloudTracks) {
        (cloudTracks + localTracks).sortedByDescending { it.dateMs }
    }

    val visibleTracks = remember(allTracks, sourceFilter, activePlaylistId, playlists, favorites, searchQuery) {
        val base = when {
            activePlaylistId != null -> {
                val pl = playlists.firstOrNull { it.id == activePlaylistId }
                if (pl != null) allTracks.filter { it.id in pl.trackIds } else emptyList()
            }
            sourceFilter == NeriSourceFilter.LOCAL -> allTracks.filter { !it.isCloud }
            sourceFilter == NeriSourceFilter.TELEDRIVE -> allTracks.filter { it.isCloud }
            sourceFilter == NeriSourceFilter.FAVORITES -> allTracks.filter { it.id in favorites }
            else -> allTracks
        }
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) base else base.filter {
            it.title.lowercase(Locale.ROOT).contains(q) ||
                it.artist.lowercase(Locale.ROOT).contains(q) ||
                it.fileName.lowercase(Locale.ROOT).contains(q)
        }
    }

    fun startLocalPlayback(track: NeriTrack, path: String) {
        val f = File(path)
        if (!f.exists()) {
            Toast.makeText(context, "Archivo de audio no disponible.", Toast.LENGTH_SHORT).show()
            return
        }
        currentTrack = track.copy(localPath = path, isDownloaded = true)
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(f)))
        player.playbackParameters = PlaybackParameters(speed)
        player.prepare()
        player.play()
        // Auto-load matching .lrc lyrics next to audio file if present.
        scope.launch {
            lyrics = withContext(Dispatchers.IO) {
                val lrcFile = File(f.parentFile, "${f.nameWithoutExtension}.lrc")
                if (lrcFile.exists() && lrcFile.length() < 256_000L) {
                    NeriPlayerPrefs.parseLrc(runCatching { lrcFile.readText(Charsets.UTF_8) }.getOrDefault(""))
                } else emptyList()
            }
        }
    }

    fun playTrack(track: NeriTrack) {
        if (track.isDownloaded && track.localPath.isNotBlank() && File(track.localPath).exists()) {
            startLocalPlayback(track, track.localPath)
        } else if (track.isCloud && track.fileId != 0) {
            downloadingTrackId = track.id
            scope.launch {
                TdLibClientManager.shared.downloadFile(track.fileId, priority = 28)
                    .onSuccess { localPath ->
                        downloadingTrackId = null
                        startLocalPlayback(track, localPath)
                    }
                    .onFailure {
                        downloadingTrackId = null
                        Toast.makeText(context, it.message ?: "Descarga no disponible.", Toast.LENGTH_SHORT).show()
                    }
            }
        } else {
            Toast.makeText(context, "Abre TeleDrive y actualiza el canal para descargar esta pista.", Toast.LENGTH_SHORT).show()
        }
    }

    fun playNextOrPrev(forward: Boolean) {
        if (visibleTracks.isEmpty()) return
        val curIdx = visibleTracks.indexOfFirst { it.id == currentTrack?.id }
        val nextTrack = when {
            repeatMode == NeriRepeatMode.ONE && curIdx >= 0 -> visibleTracks[curIdx]
            shuffleEnabled -> visibleTracks.random()
            forward -> visibleTracks[(curIdx + 1).mod(visibleTracks.size)]
            else -> visibleTracks[(curIdx - 1).mod(visibleTracks.size)]
        }
        playTrack(nextTrack)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("NeriPlayer", fontWeight = FontWeight.Bold)
                        Text(
                            "${allTracks.size} pistas · Local y TeleDrive",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("neri_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) searchQuery = "" }) {
                        Icon(if (searchOpen) Icons.Outlined.Close else Icons.Outlined.Search, contentDescription = "Buscar pista")
                    }
                    IconButton(onClick = { showEq = true }) {
                        Icon(Icons.Outlined.Equalizer, contentDescription = "Ecualizador nativo")
                    }
                    IconButton(onClick = { refreshTick++ }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Actualizar biblioteca")
                    }
                },
            )
        },
        bottomBar = {
            // Persistent NeriPlayer mini-player above gesture bar
            currentTrack?.let { tr ->
                Surface(
                    tonalElevation = 4.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .clickable { showNowPlaying = true }
                        .testTag("neri_mini_player"),
                ) {
                    Column {
                        val frac = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().height(2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tr.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                                Icon(if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, contentDescription = if (isPlaying) "Pausar" else "Reproducir")
                            }
                            IconButton(onClick = { playNextOrPrev(forward = true) }) {
                                Icon(Icons.Outlined.SkipNext, contentDescription = "Siguiente")
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp),
        ) {
            if (searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it.take(64) },
                    placeholder = { Text("Buscar canción o artista…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }

            // Source & Playlist chips
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeriSourceFilter.entries.forEach { src ->
                    FilterChip(
                        selected = activePlaylistId == null && sourceFilter == src,
                        onClick = { activePlaylistId = null; sourceFilter = src },
                        label = { Text(src.label) },
                    )
                }
                playlists.forEach { pl ->
                    FilterChip(
                        selected = activePlaylistId == pl.id,
                        onClick = { activePlaylistId = pl.id },
                        label = { Text("${pl.name} (${pl.trackIds.size})") },
                    )
                }
                IconButton(onClick = { showNewPlaylist = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = "Nueva lista de reproducción")
                }
            }

            if (downloadingTrackId != null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                Text("Descargando pista desde TeleDrive…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }

            if (visibleTracks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.MusicNote, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "No hay pistas de audio todavía.\nAgrega .mp3, .flac o .m4a en el Gestor de archivos o sincronízalos en TeleDrive.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(visibleTracks, key = { it.id }) { track ->
                        val isCur = track.id == currentTrack?.id
                        val isFav = track.id in favorites
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isCur) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { playTrack(track) },
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = when {
                                            isCur && isPlaying -> Icons.Outlined.Equalizer
                                            track.isCloud && !track.isDownloaded -> Icons.Outlined.CloudDownload
                                            else -> Icons.Outlined.MusicNote
                                        },
                                        contentDescription = null,
                                        tint = if (isCur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${track.artist} · ${TeleDriveValidators.formatBytes(track.sizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { favorites = NeriPlayerPrefs.toggleFavorite(context, track.id) }) {
                                    Icon(
                                        imageVector = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        contentDescription = "Favorito",
                                        tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Box {
                                    IconButton(onClick = { openMenuTrackId = track.id }) {
                                        Icon(Icons.Outlined.MoreVert, contentDescription = "Opciones de ${track.title}")
                                    }
                                    DropdownMenu(expanded = openMenuTrackId == track.id, onDismissRequest = { openMenuTrackId = null }) {
                                        DropdownMenuItem(
                                            text = { Text("Reproducir") },
                                            leadingIcon = { Icon(Icons.Outlined.PlayArrow, contentDescription = null) },
                                            onClick = { openMenuTrackId = null; playTrack(track) },
                                        )
                                        playlists.forEach { pl ->
                                            DropdownMenuItem(
                                                text = { Text("Añadir a «${pl.name}»") },
                                                leadingIcon = { Icon(Icons.Outlined.PlaylistAdd, contentDescription = null) },
                                                onClick = {
                                                    openMenuTrackId = null
                                                    playlists = playlists.map {
                                                        if (it.id == pl.id) it.copy(trackIds = (it.trackIds + track.id).distinct()) else it
                                                    }
                                                    NeriPlayerPrefs.savePlaylists(context, playlists)
                                                    Toast.makeText(context, "Añadida a ${pl.name}", Toast.LENGTH_SHORT).show()
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNowPlaying && currentTrack != null) {
        NeriNowPlayingDialog(
            track = currentTrack!!,
            isPlaying = isPlaying,
            isFavorite = currentTrack!!.id in favorites,
            positionMs = positionMs,
            durationMs = durationMs,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            speed = speed,
            sleepMinutesLeft = sleepMinutesLeft,
            lyrics = lyrics,
            onDismiss = { showNowPlaying = false },
            onTogglePlay = { if (player.isPlaying) player.pause() else player.play() },
            onSeek = { ms -> player.seekTo(ms); positionMs = ms },
            onPrev = { playNextOrPrev(forward = false) },
            onNext = { playNextOrPrev(forward = true) },
            onToggleFavorite = { favorites = NeriPlayerPrefs.toggleFavorite(context, currentTrack!!.id) },
            onToggleShuffle = { shuffleEnabled = !shuffleEnabled },
            onCycleRepeat = {
                repeatMode = NeriRepeatMode.entries[(repeatMode.ordinal + 1) % NeriRepeatMode.entries.size]
            },
            onOpenSpeed = { showSpeed = true },
            onOpenEq = { showEq = true },
            onOpenSleep = { showSleep = true },
            onOpenQueue = { showQueue = true },
        )
    }

    if (showEq) {
        NeriEqualizerDialog(
            bandsLabel = eqBandLabels,
            gainsDb = eqBandGains,
            onChangeBand = { idx, db ->
                eqBandGains[idx] = db
                runCatching { nativeEq?.setBandLevel(idx.toShort(), (db * 100f).toInt().toShort()) }
            },
            onReset = {
                for (i in eqBandGains.indices) {
                    eqBandGains[i] = 0f
                    runCatching { nativeEq?.setBandLevel(i.toShort(), 0) }
                }
            },
            onDismiss = { showEq = false },
        )
    }

    if (showSpeed) {
        NeriSpeedDialog(
            current = speed,
            onPick = { next ->
                speed = next
                NeriPlayerPrefs.saveSpeed(context, next)
                player.playbackParameters = PlaybackParameters(next)
            },
            onDismiss = { showSpeed = false },
        )
    }

    if (showSleep) {
        NeriSleepTimerDialog(activeMinutes = sleepMinutesLeft, onPick = { sleepMinutesLeft = it }, onDismiss = { showSleep = false })
    }

    if (showQueue) {
        NeriQueueDialog(queue = visibleTracks, currentTrackId = currentTrack?.id, onPlayTrack = { playTrack(it) }, onDismiss = { showQueue = false })
    }

    if (showNewPlaylist) {
        NeriCreatePlaylistDialog(
            onDismiss = { showNewPlaylist = false },
            onCreate = { name ->
                val pl = NeriPlaylist(id = UUID.randomUUID().toString().take(8), name = name, trackIds = emptyList())
                playlists = playlists + pl
                NeriPlayerPrefs.savePlaylists(context, playlists)
            },
        )
    }
}
