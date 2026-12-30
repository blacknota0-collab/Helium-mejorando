package com.example.data.video

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Connection
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Fetches catalog listings, search results, and episode lists over HTTPS using Jsoup.
 * Every initial URL and HTTP redirect target is checked against [VideoSecurityPolicy]
 * (HTTPS-only + DNS public-IP verification) so servers cannot redirect into private networks.
 */
class BuscadorCatalogo {

    suspend fun buscar(fuente: FuenteVideo, query: String): Result<List<ResultadoVideo>> =
        withContext(Dispatchers.IO) {
            val cleanQuery = query.trim().take(160)
            if (cleanQuery.isEmpty()) return@withContext Result.success(emptyList())
            val encoded = URLEncoder.encode(cleanQuery, StandardCharsets.UTF_8.name())
            val urlBusqueda = fuente.buildSearchUrl(cleanQuery, encoded)
            extraerDesdeUrl(urlBusqueda, fuente)
        }

    suspend fun obtenerPorCategoria(
        urlCategoria: String,
        fuente: FuenteVideo,
    ): Result<List<ResultadoVideo>> = withContext(Dispatchers.IO) {
        extraerDesdeUrl(urlCategoria, fuente)
    }

    private fun extraerDesdeUrl(
        url: String,
        fuente: FuenteVideo,
    ): Result<List<ResultadoVideo>> = runCatching {
        val documento = fetchValidatedDocument(url)
        val tarjetas = runCatching { documento.select(fuente.selectorTarjeta) }
            .getOrElse { documento.select("article.post, div.movie-item") }

        val vistos = HashSet<String>()
        val resultados = mutableListOf<ResultadoVideo>()
        for (tarjeta in tarjetas) {
            val titulo = runCatching { tarjeta.select(fuente.selectorTitulo).first()?.text() }
                .getOrNull()
                ?.trim()
                ?.ifBlank { tarjeta.select("a").attr("title").trim() }
                .orEmpty()

            val enlace = runCatching { tarjeta.select(fuente.selectorEnlace).first()?.attr("abs:href") }
                .getOrNull()
                ?.trim()
                .orEmpty()

            val imgElement = runCatching { tarjeta.select(fuente.selectorImagen).first() }.getOrNull()
            val portadaRaw = imgElement?.let { img ->
                listOf("abs:data-src", "abs:data-lazy-src", "abs:src")
                    .firstNotNullOfOrNull { attr -> img.attr(attr).trim().takeIf { it.isNotEmpty() } }
            }.orEmpty()
            val portadaSegura = if (VideoSecurityPolicy.isSafeHttpsUrl(portadaRaw)) portadaRaw else ""

            if (titulo.isNotEmpty() &&
                VideoSecurityPolicy.isSafeHttpsUrl(enlace) &&
                !VideoSecurityPolicy.isAdOrTrackerUrl(enlace) &&
                vistos.add(enlace)
            ) {
                val badge = tarjeta.select(".quality, .year, .calidad, .type").first()?.text()?.trim().orEmpty().take(18)
                resultados.add(
                    ResultadoVideo(
                        titulo = titulo.take(160),
                        urlDetalle = enlace,
                        urlPortada = portadaSegura,
                        etiqueta = badge,
                    ),
                )
            }
            if (resultados.size >= 60) break
        }
        resultados
    }

    companion object {
        fun fetchValidatedDocument(startUrl: String, timeoutMs: Int = 10_000): Document {
            var currentUrl = startUrl.trim()
            repeat(VideoSecurityPolicy.MAX_REDIRECT_HOPS + 1) { hop ->
                val uri = VideoSecurityPolicy.parseHttpsUri(currentUrl)
                    ?: error("Enlace no permitido: solo se acepta HTTPS público.")
                if (!VideoSecurityPolicy.resolvesToPublicAddressesOnly(uri.host)) {
                    error("Host bloqueado por seguridad: ${uri.host}")
                }
                val response = Jsoup.connect(currentUrl)
                    .userAgent(VideoSecurityPolicy.MOBILE_USER_AGENT)
                    .timeout(timeoutMs)
                    .followRedirects(false)
                    .ignoreHttpErrors(false)
                    .maxBodySize(3 * 1024 * 1024)
                    .method(Connection.Method.GET)
                    .execute()

                val status = response.statusCode()
                if (status in 300..399) {
                    val location = response.header("Location")?.trim().orEmpty()
                    if (location.isEmpty() || hop >= VideoSecurityPolicy.MAX_REDIRECT_HOPS) {
                        error("Demasiadas redirecciones al leer el catálogo.")
                    }
                    val resolved = runCatching { URI(currentUrl).resolve(location).toString() }
                        .getOrNull()
                        ?: error("Redirección inválida.")
                    currentUrl = resolved
                } else {
                    val contentType = response.contentType()?.lowercase().orEmpty()
                    val isReadableDoc = contentType.isEmpty() ||
                        contentType.contains("text/html") ||
                        contentType.contains("application/xhtml") ||
                        contentType.contains("text/plain") ||
                        contentType.contains("xml")
                    if (!isReadableDoc) {
                        error("Tipo de respuesta no permitido: $contentType")
                    }
                    return response.parse()
                }
            }
            error("No se pudo cargar el catálogo HTTPS.")
        }
    }
}

object ExtractorEpisodios {
    private val episodeNumberRegex = Regex("""(?i)(?:ep(?:isodio)?|cap(?:[ií]tulo)?|x|\b)(\d{1,4})\s*$""")

    suspend fun extraerListaEpisodios(
        urlDetalle: String,
        tituloContenido: String,
    ): List<Episodio> = withContext(Dispatchers.IO) {
        if (!VideoSecurityPolicy.isSafeHttpsUrl(urlDetalle)) {
            return@withContext emptyList()
        }
        if (VideoSecurityPolicy.isVideoStreamUrl(urlDetalle)) {
            return@withContext listOf(
                Episodio(numero = 1, titulo = tituloContenido.ifBlank { "Video directo" }, urlPaginaEpisodio = urlDetalle),
            )
        }
        try {
            val documento = BuscadorCatalogo.fetchValidatedDocument(urlDetalle)
            val enlacesCandidatos = documento.select(
                "ul.episodes a, div.episodes a, ul.episodios a, div.episodios a, div.seasons a, " +
                    "a[href*='episodio'], a[href*='capitulo'], a[href*='episode']",
            )
            val episodiosEncontrados = enlacesCandidatos
                .mapNotNull { elemento ->
                    val href = elemento.attr("abs:href").trim()
                    val texto = elemento.text().trim()
                    if (href.isNotEmpty() &&
                        href != urlDetalle &&
                        VideoSecurityPolicy.isSafeHttpsUrl(href) &&
                        !VideoSecurityPolicy.isAdOrTrackerUrl(href)
                    ) {
                        href to texto
                    } else null
                }
                .distinctBy { it.first }
                .take(300)
                .mapIndexed { index, (urlCap, textoCap) ->
                    val numeroDetectado = episodeNumberRegex.find(textoCap)
                        ?.groupValues?.get(1)?.toIntOrNull()
                        ?: Regex("""(\d{1,4})""").find(urlCap.substringAfterLast('/'))
                            ?.groupValues?.get(1)?.toIntOrNull()
                        ?: (index + 1)
                    Episodio(
                        numero = numeroDetectado,
                        titulo = textoCap.ifEmpty { "Episodio $numeroDetectado" }.take(120),
                        urlPaginaEpisodio = urlCap,
                    )
                }
            if (episodiosEncontrados.size > 1) {
                return@withContext episodiosEncontrados.sortedBy { it.numero }
            }
        } catch (_: Exception) {
            // Fall back to single movie/page playback below
        }
        return@withContext listOf(
            Episodio(
                numero = 1,
                titulo = tituloContenido.ifBlank { "Reproducir" },
                urlPaginaEpisodio = urlDetalle,
            ),
        )
    }
}
