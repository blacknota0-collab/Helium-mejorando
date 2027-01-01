package com.example.ui.screens.video

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Https
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.video.FuenteVideo
import com.example.data.video.VideoCategory
import com.example.data.video.VideoSecurityPolicy
import com.example.ui.theme.LocalChatColors

@Composable
internal fun DirectUrlDialog(
    onOpenUrl: (url: String, title: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val extra = LocalChatColors.current
    var rawUrl by remember { mutableStateOf("") }
    var customTitle by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Link, contentDescription = null, tint = extra.accent)
                Text("Abrir enlace HTTPS")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Pega un flujo directo (.m3u8, .mpd, .mp4, .webm) o la URL HTTPS de una página de video para extraer el flujo sin anuncios en modo búnker.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )
                OutlinedTextField(
                    value = rawUrl,
                    onValueChange = {
                        rawUrl = it
                        errorMsg = null
                    },
                    label = { Text("URL HTTPS") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    isError = errorMsg != null,
                    supportingText = errorMsg?.let { msg -> { Text(msg) } },
                    modifier = Modifier.fillMaxWidth().testTag("video_direct_url_input"),
                )
                OutlinedTextField(
                    value = customTitle,
                    onValueChange = { customTitle = it },
                    label = { Text("Título (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = rawUrl.trim()
                    if (!VideoSecurityPolicy.isSafeHttpsUrl(trimmed)) {
                        errorMsg = "Solo se permiten enlaces HTTPS públicos (sin HTTP ni IPs locales)."
                    } else {
                        val fallbackTitle = trimmed.substringAfterLast('/').substringBefore('?')
                            .ifBlank { "Video HTTPS" }.take(60)
                        onOpenUrl(trimmed, customTitle.trim().ifBlank { fallbackTitle })
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                modifier = Modifier.testTag("video_direct_url_confirm"),
            ) {
                Text("Reproducir")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
internal fun SourceConfigDialog(
    initialSource: FuenteVideo? = null,
    onSave: (FuenteVideo) -> Unit,
    onDismiss: () -> Unit,
) {
    val extra = LocalChatColors.current
    var nombre by remember(initialSource) { mutableStateOf(initialSource?.nombre.orEmpty()) }
    var urlBase by remember(initialSource) { mutableStateOf(initialSource?.urlBase.orEmpty()) }
    var rutaBusqueda by remember(initialSource) { mutableStateOf(initialSource?.rutaBusqueda ?: "/?s={query}") }
    var selectorTarjeta by remember(initialSource) {
        mutableStateOf(initialSource?.selectorTarjeta ?: "article.post, div.movie-item, li.item, div.item")
    }
    var selectorTitulo by remember(initialSource) {
        mutableStateOf(initialSource?.selectorTitulo ?: "h2.title, h3.title, a.title, h2, h3")
    }
    var selectorEnlace by remember(initialSource) {
        mutableStateOf(initialSource?.selectorEnlace ?: "a[href]")
    }
    var selectorImagen by remember(initialSource) {
        mutableStateOf(initialSource?.selectorImagen ?: "img")
    }
    var categoriasText by remember(initialSource) {
        mutableStateOf(
            initialSource?.categorias?.joinToString("\n") { "${it.label}=${it.url}" }
                ?: "Estrenos=/estrenos\nPelículas=/peliculas\nSeries=/series\nAnime=/anime",
        )
    }
    var showAdvanced by remember { mutableStateOf(initialSource != null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Https, contentDescription = null, tint = extra.accent)
                Text(if (initialSource == null) "Nueva fuente HTTPS" else "Editar fuente")
            }
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it },
                    label = { Text("Nombre") },
                    placeholder = { Text("Mi catálogo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("video_source_name_input"),
                )
                OutlinedTextField(
                    value = urlBase,
                    onValueChange = {
                        urlBase = it
                        errorMsg = null
                    },
                    label = { Text("URL base HTTPS") },
                    placeholder = { Text("https://mi-catalogo.org") },
                    singleLine = true,
                    isError = errorMsg != null,
                    supportingText = errorMsg?.let { msg -> { Text(msg) } },
                    modifier = Modifier.fillMaxWidth().testTag("video_source_url_input"),
                )
                OutlinedTextField(
                    value = rutaBusqueda,
                    onValueChange = { rutaBusqueda = it },
                    label = { Text("Ruta de búsqueda ({query})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = { showAdvanced = !showAdvanced },
                    modifier = Modifier.align(Alignment.Start),
                ) {
                    Text(if (showAdvanced) "Ocultar selectores CSS" else "Selectores CSS y categorías")
                }
                if (showAdvanced) {
                    OutlinedTextField(
                        value = selectorTarjeta,
                        onValueChange = { selectorTarjeta = it },
                        label = { Text("Selector de tarjeta") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = selectorTitulo,
                        onValueChange = { selectorTitulo = it },
                        label = { Text("Selector de título") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = selectorEnlace,
                        onValueChange = { selectorEnlace = it },
                        label = { Text("Selector de enlace") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = selectorImagen,
                        onValueChange = { selectorImagen = it },
                        label = { Text("Selector de portada") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = categoriasText,
                        onValueChange = { categoriasText = it },
                        label = { Text("Categorías (Nombre=ruta o URL)") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalizedBase = VideoSecurityPolicy.normalizeHttpsBaseUrl(urlBase)
                    if (normalizedBase == null) {
                        errorMsg = "Introduce una URL HTTPS pública válida (sin localhost ni IPs privadas)."
                        return@Button
                    }
                    val parsedCats = categoriasText.lineSequence()
                        .mapNotNull { line ->
                            val idx = line.indexOf('=')
                            if (idx <= 0) return@mapNotNull null
                            val label = line.substring(0, idx).trim()
                            val rawTarget = line.substring(idx + 1).trim()
                            val fullUrl = when {
                                rawTarget.startsWith("https://", ignoreCase = true) -> rawTarget
                                rawTarget.startsWith("/") -> "$normalizedBase$rawTarget"
                                else -> "$normalizedBase/$rawTarget"
                            }
                            if (label.isNotEmpty() && VideoSecurityPolicy.isSafeHttpsUrl(fullUrl)) {
                                VideoCategory(label, fullUrl)
                            } else null
                        }.toList()

                    onSave(
                        FuenteVideo(
                            id = initialSource?.id ?: 0L,
                            nombre = nombre.trim().ifBlank { normalizedBase.removePrefix("https://") },
                            urlBase = normalizedBase,
                            rutaBusqueda = rutaBusqueda.trim().ifBlank { "/?s={query}" },
                            selectorTarjeta = selectorTarjeta.trim(),
                            selectorTitulo = selectorTitulo.trim(),
                            selectorEnlace = selectorEnlace.trim(),
                            selectorImagen = selectorImagen.trim(),
                            categorias = parsedCats.ifEmpty { FuenteVideo.defaultCategoriesFor(normalizedBase) },
                            activa = true,
                            creadaEn = initialSource?.creadaEn ?: System.currentTimeMillis(),
                        ),
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                modifier = Modifier.testTag("video_source_save_button"),
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourcesManagerSheet(
    sources: List<FuenteVideo>,
    onSelectSource: (FuenteVideo) -> Unit,
    onAddNew: () -> Unit,
    onEditSource: (FuenteVideo) -> Unit,
    onDeleteSource: (FuenteVideo) -> Unit,
    onDismiss: () -> Unit,
) {
    val extra = LocalChatColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Fuentes HTTPS (${sources.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
                OutlinedButton(
                    onClick = onAddNew,
                    modifier = Modifier.testTag("video_sources_add_btn"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Añadir")
                }
            }
            Spacer(Modifier.height(10.dp))
            if (sources.isEmpty()) {
                Text(
                    text = "Todavía no has configurado fuentes HTTPS. Añade una o usa «Abrir enlace HTTPS».",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extra.mutedText,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(sources, key = { it.id }) { source ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (source.activa) extra.accentSoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    if (source.activa) extra.accent else extra.border,
                                    RoundedCornerShape(14.dp),
                                )
                                .clickable { onSelectSource(source) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (source.activa) {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = "Fuente activa",
                                        tint = extra.accent,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = source.nombre,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = source.urlBase,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extra.mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { onEditSource(source) }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Editar fuente")
                                }
                                IconButton(onClick = { onDeleteSource(source) }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "Eliminar fuente",
                                        tint = MaterialTheme.colorScheme.error,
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
