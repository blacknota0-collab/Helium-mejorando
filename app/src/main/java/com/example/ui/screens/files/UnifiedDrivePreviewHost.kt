package com.example.ui.screens.files


import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.teledrive.TeleDriveMimeCatalog
import java.io.File

data class UnifiedPreviewTarget(
    val title: String,
    val localPath: String,
    val mimeType: String,
    val sizeBytes: Long = 0L,
    val isCloudPending: Boolean = false,
)

@Composable
fun UnifiedDrivePreviewHost(
    target: UnifiedPreviewTarget,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onDownloadCloud: (() -> Unit)? = null,
    onOpenInNeriPlayer: (() -> Unit)? = null,
    onSendTextToLocalAi: ((fileName: String, content: String, sourcePath: String) -> Unit)? = null,
) {
    val file = remember(target.localPath) { File(target.localPath) }
    val existsLocally = !target.isCloudPending && target.localPath.isNotBlank() && file.exists() && file.isFile

    if (!existsLocally) {
        CloudPendingPreviewDialog(
            target = target,
            onDismiss = onDismiss,
            onDownload = onDownloadCloud,
            onOpenExternal = onOpenExternal,
        )
        return
    }

    when {
        TeleDriveMimeCatalog.isImage(target.title, target.mimeType) -> {
            UnifiedImageViewerDialog(
                file = file,
                title = target.title,
                onDismiss = onDismiss,
                onShare = onShare,
                onOpenExternal = onOpenExternal,
            )
        }
        TeleDriveMimeCatalog.isVideo(target.title, target.mimeType) -> {
            UnifiedVideoPlayerDialog(
                file = file,
                title = target.title,
                onDismiss = onDismiss,
                onShare = onShare,
                onOpenExternal = onOpenExternal,
            )
        }
        TeleDriveMimeCatalog.isAudio(target.title, target.mimeType) -> {
            UnifiedAudioPlayerDialog(
                file = file,
                title = target.title,
                onDismiss = onDismiss,
                onShare = onShare,
                onOpenExternal = onOpenExternal,
                onOpenInNeriPlayer = onOpenInNeriPlayer,
            )
        }
        TeleDriveMimeCatalog.isCodeOrText(target.title, target.mimeType) -> {
            UnifiedTextPreviewDialog(
                file = file,
                title = target.title,
                onDismiss = onDismiss,
                onShare = onShare,
                onOpenExternal = onOpenExternal,
                onSendTextToLocalAi = onSendTextToLocalAi,
            )
        }
        else -> {
            CloudPendingPreviewDialog(
                target = target,
                onDismiss = onDismiss,
                onDownload = null,
                onOpenExternal = onOpenExternal,
            )
        }
    }
}

@Composable
fun UnifiedImageViewerDialog(
    file: File,
    title: String,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = Color.Black,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = file,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = nextScale
                                offset = if (nextScale > 1f) {
                                    offset + pan
                                } else {
                                    Offset.Zero
                                }
                            }
                        },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cerrar visor", tint = Color.White)
                    }
                    Text(
                        text = title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onShare) {
                        Icon(Icons.Outlined.Share, contentDescription = "Compartir", tint = Color.White)
                    }
                    IconButton(onClick = onOpenExternal) {
                        Icon(Icons.Outlined.OpenInNew, contentDescription = "Abrir con otra app", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
fun UnifiedVideoPlayerDialog(
    file: File,
    title: String,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    val context = LocalContext.current
    val player = remember(file.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setMediaItem(MediaItem.fromUri(file.toURI().toString()))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cerrar video", tint = Color.White)
                    }
                    Text(
                        text = title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onShare) {
                        Icon(Icons.Outlined.Share, contentDescription = "Compartir", tint = Color.White)
                    }
                    IconButton(onClick = onOpenExternal) {
                        Icon(Icons.Outlined.OpenInNew, contentDescription = "Abrir externo", tint = Color.White)
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = true
                        }
                    },
                    update = { it.player = player },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }
        }
    }
}
