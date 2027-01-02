package com.example.ui.screens.video

import com.example.ui.viewmodel.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.video.BuscadorCatalogo
import com.example.data.video.Episodio
import com.example.data.video.ExtractorEpisodios
import com.example.data.video.ExtractorNativo
import com.example.data.video.FuenteVideo
import com.example.data.video.VideoRepository
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.closeVideoStudio
import com.example.ui.viewmodel.releaseLlmForVideo
import com.example.ui.viewmodel.resolveVideoTitleWithLocalAi
import kotlinx.coroutines.launch

sealed interface PantallaVideoState {
    data object Catalogo : PantallaVideoState
    data class Reproduciendo(
        val idContenido: String,
        val tituloContenido: String,
        val urlPortada: String,
        val episodios: List<Episodio>,
        val indiceInicial: Int,
        val posicionInicialMs: Long,
    ) : PantallaVideoState
}

@Composable
fun VideoStudioView(
    hasLlmModel: Boolean,
    viewModel: ChatLocalViewModel,
) {
    val context = LocalContext.current
    val buscadorCatalogo = remember { BuscadorCatalogo() }
    val extractorNativo = remember(context) { ExtractorNativo(context.applicationContext) }

    ModuloVideosApp(
        videoRepository = viewModel.videoRepository,
        buscadorCatalogo = buscadorCatalogo,
        extractorNativo = extractorNativo,
        hasLlmModel = hasLlmModel,
        onResolveTitleWithAi = { description -> viewModel.resolveVideoTitleWithLocalAi(description) },
        onReleaseLlmForVideo = { viewModel.releaseLlmForVideo() },
        onShowToast = { msg -> viewModel.emitToast(msg) },
        onCloseStudio = { viewModel.closeVideoStudio() },
    )
}

@Composable
fun ModuloVideosApp(
    videoRepository: VideoRepository,
    buscadorCatalogo: BuscadorCatalogo,
    extractorNativo: ExtractorNativo,
    hasLlmModel: Boolean,
    onResolveTitleWithAi: suspend (String) -> Result<String>,
    onReleaseLlmForVideo: suspend () -> Unit,
    onShowToast: (String) -> Unit,
    onCloseStudio: () -> Unit,
    extraerListaEpisodios: suspend (urlDetalle: String, titulo: String) -> List<Episodio> = { url, tit ->
        ExtractorEpisodios.extraerListaEpisodios(url, tit)
    },
) {
    val extra = LocalChatColors.current
    val scope = rememberCoroutineScope()

    val seguirViendo by videoRepository.seguirViendo.collectAsStateWithLifecycle(initialValue = emptyList())
    val fuentes by videoRepository.fuentes.collectAsStateWithLifecycle(initialValue = emptyList())
    val fuenteActiva = remember(fuentes) { fuentes.firstOrNull { it.activa } ?: fuentes.firstOrNull() }

    var estadoPantalla by remember { mutableStateOf<PantallaVideoState>(PantallaVideoState.Catalogo) }
    var preparandoContenido by remember { mutableStateOf(false) }

    var showSourcesSheet by remember { mutableStateOf(false) }
    var showDirectUrlDialog by remember { mutableStateOf(false) }
    var editingSource by remember { mutableStateOf<Pair<Boolean, FuenteVideo?>>(false to null) }

    fun abrirContenido(urlDetalle: String, titulo: String, urlPortada: String) {
        scope.launch {
            preparandoContenido = true
            val progresoPrevio = videoRepository.obtenerProgreso(urlDetalle)
            val listaCapitulos = extraerListaEpisodios(urlDetalle, titulo)
            preparandoContenido = false
            if (listaCapitulos.isEmpty()) {
                onShowToast("El enlace no es HTTPS público o no contiene video.")
                return@launch
            }
            val indiceSeguro = (progresoPrevio?.indiceEpisodio ?: 0).coerceIn(0, listaCapitulos.lastIndex)
            val minutoGuardado = progresoPrevio?.posicionMs ?: 0L
            estadoPantalla = PantallaVideoState.Reproduciendo(
                idContenido = urlDetalle,
                tituloContenido = titulo,
                urlPortada = urlPortada,
                episodios = listaCapitulos,
                indiceInicial = indiceSeguro,
                posicionInicialMs = minutoGuardado,
            )
        }
    }

    BackHandler(enabled = estadoPantalla is PantallaVideoState.Catalogo && !preparandoContenido) {
        onCloseStudio()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (val estado = estadoPantalla) {
            is PantallaVideoState.Catalogo -> {
                PantallaCatalogoVideos(
                    listaSeguirViendo = seguirViendo,
                    fuentes = fuentes,
                    fuenteActiva = fuenteActiva,
                    hasLlmModel = hasLlmModel,
                    buscadorCatalogo = buscadorCatalogo,
                    onResolveTitleWithAi = onResolveTitleWithAi,
                    onAbrirContenido = { url, tit, cover -> abrirContenido(url, tit, cover) },
                    onEliminarProgreso = { id ->
                        scope.launch { videoRepository.eliminarProgreso(id) }
                    },
                    onLimpiarHistorial = {
                        scope.launch {
                            videoRepository.limpiarHistorial()
                            onShowToast("Historial limpiado")
                        }
                    },
                    onOpenSourcesSheet = { showSourcesSheet = true },
                    onOpenAddSource = { editingSource = true to null },
                    onOpenDirectUrl = { showDirectUrlDialog = true },
                    onBack = onCloseStudio,
                )
            }
            is PantallaVideoState.Reproduciendo -> {
                ReproductorConEpisodios(
                    idSerieOPelicula = estado.idContenido,
                    tituloContenido = estado.tituloContenido,
                    urlPortada = estado.urlPortada,
                    listaEpisodios = estado.episodios,
                    indiceInicial = estado.indiceInicial,
                    posicionInicialMs = estado.posicionInicialMs,
                    videoRepository = videoRepository,
                    extractorNativo = extractorNativo,
                    onReleaseLlmForVideo = onReleaseLlmForVideo,
                    onCerrarReproductor = {
                        estadoPantalla = PantallaVideoState.Catalogo
                    },
                )
            }
        }

        if (preparandoContenido) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(color = extra.accent)
                    Text("Preparando episodios…", color = Color.White)
                }
            }
        }
    }

    if (showDirectUrlDialog) {
        DirectUrlDialog(
            onOpenUrl = { url, title ->
                showDirectUrlDialog = false
                abrirContenido(url, title, "")
            },
            onDismiss = { showDirectUrlDialog = false },
        )
    }

    if (showSourcesSheet) {
        SourcesManagerSheet(
            sources = fuentes,
            onSelectSource = { src ->
                scope.launch {
                    videoRepository.activarFuente(src.id)
                    showSourcesSheet = false
                }
            },
            onAddNew = {
                showSourcesSheet = false
                editingSource = true to null
            },
            onEditSource = { src ->
                showSourcesSheet = false
                editingSource = true to src
            },
            onDeleteSource = { src ->
                scope.launch {
                    videoRepository.eliminarFuente(src.id)
                    onShowToast("Fuente eliminada")
                }
            },
            onDismiss = { showSourcesSheet = false },
        )
    }

    if (editingSource.first) {
        SourceConfigDialog(
            initialSource = editingSource.second,
            onSave = { fuente ->
                scope.launch {
                    videoRepository.guardarFuente(fuente)
                        .onSuccess {
                            editingSource = false to null
                            onShowToast("Fuente HTTPS guardada")
                        }
                        .onFailure { err ->
                            onShowToast(err.message ?: "No se pudo guardar la fuente")
                        }
                }
            },
            onDismiss = { editingSource = false to null },
        )
    }
}
