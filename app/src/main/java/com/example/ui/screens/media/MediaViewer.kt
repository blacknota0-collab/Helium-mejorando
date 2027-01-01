package com.example.ui.screens.media

import android.content.ComponentName
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.files.GalleryOrganizer
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.LocalAppFilesScanner
import com.example.data.teledrive.TeleDriveFileOpener
import com.example.service.AudioPlaybackService
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun rememberLocalMedia(category: ExplorerFileCategory, refresh: Boolean = true): State<List<ExplorerFileItem>?> {
    val context = LocalContext.current
    return produceState<List<ExplorerFileItem>?>(null, category, refresh) {
        value = null
        value = withContext(Dispatchers.IO) {
            LocalAppFilesScanner.scan(context).filter { it.category == category }
        }
    }
}

/** Galería de fotos, videos y música de los archivos privados de la app. */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppGalleryDialog(onDismiss: () -> Unit) {
    var tab by remember { mutableStateOf(ExplorerFileCategory.PHOTO) }
    var open by remember { mutableStateOf<ExplorerFileItem?>(null) }
    val media by rememberLocalMedia(tab, open == null)
    val tabs = listOf(ExplorerFileCategory.PHOTO, ExplorerFileCategory.VIDEO, ExplorerFileCategory.AUDIO)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.systemBarsPadding()) {
                TopAppBar(
                    title = { Text("Galería") },
                    navigationIcon = {
                        IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Cerrar") }
                    },
                )
                TabRow(selectedTabIndex = tabs.indexOf(tab)) {
                    tabs.forEach { t -> Tab(t == tab, { tab = t }, text = { Text(t.label) }) }
                }
                val list = media
                if (list == null || list.isEmpty()) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        if (list == null) CircularProgressIndicator() else Text("Sin archivos descargados")
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(110.dp),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(list, key = { it.localPath }) { item ->
                            Column(Modifier.clickable { open = item }) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(1f)
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    Alignment.Center,
                                ) {
                                    if (tab == ExplorerFileCategory.PHOTO) {
                                        AsyncImage(
                                            File(item.localPath), item.fileName,
                                            Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                                        )
                                    } else {
                                        Icon(
                                            if (tab == ExplorerFileCategory.VIDEO) Icons.Outlined.PlayCircle
                                            else Icons.Outlined.MusicNote,
                                            null,
                                        )
                                    }
                                }
                                Text(
                                    item.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    open?.let { MediaViewerDialog(it) { open = null } }
}

/** Visor nativo: fotos deslizables; audio y video con lista anterior/siguiente. */
@Composable
fun MediaViewerDialog(item: ExplorerFileItem, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scanned by rememberLocalMedia(item.category)
    var toDelete by remember { mutableStateOf<ExplorerFileItem?>(null) }
    var toEdit by remember { mutableStateOf<ExplorerFileItem?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            val found = scanned ?: return@Box
            val list = if (found.any { it.localPath == item.localPath }) found else listOf(item) + found
            val start = list.indexOfFirst { it.localPath == item.localPath }.coerceAtLeast(0)
            var current by remember(list) { mutableIntStateOf(start) }

            Column(Modifier.fillMaxSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Cerrar", tint = Color.White) }
                    Text(
                        list[current].fileName, Modifier.weight(1f), color = Color.White,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    IconButton({
                        TeleDriveFileOpener.share(context, list[current]).onFailure {
                            Toast.makeText(context, "No se pudo compartir", Toast.LENGTH_SHORT).show()
                        }
                    }) { Icon(Icons.Outlined.Share, "Compartir", tint = Color.White) }
                    IconButton({ toEdit = list[current] }) {
                        Icon(Icons.Outlined.Edit, "Renombrar o mover", tint = Color.White)
                    }
                    IconButton({ toDelete = list[current] }) {
                        Icon(Icons.Outlined.Delete, "Borrar", tint = Color.White)
                    }
                }
                if (item.category == ExplorerFileCategory.PHOTO) {
                    val pager = rememberPagerState(initialPage = start) { list.size }
                    LaunchedEffect(pager.currentPage) { current = pager.currentPage }
                    HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                        AsyncImage(
                            File(list[page].localPath), list[page].fileName,
                            Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
                        )
                    }
                } else {
                    NativePlayer(list, start, item.category == ExplorerFileCategory.AUDIO) { current = it }
                }
            }
        }
    }
    toEdit?.let { file ->
        var name by remember(file) { mutableStateOf(file.fileName) }
        var album by remember(file) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { toEdit = null },
            title = { Text("Renombrar o mover") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true)
                    OutlinedTextField(album, { album = it }, label = { Text("Álbum (opcional)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton({
                    toEdit = null
                    GalleryOrganizer.organize(context, file.localPath, name, album)
                        .onSuccess { onDismiss() }
                        .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
                }, enabled = name.isNotBlank()) { Text("Guardar") }
            },
            dismissButton = { TextButton({ toEdit = null }) { Text("Cancelar") } },
        )
    }
    toDelete?.let { file ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Borrar del teléfono?") },
            text = { Text(file.fileName) },
            confirmButton = {
                TextButton({
                    toDelete = null
                    if (File(file.localPath).delete()) onDismiss()
                    else Toast.makeText(context, "No se pudo borrar", Toast.LENGTH_SHORT).show()
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun NativePlayer(list: List<ExplorerFileItem>, start: Int, audio: Boolean, onIndex: (Int) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var player by remember(list) { mutableStateOf<Player?>(null) }

    // Audio: controla el servicio en segundo plano. Video: reproductor propio.
    DisposableEffect(list) {
        val items = list.map {
            val uri = android.net.Uri.fromFile(File(it.localPath))
            MediaItem.Builder()
                .setMediaId(it.localPath)
                .setUri(uri)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
                .setMediaMetadata(MediaMetadata.Builder().setTitle(it.fileName).build())
                .build()
        }
        fun Player.load() {
            if (currentMediaItem?.mediaId != list[start].localPath) {
                setMediaItems(items, start, 0L)
                prepare()
            }
            onIndex(currentMediaItemIndex)
            play()
        }
        var release: () -> Unit = {}
        if (audio) {
            val token = SessionToken(context, ComponentName(context, AudioPlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            future.addListener({
                if (!future.isCancelled) {
                    runCatching { future.get() }.onSuccess { it.load(); player = it }
                }
            }, ContextCompat.getMainExecutor(context))
            release = { MediaController.releaseFuture(future) }
        } else {
            val attributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).build()
            val local = ExoPlayer.Builder(context).setAudioAttributes(attributes, true).build()
            local.load()
            player = local
            release = { local.release() }
        }
        onDispose { release() }
    }

    DisposableEffect(player, owner) {
        val current = player
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val index = list.indexOfFirst { it.localPath == mediaItem?.mediaId }
                if (index >= 0) onIndex(index)
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !audio) current?.pause()
        }
        current?.addListener(listener)
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            current?.removeListener(listener)
        }
    }

    val ready = player
    if (audio && ready != null) NowPlaying(ready, list) else AndroidView(
        factory = {
            PlayerView(it).apply {
                if (audio) {
                    controllerShowTimeoutMs = 0
                    controllerHideOnTouch = false
                }
            }
        },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize(),
    )
}
