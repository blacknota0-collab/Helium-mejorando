package com.example.data.video

import com.example.ui.viewmodel.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Repository abstracting Room DAOs from ViewModel and Compose UI.
 * Validates all persisted URLs against [VideoSecurityPolicy].
 */
class VideoRepository(
    private val progresoDao: ProgresoVideoDao,
    private val fuenteDao: FuenteVideoDao,
) {
    val seguirViendo: Flow<List<ProgresoVideoEntity>> = progresoDao.observarSeguirViendo()

    val fuentes: Flow<List<FuenteVideo>> = fuenteDao.observarFuentes().map { list ->
        list.map { it.toDomain() }
    }

    suspend fun obtenerProgreso(idContenido: String): ProgresoVideoEntity? =
        progresoDao.obtenerProgreso(idContenido)

    suspend fun guardarProgreso(progreso: ProgresoVideoEntity) {
        if (!VideoSecurityPolicy.isSafeHttpsUrl(progreso.idContenido)) return
        val safeCover = if (VideoSecurityPolicy.isSafeHttpsUrl(progreso.urlPortada)) progreso.urlPortada else ""
        val safeOrigin = if (VideoSecurityPolicy.isSafeHttpsUrl(progreso.urlFuenteOrigen)) progreso.urlFuenteOrigen else ""
        progresoDao.guardarProgreso(
            progreso.copy(
                titulo = progreso.titulo.trim().take(200),
                urlPortada = safeCover,
                urlFuenteOrigen = safeOrigin,
                posicionMs = progreso.posicionMs.coerceAtLeast(0L),
                duracionMs = progreso.duracionMs.coerceAtLeast(0L),
                ultimaActualizacion = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun eliminarProgreso(idContenido: String) = progresoDao.eliminarProgreso(idContenido)

    suspend fun limpiarHistorial() = progresoDao.limpiarHistorial()

    suspend fun guardarFuente(fuente: FuenteVideo): Result<Long> = runCatching {
        val normalizedBase = VideoSecurityPolicy.normalizeHttpsBaseUrl(fuente.urlBase)
            ?: error("La fuente debe usar HTTPS público y válido (sin localhost ni IPs privadas).")
        val safeCategories = fuente.categorias.filter {
            it.label.isNotBlank() && VideoSecurityPolicy.isSafeHttpsUrl(it.url)
        }.ifEmpty { FuenteVideo.defaultCategoriesFor(normalizedBase) }

        val entity = FuenteVideoEntity(
            id = fuente.id,
            nombre = fuente.nombre.trim().ifBlank { normalizedBase.removePrefix("https://") }.take(60),
            urlBase = normalizedBase,
            rutaBusqueda = fuente.rutaBusqueda.trim().ifBlank { "/?s={query}" }.take(200),
            selectorTarjeta = fuente.selectorTarjeta.trim().ifBlank { "article.post, div.movie-item" }.take(200),
            selectorTitulo = fuente.selectorTitulo.trim().ifBlank { "h2.title, a.title, h2, h3" }.take(200),
            selectorEnlace = fuente.selectorEnlace.trim().ifBlank { "a[href]" }.take(120),
            selectorImagen = fuente.selectorImagen.trim().ifBlank { "img" }.take(120),
            categoriasJson = FuenteVideo.encodeCategoriesJson(safeCategories),
            activa = fuente.activa,
            creadaEn = fuente.creadaEn,
        )
        val savedId = fuenteDao.guardarFuente(entity)
        val finalId = if (fuente.id > 0L) fuente.id else savedId
        if (fuente.activa || fuenteDao.obtenerFuenteActiva() == null) {
            fuenteDao.marcarActiva(finalId)
        }
        finalId
    }

    suspend fun activarFuente(id: Long) = fuenteDao.marcarActiva(id)

    suspend fun eliminarFuente(id: Long) = fuenteDao.eliminarFuente(id)

    private fun FuenteVideoEntity.toDomain(): FuenteVideo = FuenteVideo(
        id = id,
        nombre = nombre,
        urlBase = urlBase,
        rutaBusqueda = rutaBusqueda,
        selectorTarjeta = selectorTarjeta,
        selectorTitulo = selectorTitulo,
        selectorEnlace = selectorEnlace,
        selectorImagen = selectorImagen,
        categorias = FuenteVideo.decodeCategoriesJson(categoriasJson, urlBase),
        activa = activa,
        creadaEn = creadaEn,
    )
}
