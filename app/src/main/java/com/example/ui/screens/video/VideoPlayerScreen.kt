package com.example.ui.screens.video

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.example.data.security.NetworkShield
import com.example.data.video.Episodio
import com.example.data.video.ExtractedStream
import com.example.data.video.ExtractorNativo
import com.example.data.video.PlaybackSpeedOption
import com.example.data.video.ProgresoVideoEntity
import com.example.data.video.ValidadorVideo
import com.example.data.video.VideoRepository
import com.example.ui.theme.LocalChatColors
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

tailrec fun Context.encontrarActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.encontrarActivity()
    else -> null
}

@Composable
fun ModoPantallaCompletaHorizontal() {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val activity = context.encontrarActivity() ?: return@DisposableEffect onDispose {}
        val orientacionOriginal = activity.requestedOrientation
        val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            activity.requestedOrientation = orientacionOriginal
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReproductorConEpisodios(
    idSerieOPelicula: String,
    tituloContenido: String,
    urlPortada: String,
    listaEpisodios: List<Episodio>,
    indiceInicial: Int,
    posicionInicialMs: Long,
    videoRepository: VideoRepository,
    extractorNativo: ExtractorNativo,
    onReleaseLlmForVideo: suspend () -> Unit,
    onCerrarReproductor: () -> Unit,
) {
    ModoPantallaCompletaHorizontal()

    val extra = LocalChatColors.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var indiceActual by remember { mutableIntStateOf(indiceInicial.coerceIn(0, (listaEpisodios.size - 1).coerceAtLeast(0))) }
    var cargandoEstado by remember { mutableStateOf<String?>("Liberando memoria IA…") }
    var errorReproduccion by remember { mutableStateOf<String?>(null) }
    var mostrarListaCapitulos by remember { mutableStateOf(false) }
    var controlsLocked by remember { mutableStateOf(false) }
    var speedOption by remember { mutableStateOf(PlaybackSpeedOption.NORMAL) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    val activeStreamRef = remember {
        AtomicReference<ExtractedStream?>(null)
    }

    val episodioActual = listaEpisodios.getOrNull(indiceActual)
    val haySiguiente = indiceActual < listaEpisodios.lastIndex

    val exoPlayer = remember {
        ValidadorVideo.crearReproductorSeguro(
            context = context,
            streamProvider = { activeStreamRef.get() },
        )
    }

    suspend fun persistProgress(epIndex: Int, positionMs: Long, durationMs: Long) {
        if (positionMs <= 0L) return
        val ep = listaEpisodios.getOrNull(epIndex)
        videoRepository.guardarProgreso(
            ProgresoVideoEntity(
                idContenido = idSerieOPelicula,
                titulo = tituloContenido,
                urlPortada = urlPortada,
                indiceEpisodio = epIndex,
                numeroEpisodio = ep?.numero ?: (epIndex + 1),
                posicionMs = positionMs,
                duracionMs = durationMs.coerceAtLeast(0L),
                urlFuenteOrigen = ep?.urlPaginaEpisodio.orEmpty(),
            ),
        )
    }

    fun cargarEpisodio(nuevoIndice: Int, posicionMs: Long = 0L) {
        val destino = listaEpisodios.getOrNull(nuevoIndice) ?: return
        scope.launch {
            if (exoPlayer.currentPosition > 0L) {
                persistProgress(indiceActual, exoPlayer.currentPosition, exoPlayer.duration)
            }
            errorReproduccion = null
            cargandoEstado = "Extrayendo flujo sin anuncios…"
            exoPlayer.pause()

            val extracted = extractorNativo.extraerFlujoVideo(destino.urlPaginaEpisodio)
            val uriSegura = ValidadorVideo.validarYLimpiarUrl(extracted?.streamUrl)
            if (uriSegura == null || extracted == null) {
                cargandoEstado = null
                errorReproduccion = "No se encontró un flujo HTTPS reproducible en este enlace (timeout o bloqueado por seguridad)."
                return@launch
            }

            indiceActual = nuevoIndice
            activeStreamRef.set(
                extracted.copy(
                    streamUrl = uriSegura.toString(),
                    refererUrl = extracted.refererUrl.ifBlank { destino.urlPaginaEpisodio },
                ),
            )
            cargandoEstado = if (extracted.blockedRequestsCount > 0) {
                "Preparando video (${extracted.blockedRequestsCount} bloqueos)…"
            } else {
                "Preparando video…"
            }
            val mediaItem = ValidadorVideo.crearMediaItem(
                uri = uriSegura,
                title = "$tituloContenido · Ep. ${destino.numero}",
            )
            exoPlayer.setMediaItem(mediaItem, posicionMs.coerceAtLeast(0L))
            exoPlayer.setPlaybackSpeed(speedOption.speed)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
            cargandoEstado = null
        }
    }

    BackHandler {
        if (mostrarListaCapitulos) {
            mostrarListaCapitulos = false
        } else if (controlsLocked) {
            controlsLocked = false
        } else {
            val pos = exoPlayer.currentPosition
            val dur = exoPlayer.duration
            scope.launch {
                withContext(NonCancellable) { persistProgress(indiceActual, pos, dur) }
                onCerrarReproductor()
            }
        }
    }

    LaunchedEffect(Unit) {
        cargandoEstado = "Liberando memoria IA…"
        onReleaseLlmForVideo()
        cargarEpisodio(indiceInicial, posicionInicialMs)
    }

    LaunchedEffect(speedOption, exoPlayer) {
        exoPlayer.setPlaybackSpeed(speedOption.speed)
    }

    LaunchedEffect(exoPlayer, indiceActual) {
        while (isActive) {
            delay(10_000L)
            if (exoPlayer.isPlaying && exoPlayer.currentPosition > 0L) {
                persistProgress(indiceActual, exoPlayer.currentPosition, exoPlayer.duration)
            }
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer, indiceActual) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                val pos = exoPlayer.currentPosition
                val dur = exoPlayer.duration
                exoPlayer.pause()
                scope.launch {
                    withContext(NonCancellable) { persistProgress(indiceActual, pos, dur) }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(exoPlayer, indiceActual) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> if (errorReproduccion == null) cargandoEstado = "Almacenando en búfer…"
                    Player.STATE_READY -> cargandoEstado = null
                    Player.STATE_ENDED -> {
                        cargandoEstado = null
                        if (haySiguiente) {
                            cargarEpisodio(indiceActual + 1, 0L)
                        }
                    }
                    else -> Unit
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                cargandoEstado = null
                val rawMessage = "Error de reproducción (${error.errorCodeName}). El enlace pudo haber caducado."
                errorReproduccion = NetworkShield.scrubSensitiveTokens(rawMessage)
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            activeStreamRef.set(null)
            val pos = exoPlayer.currentPosition
            val dur = exoPlayer.duration
            val epIdx = indiceActual
            exoPlayer.stop()
            exoPlayer.release()
            if (pos > 0L) {
                scope.launch {
                    withContext(NonCancellable) { persistProgress(epIdx, pos, dur) }
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = !controlsLocked
                    keepScreenOn = true
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.useController = !controlsLocked
            },
        )

        AnimatedVisibility(
            visible = cargandoEstado != null && errorReproduccion == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(color = extra.accent)
                    Text(
                        text = cargandoEstado.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        errorReproduccion?.let { message ->
            Surface(
                color = Color(0xFF18181B).copy(alpha = 0.94f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = message,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onCerrarReproductor) {
                            Text("Cerrar", color = Color.White)
                        }
                        Button(
                            onClick = { cargarEpisodio(indiceActual, exoPlayer.currentPosition.coerceAtLeast(0L)) },
                            colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Reintentar")
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                    ),
                )
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    if (!controlsLocked) {
                        IconButton(
                            onClick = {
                                val pos = exoPlayer.currentPosition
                                val dur = exoPlayer.duration
                                scope.launch {
                                    withContext(NonCancellable) { persistProgress(indiceActual, pos, dur) }
                                    onCerrarReproductor()
                                }
                            },
                            modifier = Modifier.testTag("video_player_back_btn"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tituloContenido,
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            episodioActual?.let { ep ->
                                Text(
                                    text = "Ep. ${ep.numero}: ${ep.titulo}",
                                    color = Color.White.copy(alpha = 0.78f),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!controlsLocked) {
                        Box {
                            FilledTonalButton(
                                onClick = { showSpeedMenu = true },
                                modifier = Modifier.padding(end = 4.dp).testTag("video_player_speed_btn"),
                            ) {
                                Icon(Icons.Outlined.Speed, contentDescription = "Velocidad de reproducción")
                                Spacer(Modifier.width(4.dp))
                                Text(speedOption.label)
                            }
                            DropdownMenu(
                                expanded = showSpeedMenu,
                                onDismissRequest = { showSpeedMenu = false },
                            ) {
                                PlaybackSpeedOption.entries.forEach { opt ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = opt.label,
                                                fontWeight = if (opt == speedOption) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = {
                                            speedOption = opt
                                            showSpeedMenu = false
                                        },
                                    )
                                }
                            }
                        }

                        if (listaEpisodios.size > 1) {
                            IconButton(
                                onClick = { mostrarListaCapitulos = true },
                                enabled = cargandoEstado == null,
                                modifier = Modifier.testTag("video_player_episodes_btn"),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Episodios", tint = Color.White)
                            }
                        }

                        if (haySiguiente) {
                            FilledTonalButton(
                                onClick = { cargarEpisodio(indiceActual + 1, 0L) },
                                enabled = cargandoEstado == null,
                                modifier = Modifier.testTag("video_player_next_btn"),
                            ) {
                                Icon(Icons.Default.SkipNext, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Siguiente")
                            }
                        }
                    }

                    IconButton(
                        onClick = { controlsLocked = !controlsLocked },
                        modifier = Modifier.testTag("video_player_lock_btn"),
                    ) {
                        Icon(
                            imageVector = if (controlsLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = if (controlsLocked) "Desbloquear controles" else "Bloquear controles",
                            tint = if (controlsLocked) extra.accent else Color.White,
                        )
                    }
                }
            }
        }

        if (mostrarListaCapitulos) {
            ModalBottomSheet(
                onDismissRequest = { mostrarListaCapitulos = false },
                containerColor = Color(0xFF18181B),
                contentColor = Color.White,
            ) {
                Text(
                    text = "Episodios (${listaEpisodios.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).padding(bottom = 18.dp),
                ) {
                    itemsIndexed(listaEpisodios, key = { idx, ep -> "${ep.urlPaginaEpisodio}_$idx" }) { index, ep ->
                        val esActual = index == indiceActual
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = {
                                Text(
                                    text = "Episodio ${ep.numero}: ${ep.titulo}",
                                    color = if (esActual) extra.accent else Color.White,
                                    fontWeight = if (esActual) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingContent = {
                                if (esActual) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Reproduciendo", tint = extra.accent)
                                } else {
                                    Text("${ep.numero}", color = Color.LightGray)
                                }
                            },
                            modifier = Modifier.clickable {
                                mostrarListaCapitulos = false
                                if (!esActual) cargarEpisodio(index, 0L)
                            },
                        )
                    }
                }
            }
        }
    }
}
