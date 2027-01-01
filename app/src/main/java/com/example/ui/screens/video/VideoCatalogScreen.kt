package com.example.ui.screens.video

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Https
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.video.BuscadorCatalogo
import com.example.data.video.FuenteVideo
import com.example.data.video.ProgresoVideoEntity
import com.example.data.video.ResultadoVideo
import com.example.data.video.VideoSecurityPolicy
import com.example.data.video.formatVideoDurationMs
import com.example.ui.theme.LocalChatColors
import kotlinx.coroutines.launch

@Composable
fun BarraBusquedaConIA(
    hasLlmModel: Boolean,
    onResolveTitleWithAi: suspend (String) -> Result<String>,
    onEjecutarBusquedaWeb: (tituloExacto: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalChatColors.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    var textoInput by remember { mutableStateOf("") }
    var modoIA by remember { mutableStateOf(false) }
    var procesandoIA by remember { mutableStateOf(false) }
    var tituloDetectado by remember { mutableStateOf<String?>(null) }
    var errorIA by remember { mutableStateOf<String?>(null) }

    fun triggerSearch() {
        val raw = textoInput.trim()
        if (raw.isEmpty() || procesandoIA) return
        keyboard?.hide()
        errorIA = null
        if (modoIA) {
            scope.launch {
                procesandoIA = true
                val res = onResolveTitleWithAi(raw)
                procesandoIA = false
                res.onSuccess { titulo ->
                    tituloDetectado = titulo
                    onEjecutarBusquedaWeb(titulo)
                }.onFailure { err ->
                    errorIA = err.message ?: "No se pudo identificar el título con IA local."
                }
            }
        } else {
            tituloDetectado = null
            onEjecutarBusquedaWeb(raw)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = textoInput,
            onValueChange = {
                textoInput = it
                errorIA = null
            },
            modifier = Modifier.fillMaxWidth().testTag("video_search_input"),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            placeholder = {
                Text(
                    if (modoIA) "Describe la escena, trama o tema…"
                    else "Buscar película, serie o anime…",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = "Buscar")
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (textoInput.isNotEmpty()) {
                        IconButton(onClick = {
                            textoInput = ""
                            tituloDetectado = null
                            errorIA = null
                        }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda")
                        }
                    }
                    IconToggleButton(
                        checked = modoIA,
                        onCheckedChange = {
                            modoIA = it
                            errorIA = null
                        },
                        modifier = Modifier.testTag("video_search_ai_toggle"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Activar búsqueda con IA local",
                            tint = if (modoIA) extra.accent else extra.mutedText,
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { triggerSearch() }),
        )

        AnimatedVisibility(visible = modoIA) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (hasLlmModel) extra.accentSoft else MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = if (hasLlmModel) "IA local lista · LiteRT-LM" else "Sin modelo .litertlm (Tú → Modelos)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasLlmModel) extra.accent else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { triggerSearch() },
            enabled = !procesandoIA && textoInput.isNotBlank(),
            colors = ButtonDefaults.buttonColors(
                containerColor = extra.accent,
                contentColor = extra.onAccent,
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("video_search_button"),
        ) {
            if (procesandoIA) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = extra.onAccent,
                )
                Spacer(Modifier.width(8.dp))
                Text("IA identificando título…")
            } else {
                Icon(
                    imageVector = if (modoIA) Icons.Default.AutoAwesome else Icons.Default.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(if (modoIA) "Buscar con IA Local" else "Buscar")
            }
        }

        tituloDetectado?.let { titulo ->
            Text(
                text = "IA buscó: \"$titulo\"",
                style = MaterialTheme.typography.labelMedium,
                color = extra.accent,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        errorIA?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
fun PantallaCatalogoVideos(
    listaSeguirViendo: List<ProgresoVideoEntity>,
    fuentes: List<FuenteVideo>,
    fuenteActiva: FuenteVideo?,
    hasLlmModel: Boolean,
    buscadorCatalogo: BuscadorCatalogo,
    onResolveTitleWithAi: suspend (String) -> Result<String>,
    onAbrirContenido: (urlDetalle: String, titulo: String, urlPortada: String) -> Unit,
    onEliminarProgreso: (String) -> Unit,
    onLimpiarHistorial: () -> Unit,
    onOpenSourcesSheet: () -> Unit,
    onOpenAddSource: () -> Unit,
    onOpenDirectUrl: () -> Unit,
    onBack: () -> Unit,
) {
    val extra = LocalChatColors.current
    val scope = rememberCoroutineScope()

    val categorias = remember(fuenteActiva) { fuenteActiva?.categorias.orEmpty() }
    var categoriaSeleccionada by remember(fuenteActiva?.id) {
        mutableStateOf(categorias.firstOrNull()?.label.orEmpty())
    }
    var resultadosGrilla by remember(fuenteActiva?.id) { mutableStateOf<List<ResultadoVideo>>(emptyList()) }
    var cargandoCatalogo by remember { mutableStateOf(false) }
    var errorCatalogo by remember { mutableStateOf<String?>(null) }
    var lastSearchQuery by remember { mutableStateOf<String?>(null) }

    fun loadCategory(label: String) {
        val src = fuenteActiva ?: return
        val cat = src.categorias.firstOrNull { it.label == label } ?: return
        scope.launch {
            cargandoCatalogo = true
            errorCatalogo = null
            lastSearchQuery = null
            val res = buscadorCatalogo.obtenerPorCategoria(cat.url, src)
            res.onSuccess { list ->
                resultadosGrilla = list
            }.onFailure { err ->
                resultadosGrilla = emptyList()
                errorCatalogo = err.message ?: "No se pudo leer la categoría HTTPS."
            }
            cargandoCatalogo = false
        }
    }

    fun runSearch(query: String) {
        val src = fuenteActiva
        if (src == null) {
            errorCatalogo = "Configura primero una fuente HTTPS para buscar en un catálogo."
            onOpenAddSource()
            return
        }
        scope.launch {
            cargandoCatalogo = true
            errorCatalogo = null
            categoriaSeleccionada = ""
            lastSearchQuery = query
            val res = buscadorCatalogo.buscar(src, query)
            res.onSuccess { list ->
                resultadosGrilla = list
            }.onFailure { err ->
                resultadosGrilla = emptyList()
                errorCatalogo = err.message ?: "Error al buscar en la fuente HTTPS."
            }
            cargandoCatalogo = false
        }
    }

    LaunchedEffect(fuenteActiva?.id, categoriaSeleccionada) {
        val src = fuenteActiva
        if (src != null && categoriaSeleccionada.isNotEmpty() && lastSearchQuery == null) {
            loadCategory(categoriaSeleccionada)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("video_back_button"),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Video Local",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Outlined.Https,
                        contentDescription = null,
                        tint = extra.accent,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = fuenteActiva?.nombre ?: "Sin anuncios · Modo búnker",
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onOpenDirectUrl,
                modifier = Modifier.testTag("video_open_direct_url_btn"),
            ) {
                Icon(Icons.Outlined.AddLink, contentDescription = "Abrir enlace HTTPS")
            }
            IconButton(
                onClick = onOpenSourcesSheet,
                modifier = Modifier.testTag("video_manage_sources_btn"),
            ) {
                Icon(Icons.Outlined.Dns, contentDescription = "Gestionar fuentes HTTPS")
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 156.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                BarraBusquedaConIA(
                    hasLlmModel = hasLlmModel,
                    onResolveTitleWithAi = onResolveTitleWithAi,
                    onEjecutarBusquedaWeb = { query -> runSearch(query) },
                )
            }

            if (listaSeguirViendo.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Seguir viendo",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            )
                            TextButton(onClick = onLimpiarHistorial) {
                                Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Limpiar")
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(listaSeguirViendo, key = { it.idContenido }) { item ->
                                TarjetaSeguirViendo(
                                    progreso = item,
                                    onClick = { onAbrirContenido(item.idContenido, item.titulo, item.urlPortada) },
                                    onRemove = { onEliminarProgreso(item.idContenido) },
                                )
                            }
                        }
                    }
                }
            }

            if (fuenteActiva != null && categorias.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(categorias, key = { it.label }) { cat ->
                            FilterChip(
                                selected = cat.label == categoriaSeleccionada,
                                onClick = {
                                    categoriaSeleccionada = cat.label
                                    loadCategory(cat.label)
                                },
                                label = { Text(cat.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = extra.accentSoft,
                                    selectedLabelColor = extra.accent,
                                ),
                            )
                        }
                    }
                }
            }

            when {
                fuenteActiva == null -> {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        EmptyNoSourceCard(
                            onAddSource = onOpenAddSource,
                            onOpenDirectUrl = onOpenDirectUrl,
                        )
                    }
                }
                cargandoCatalogo -> {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(220.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(color = extra.accent)
                                Text(
                                    text = "Consultando ${fuenteActiva.nombre}…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extra.mutedText,
                                )
                            }
                        }
                    }
                }
                errorCatalogo != null -> {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f), RoundedCornerShape(18.dp)),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = errorCatalogo.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center,
                                )
                                OutlinedButton(
                                    onClick = {
                                        val q = lastSearchQuery
                                        if (q != null) runSearch(q)
                                        else loadCategory(categoriaSeleccionada.ifBlank { categorias.firstOrNull()?.label.orEmpty() })
                                    },
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reintentar")
                                }
                            }
                        }
                    }
                }
                resultadosGrilla.isEmpty() -> {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Movie,
                                contentDescription = null,
                                tint = extra.mutedText,
                                modifier = Modifier.size(40.dp),
                            )
                            Text(
                                text = if (lastSearchQuery != null) {
                                    "No hubo resultados para \"$lastSearchQuery\"."
                                } else {
                                    "No se encontraron tarjetas en esta sección. Revisa los selectores CSS de la fuente."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = extra.mutedText,
                                textAlign = TextAlign.Center,
                            )
                            TextButton(onClick = onOpenSourcesSheet) {
                                Text("Revisar fuente (${fuentes.size})")
                            }
                        }
                    }
                }
                else -> {
                    items(resultadosGrilla, key = { it.urlDetalle }) { video ->
                        TarjetaPortadaCatalogo(
                            video = video,
                            onClick = { onAbrirContenido(video.urlDetalle, video.titulo, video.urlPortada) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyNoSourceCard(
    onAddSource: () -> Unit,
    onOpenDirectUrl: () -> Unit,
) {
    val extra = LocalChatColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border, RoundedCornerShape(22.dp)),
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(extra.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.VideoLibrary,
                    contentDescription = null,
                    tint = extra.accent,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(
                text = "Configura tu primera fuente HTTPS",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Añade un catálogo HTTPS compatible o reproduce un enlace directo .m3u8, .mpd, .mp4 o página web con extracción sin anuncios y blindaje SSRF.",
                style = MaterialTheme.typography.bodySmall,
                color = extra.mutedText,
                textAlign = TextAlign.Center,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onAddSource,
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("video_empty_add_source"),
                ) {
                    Text("Añadir fuente")
                }
                OutlinedButton(
                    onClick = onOpenDirectUrl,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("video_empty_direct_url"),
                ) {
                    Text("Enlace HTTPS")
                }
            }
        }
    }
}

@Composable
private fun TarjetaSeguirViendo(
    progreso: ProgresoVideoEntity,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val extra = LocalChatColors.current
    Column(
        modifier = Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (VideoSecurityPolicy.isSafeHttpsUrl(progreso.urlPortada)) {
                AsyncImage(
                    model = progreso.urlPortada,
                    contentDescription = progreso.titulo,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = extra.mutedText,
                    modifier = Modifier.align(Alignment.Center).size(32.dp),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)),
                        ),
                    ),
            )
            IconButton(
                onClick = onRemove,
                modifier = Modifier.align(Alignment.TopEnd),
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = "Quitar de seguir viendo",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
            ) {
                Text(
                    text = buildString {
                        append("Ep. ${progreso.numeroEpisodio}")
                        if (progreso.posicionMs > 0L) {
                            append(" · ")
                            append(formatVideoDurationMs(progreso.posicionMs))
                        }
                    },
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (progreso.fraccionProgreso > 0f) {
                LinearProgressIndicator(
                    progress = { progreso.fraccionProgreso },
                    color = extra.accent,
                    trackColor = Color.White.copy(alpha = 0.3f),
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = progreso.titulo,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TarjetaPortadaCatalogo(
    video: ResultadoVideo,
    onClick: () -> Unit,
) {
    val extra = LocalChatColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (VideoSecurityPolicy.isSafeHttpsUrl(video.urlPortada)) {
                AsyncImage(
                    model = video.urlPortada,
                    contentDescription = video.titulo,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Outlined.Movie,
                    contentDescription = null,
                    tint = extra.mutedText,
                    modifier = Modifier.align(Alignment.Center).size(36.dp),
                )
            }
            if (video.etiqueta.isNotBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                ) {
                    Text(
                        text = video.etiqueta,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = video.titulo,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
