package com.example.ui.screens.imagestudio

import android.graphics.Bitmap
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.image.GeneratedImageRecord
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess

/**
 * Head-to-head A/B elimination tournament to quickly pick the best variation
 * and optionally clean up all eliminated drafts.
 */
@Composable
fun TournamentDialog(
    candidates: List<GeneratedImageRecord>,
    onDismiss: () -> Unit,
    onKeepWinnerAndDeleteRest: (winner: GeneratedImageRecord, eliminated: List<GeneratedImageRecord>) -> Unit,
    onUseWinnerSeed: (GeneratedImageRecord) -> Unit,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    val initial = remember(candidates) { candidates.distinctBy { it.id } }
    var remainingQueue by remember(initial) { mutableStateOf(initial.drop(1)) }
    var champion by remember(initial) { mutableStateOf(initial.firstOrNull()) }
    val history = remember(initial) { mutableStateListOf<TournamentStep>() }
    val eliminated = remember(initial) { mutableStateListOf<GeneratedImageRecord>() }
    var confirmDeleteLosers by remember { mutableStateOf(false) }

    val currentChallenger = remainingQueue.firstOrNull()
    val finished = currentChallenger == null && champion != null

    if (confirmDeleteLosers && champion != null) {
        AlertDialog(
            onDismissRequest = { confirmDeleteLosers = false },
            title = { Text("Borrar descartadas") },
            text = { Text("Se mantendrá la ganadora y se borrarán las ${eliminated.size} imágenes descartadas de la app.") },
            confirmButton = {
                TextButton(onClick = {
                    onKeepWinnerAndDeleteRest(champion!!, eliminated.toList())
                    confirmDeleteLosers = false
                    onDismiss()
                }) { Text("Borrar (${eliminated.size})", color = StatusError) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteLosers = false }) { Text("Cancelar") }
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.EmojiEvents, contentDescription = null, tint = extra.accent)
                    Text(if (finished) "Ganadora del torneo" else "Torneo A/B")
                }
                if (!finished) {
                    Text(
                        "${eliminated.size + 1}/${initial.size - 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = extra.accent,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (initial.size < 2) {
                    Text("Necesitas al menos 2 imágenes para iniciar un torneo A/B.")
                } else if (finished && champion != null) {
                    val win = champion!!
                    // ImageRequest memoizado: antes se construía en cada recomposición
                    // del dialog. RGB_565 reduce ~50% la RAM del bitmap decodificado.
                    val winReq = remember(win.file.absolutePath, win.file.lastModified()) {
                        ImageRequest.Builder(context)
                            .data(win.file)
                            .size(TOURNAMENT_THUMB_SIZE_PX)
                            .bitmapConfig(Bitmap.Config.RGB_565)
                            .memoryCacheKey("${win.id}_${win.file.lastModified()}")
                            .crossfade(true)
                            .build()
                    }
                    AsyncImage(
                        model = winReq,
                        contentDescription = win.prompt,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .border(2.5.dp, StatusSuccess, RoundedCornerShape(14.dp)),
                    )
                    Text(
                        "${win.modelName} · ${win.steps} pasos · CFG ${"%.1f".format(win.cfg)} · semilla ${win.seed}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.mutedText,
                    )
                    OutlinedButton(
                        onClick = {
                            onUseWinnerSeed(win)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Fijar semilla ganadora (${win.seed})")
                    }
                    if (eliminated.isNotEmpty()) {
                        Button(
                            onClick = { confirmDeleteLosers = true },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusError, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth().testTag("tournament_delete_losers_button"),
                        ) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Borrar ${eliminated.size} descartadas")
                        }
                    }
                } else if (champion != null && currentChallenger != null) {
                    val left = champion!!
                    val right = currentChallenger
                    Text(
                        "Toca la que prefieras para que pase de ronda:",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.mutedText,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("A" to left, "B" to right).forEach { (badge, candidate) ->
                            val other = if (candidate.id == left.id) right else left
                            // ImageRequest memoizado por candidate. Evita recrear el
                            // Builder en cada recomposición del dialog (ej: animación,
                            // cambio de estado interno).
                            val imgReq = remember(candidate.file.absolutePath, candidate.file.lastModified()) {
                                ImageRequest.Builder(context)
                                    .data(candidate.file)
                                    .size(TOURNAMENT_THUMB_SIZE_PX)
                                    .bitmapConfig(Bitmap.Config.RGB_565)
                                    .memoryCacheKey("${candidate.id}_${candidate.file.lastModified()}")
                                    .crossfade(true)
                                    .build()
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .weight(1f)
                                    .border(1.dp, extra.border, RoundedCornerShape(12.dp))
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        history += TournamentStep(left, right, candidate)
                                        eliminated += other
                                        champion = candidate
                                        remainingQueue = remainingQueue.drop(1)
                                    }
                                    .testTag("tournament_pick_$badge"),
                            ) {
                                Column {
                                    AsyncImage(
                                        model = imgReq,
                                        contentDescription = badge,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                    )
                                    Column(Modifier.padding(6.dp)) {
                                        Text(
                                            "Opción $badge",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = extra.accent,
                                        )
                                        Text(
                                            "CFG ${"%.1f".format(candidate.cfg)} · ${candidate.steps}p",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extra.mutedText,
                                            maxLines = 1,
                                        )
                                        Text(
                                            "s${candidate.seed}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extra.mutedText,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (history.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                val prev = history.removeAt(history.lastIndex)
                                val loser = if (prev.winner.id == prev.left.id) prev.right else prev.left
                                eliminated.removeAll { it.id == loser.id }
                                champion = prev.left
                                remainingQueue = listOf(prev.right) + remainingQueue
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Deshacer elección")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        },
    )
}
