package com.example.data.video

import org.json.JSONArray
import org.json.JSONObject

data class ResultadoVideo(
    val titulo: String,
    val urlDetalle: String,
    val urlPortada: String,
    val etiqueta: String = "",
)

data class Episodio(
    val numero: Int,
    val titulo: String,
    val urlPaginaEpisodio: String,
)

data class ExtractedStream(
    val streamUrl: String,
    val refererUrl: String,
)

data class VideoCategory(
    val label: String,
    val url: String,
)

data class FuenteVideo(
    val id: Long = 0L,
    val nombre: String,
    val urlBase: String,
    val rutaBusqueda: String = "/?s={query}",
    val selectorTarjeta: String = "article.post, div.movie-item, li.item, div.item",
    val selectorTitulo: String = "h2.title, h3.title, a.title, h2, h3",
    val selectorEnlace: String = "a[href]",
    val selectorImagen: String = "img",
    val categorias: List<VideoCategory> = defaultCategoriesFor(urlBase),
    val activa: Boolean = false,
    val creadaEn: Long = System.currentTimeMillis(),
) {
    fun buildSearchUrl(query: String, encodedQuery: String): String {
        val template = rutaBusqueda.trim().ifBlank { "/?s={query}" }
        return if (template.contains("{query}")) {
            val path = template.replace("{query}", encodedQuery)
            if (path.startsWith("https://", ignoreCase = true)) path
            else "${urlBase.trimEnd('/')}/${path.trimStart('/')}"
        } else {
            val sep = if (template.contains('?')) "&" else "?"
            "${urlBase.trimEnd('/')}/${template.trimStart('/')}${sep}s=$encodedQuery"
        }
    }

    companion object {
        fun defaultCategoriesFor(baseUrl: String): List<VideoCategory> {
            val clean = baseUrl.trimEnd('/')
            return listOf(
                VideoCategory("Estrenos", "$clean/estrenos"),
                VideoCategory("Películas", "$clean/peliculas"),
                VideoCategory("Series", "$clean/series"),
                VideoCategory("Anime", "$clean/anime"),
            )
        }

        fun encodeCategoriesJson(categories: List<VideoCategory>): String {
            val arr = JSONArray()
            categories.forEach { cat ->
                if (cat.label.isNotBlank() && cat.url.isNotBlank()) {
                    arr.put(
                        JSONObject()
                            .put("label", cat.label.trim())
                            .put("url", cat.url.trim()),
                    )
                }
            }
            return arr.toString()
        }

        fun decodeCategoriesJson(json: String, fallbackBaseUrl: String): List<VideoCategory> {
            val parsed = runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val label = obj.optString("label").trim()
                        val url = obj.optString("url").trim()
                        if (label.isNotEmpty() && VideoSecurityPolicy.isSafeHttpsUrl(url)) {
                            add(VideoCategory(label, url))
                        }
                    }
                }
            }.getOrDefault(emptyList())
            return parsed.ifEmpty { defaultCategoriesFor(fallbackBaseUrl) }
        }
    }
}

enum class PlaybackSpeedOption(val speed: Float, val label: String) {
    SLOW(0.75f, "0.75×"),
    NORMAL(1.0f, "1×"),
    FAST_125(1.25f, "1.25×"),
    FAST_150(1.5f, "1.5×"),
    DOUBLE(2.0f, "2×"),
}

fun formatVideoDurationMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
    }
}
