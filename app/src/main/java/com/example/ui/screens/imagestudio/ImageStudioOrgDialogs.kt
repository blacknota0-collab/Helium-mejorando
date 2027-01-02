package com.example.ui.screens.imagestudio


import android.graphics.Bitmap
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageAlbum
import com.example.data.image.ImageGalleryTools
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError

// Tamaño de decodificación del thumb en el diálogo de papelera (44dp → 120px).
internal const val TRASH_THUMB_DECODE_PX = 120

@Composable
fun AlbumsDialog(
    albums: List<ImageAlbum>,
    activeAlbumId: String?,
    assignMode: Boolean,
    onDismiss: () -> Unit,
    onCreateAlbum: (String) -> Unit,
    onDeleteAlbum: (String) -> Unit,
    onSelectAlbum: (String?) -> Unit,
) {
    val extra = LocalChatColors.current
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (assignMode) "Mover a álbum" else "Álbumes") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(36) },
                        label = { Text("Nuevo álbum") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        enabled = newName.isNotBlank(),
                        onClick = {
                            onCreateAlbum(newName)
                            newName = ""
                        },
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Crear álbum", tint = extra.accent)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (activeAlbumId == null) extra.accentSoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            onSelectAlbum(null)
                            onDismiss()
                        },
                ) {
                    Text(
                        if (assignMode) "Sin álbum" else "Todos los álbumes",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                if (albums.isEmpty()) {
                    Text("Aún no has creado álbumes.", style = MaterialTheme.typography.bodySmall, color = extra.mutedText)
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(albums, key = { it.id }) { album ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (activeAlbumId == album.id) extra.accentSoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, extra.border, RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSelectAlbum(album.id)
                                        onDismiss()
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Outlined.Folder, contentDescription = null, tint = extra.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(album.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    IconButton(onClick = { onDeleteAlbum(album.id) }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Borrar álbum", tint = StatusError, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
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

@Composable
fun TrashDialog(
    trash: List<GeneratedImageRecord>,
    onDismiss: () -> Unit,
    onRestore: (Set<String>) -> Unit,
    onEmptyTrash: () -> Unit,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    var confirmEmpty by remember { mutableStateOf(false) }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text("Vaciar papelera") },
            text = { Text("Se borrarán definitivamente las ${trash.size} imágenes. Esto no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    onEmptyTrash()
                    confirmEmpty = false
                }) { Text("Vaciar", color = StatusError) }
            },
            dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text("Cancelar") } },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Papelera (${trash.size})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Las imágenes borradas se conservan 30 días antes de eliminarse solas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )
                if (trash.isEmpty()) {
                    Text("La papelera está vacía.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(trash, key = { it.id }) { rec ->
                            // Memoizado: antes se calculaba en cada recomposición del item.
                            val daysLeft = remember(rec.deletedAt) {
                                ImageGalleryTools.daysRemainingInTrash(rec.deletedAt ?: System.currentTimeMillis())
                            }
                            // ImageRequest memoizado: evita crear un Builder por recomposición.
                            // RGB_565 reduce ~50% la RAM del bitmap decodificado.
                            val thumbReq = remember(rec.file.absolutePath, rec.file.lastModified()) {
                                ImageRequest.Builder(context)
                                    .data(rec.file)
                                    .size(TRASH_THUMB_DECODE_PX)
                                    .bitmapConfig(Bitmap.Config.RGB_565)
                                    .memoryCacheKey("trash_${rec.id}_${rec.file.lastModified()}")
                                    .crossfade(true)
                                    .build()
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, extra.border, RoundedCornerShape(10.dp))
                                    .padding(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AsyncImage(
                                    model = thumbReq,
                                    contentDescription = rec.prompt,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(rec.prompt.ifBlank { rec.modelName }, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("$daysLeft días restantes", style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
                                }
                                IconButton(onClick = { onRestore(setOf(rec.id)) }) {
                                    Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restaurar", tint = extra.accent)
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onRestore(trash.mapTo(mutableSetOf()) { it.id }) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Restaurar todo") }
                        Button(
                            onClick = { confirmEmpty = true },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusError, contentColor = Color.White),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Vaciar")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
