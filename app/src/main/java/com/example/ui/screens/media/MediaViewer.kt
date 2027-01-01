package com.example.ui.screens.media

import android.content.ComponentName
import android.graphics.BitmapFactory
import android.text.format.Formatter
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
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
import com.example.data.files.GalleryStore
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.LocalAppFilesScanner
import com.example.data.teledrive.TeleDriveFileOpener
import com.example.service.AudioPlaybackService
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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

/** Visor nativo: fotos deslizables; audio y video con lista anterior/siguiente. */
@Composable
fun MediaViewerDialog(
    item: ExplorerFileItem,
    onDismiss: () -> Unit,
    playlist: List<ExplorerFileItem>? = null,
    isFavorite: ((String) -> Boolean)? = null,
    onFavorite: ((String) -> Unit)? = null,
    onTrash: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scanned by rememberLocalMedia(item.category)
    var toDelete by remember { mutableStateOf<ExplorerFileItem?>(null) }
    var toEdit by remember { mutableStateOf<ExplorerFileItem?>(null) }
    var info by remember { mutableStateOf<ExplorerFileItem?>(null) }
    var slideshow by remember { mutableStateOf(false) }
    val seconds = remember { GalleryStore(context).settings().slideshowSeconds }
    val confirmDelete = remember { GalleryStore(context).settings().confirmDelete }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            val found = playlist ?: scanned ?: return@Box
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
                    if (onFavorite != null) {
                        val favorite = isFavorite?.invoke(list[current].localPath) == true
                        IconButton({ onFavorite(list[current].localPath) }) {
                            Icon(
                                if (favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                "Favorito", tint = Color.White,
                            )
                        }
                    }
                    IconButton({ info = list[current] }) {
                        Icon(Icons.Outlined.Info, "Detalles", tint = Color.White)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (item.category == ExplorerFileCategory.PHOTO) {
                        val pager = rememberPagerState(initialPage = start) { list.size }
                        LaunchedEffect(pager.currentPage) { current = pager.currentPage }
                        LaunchedEffect(slideshow, pager.settledPage) {
                            if (slideshow && list.size > 1) {
                                delay(seconds * 1000L)
                                pager.animateScrollToPage((pager.settledPage + 1) % list.size)
                            }
                        }
                        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                            ZoomablePhoto(list[page], active = pager.settledPage == page)
                        }
                    } else {
                        NativePlayer(list, start, item.category == ExplorerFileCategory.AUDIO) { current = it }
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                    IconButton({
                        TeleDriveFileOpener.share(context, list[current]).onFailure {
                            Toast.makeText(context, "No se pudo compartir", Toast.LENGTH_SHORT).show()
                        }
                    }) { Icon(Icons.Outlined.Share, "Compartir", tint = Color.White) }
                    IconButton({ toEdit = list[current] }) {
                        Icon(Icons.Outlined.Edit, "Renombrar o mover", tint = Color.White)
                    }
                    if (item.category == ExplorerFileCategory.PHOTO) {
                        IconButton({ slideshow = !slideshow }) {
                            Icon(
                                if (slideshow) Icons.Outlined.Pause else Icons.Outlined.Slideshow,
                                "Diapositivas", tint = Color.White,
                            )
                        }
                    }
                    IconButton({
                        val file = list[current]
                        if (onTrash != null && !confirmDelete) {
                            onTrash(file.localPath)
                            onDismiss()
                        } else {
                            toDelete = file
                        }
                    }) { Icon(Icons.Outlined.Delete, "Borrar", tint = Color.White) }
                }
            }
        }
    }
    info?.let { file ->
        val size = remember(file) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (file.category == ExplorerFileCategory.PHOTO) BitmapFactory.decodeFile(file.localPath, bounds)
            if (bounds.outWidth > 0) "\n${bounds.outWidth} × ${bounds.outHeight} px" else ""
        }
        AlertDialog(
            onDismissRequest = { info = null },
            title = { Text("Detalles") },
            text = {
                Text(
                    "${file.fileName}\n${DateFormat.getDateTimeInstance().format(Date(file.dateMs))}" +
                        "\n${Formatter.formatFileSize(context, file.sizeBytes)}$size\n${file.originLabel}",
                )
            },
            confirmButton = { TextButton({ info = null }) { Text("Cerrar") } },
        )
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
            title = { Text(if (onTrash != null) "¿Enviar a la papelera?" else "¿Borrar del teléfono?") },
            text = { Text(file.fileName) },
            confirmButton = {
                TextButton({
                    toDelete = null
                    if (onTrash != null) {
                        onTrash(file.localPath)
                        onDismiss()
                    } else if (File(file.localPath).delete()) onDismiss()
                    else Toast.makeText(context, "No se pudo borrar", Toast.LENGTH_SHORT).show()
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

/** Foto con zoom por pellizco y doble toque; sin zoom, el dedo sigue pasando de foto. */
@Composable
private fun ZoomablePhoto(item: ExplorerFileItem, active: Boolean) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(active) {
        if (!active) {
            scale = 1f
            offset = Offset.Zero
        }
    }
    AsyncImage(
        File(item.localPath), item.fileName,
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    scale = if (scale > 1f) 1f else 2.5f
                    offset = Offset.Zero
                })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (scale > 1f || event.changes.count { it.pressed } >= 2) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 5f)
                            val maxX = size.width * (scale - 1f) / 2f
                            val maxY = size.height * (scale - 1f) / 2f
                            val moved = offset + event.calculatePan()
                            offset = Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY))
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
        contentScale = ContentScale.Fit,
    )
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
