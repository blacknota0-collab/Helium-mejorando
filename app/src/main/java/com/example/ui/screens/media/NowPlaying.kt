package com.example.ui.screens.media

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.example.data.teledrive.ExplorerFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun clock(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

/** Pantalla de reproducción: carátula, progreso, controles y cola. */
@Composable
fun NowPlaying(player: Player, list: List<ExplorerFileItem>) {
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var index by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var shuffle by remember { mutableStateOf(player.shuffleModeEnabled) }
    var repeat by remember { mutableIntStateOf(player.repeatMode) }
    var drag by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            duration = player.duration.coerceAtLeast(0L)
            index = player.currentMediaItemIndex
            playing = player.isPlaying
            delay(400)
        }
    }
    val path = remember(index) { player.currentMediaItem?.mediaId }
    val current = list.firstOrNull { it.localPath == path }
    val tags by produceState<Pair<androidx.compose.ui.graphics.ImageBitmap?, String>>(null to "", path) {
        value = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(path)
                val art = retriever.embeddedPicture?.let { bytes ->
                    val options = BitmapFactory.Options().apply { inSampleSize = if (bytes.size > 500_000) 4 else 1 }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
                }
                art to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
            } catch (_: Exception) {
                null to ""
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(240.dp).clip(RoundedCornerShape(24.dp)), Alignment.Center) {
                tags.first?.let {
                    Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } ?: Icon(Icons.Outlined.MusicNote, null, Modifier.size(96.dp))
            }
            Text(current?.fileName.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium)
            Text(tags.second, style = MaterialTheme.typography.bodySmall)
            Slider(
                value = drag ?: if (duration > 0) position.toFloat() / duration else 0f,
                onValueChange = { drag = it },
                onValueChangeFinished = {
                    drag?.let { player.seekTo((it * duration).toLong()) }
                    drag = null
                },
            )
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(clock(position))
                Text(clock(duration))
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                IconButton({ shuffle = !shuffle; player.shuffleModeEnabled = shuffle }) {
                    Icon(Icons.Outlined.Shuffle, "Aleatorio",
                        tint = if (shuffle) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                }
                IconButton({ player.seekToPrevious() }) { Icon(Icons.Outlined.SkipPrevious, "Anterior") }
                FilledIconButton({ if (playing) player.pause() else player.play() }, Modifier.size(64.dp)) {
                    Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Reproducir o pausar")
                }
                IconButton({ player.seekToNext() }) { Icon(Icons.Outlined.SkipNext, "Siguiente") }
                IconButton({
                    repeat = (repeat + 1) % 3
                    player.repeatMode = repeat
                }) {
                    Icon(if (repeat == Player.REPEAT_MODE_ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
                        "Repetir",
                        tint = if (repeat != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary
                        else LocalContentColor.current)
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                itemsIndexed(list) { i, song ->
                    Text(
                        song.fileName,
                        Modifier.fillMaxWidth().clickable { player.seekTo(i, 0L); player.play() }.padding(10.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (i == index) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                    )
                }
            }
        }
    }
}
