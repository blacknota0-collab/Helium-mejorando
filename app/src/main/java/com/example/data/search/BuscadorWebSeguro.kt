package com.example.data.search

import com.example.data.security.SafetyReport
import com.example.data.security.SafetyRiskLevel
import com.example.data.security.WebSafetyGuard
import com.example.data.video.BuscadorCatalogo
import com.example.data.video.VideoSecurityPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

enum class SearchEngineProvider(val label: String, val subtitle: String) {
    WEB_DDG("Web", "DuckDuckGo sin rastreadores"),
    WIKIPEDIA_ES("Wikipedia ES", "Enciclopedia en español"),
    WIKIPEDIA_EN("Wikipedia EN", "English encyclopedia"),
}

data class SearchResultItem(
    val titulo: String,
    val url: String,
    val dominio: String,
    val resumen: String,
    val securityFlags: List<String>,
    val riskLevel: SafetyRiskLevel,
    val isPunycode: Boolean = false,
)

data class SafeSearchResponse(
    val provider: SearchEngineProvider,
    val query: String,
    val items: List<SearchResultItem>,
    val blockedLinksCount: Int,
    val sanitizedItemsCount: Int,
    val suspiciousItemsCount: Int,
)

data class SafePageContent(
    val url: String,
    val dominio: String,
    val titulo: String,
    val textoLimpio: String,
    val report: SafetyReport,
    val hiddenElementsRemoved: Int,
)

/**
 * Private, tracker-free HTTPS search engine and safe plain-text page reader.
 *
 * Uses zero WebView and zero JavaScript execution:
 * - Every outbound request and redirect goes through [BuscadorCatalogo.fetchValidatedDocument]
 *   (HTTPS-only, ports 443/8443, public DNS verification on every hop, HTML/JSON size cap).
 * - Unwraps search redirect links and validates final destinations against [VideoSecurityPolicy]
 *   and [WebSafetyGuard] (blocks trackers, dangerous downloads, private IPs, and unsafe schemes).
 * - Strips scripts, hidden CSS elements, invisible Unicode, and prompt-injection payloads before
 *   showing results or passing text to the local on-device LLM.
 */
class BuscadorWebSeguro {

    suspend fun buscar(
        query: String,
        provider: SearchEngineProvider = SearchEngineProvider.WEB_DDG,
    ): Result<SafeSearchResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanQuery = WebSafetyGuard.sanitizeShortText(query, maxChars = 160)
            require(cleanQuery.isNotBlank()) { "Escribe qué quieres buscar." }
            when (provider) {
                SearchEngineProvider.WEB_DDG -> buscarDuckDuckGoHtml(cleanQuery)
                SearchEngineProvider.WIKIPEDIA_ES -> buscarWikipedia(cleanQuery, "es", provider)
                SearchEngineProvider.WIKIPEDIA_EN -> buscarWikipedia(cleanQuery, "en", provider)
            }
        }
    }

    suspend fun leerPaginaSegura(rawUrl: String): Result<SafePageContent> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = VideoSecurityPolicy.parseHttpsUri(rawUrl)
                ?: error("Enlace bloqueado: solo se permiten páginas HTTPS públicas.")
            require(!WebSafetyGuard.isDangerousDownloadUrl(rawUrl)) {
                "Enlace bloqueado: apunta a una descarga ejecutable o de riesgo."
            }
            require(!VideoSecurityPolicy.isAdOrTrackerUrl(rawUrl)) {
                "Enlace bloqueado: pertenece a publicidad o rastreo."
            }
            val doc = BuscadorCatalogo.fetchValidatedDocument(rawUrl, timeoutMs = 12_000)
            val removedElements = WebSafetyGuard.stripUnsafeAndHiddenHtml(doc)
            val rawTitle = doc.title().ifBlank { uri.host.orEmpty() }
            val titleReport = WebSafetyGuard.analyzeAndSanitize(rawTitle, maxChars = 160, preserveNewlines = false)

            // Prefer semantic main article text when available.
            val mainNode = doc.selectFirst("article, main, #mw-content-text, [role=main]") ?: doc.body()
            val rawBody = mainNode?.text().orEmpty()
            val bodyReport = WebSafetyGuard.analyzeAndSanitize(
                rawInput = rawBody,
                maxChars = WebSafetyGuard.DEFAULT_MAX_TEXT_CHARS,
                stripHtml = true,
                preserveNewlines = true,
            )

            val combinedFlags = (titleReport.flags + bodyReport.flags).distinct()
            val mergedLevel = when {
                bodyReport.riskLevel == SafetyRiskLevel.SUSPICIOUS || titleReport.riskLevel == SafetyRiskLevel.SUSPICIOUS ->
                    SafetyRiskLevel.SUSPICIOUS
                removedElements > 0 || bodyReport.wasModified || titleReport.wasModified ->
                    SafetyRiskLevel.SANITIZED
                else -> SafetyRiskLevel.SAFE
            }
            SafePageContent(
                url = uri.toString(),
                dominio = uri.host.orEmpty().lowercase(Locale.US),
                titulo = titleReport.cleanText.ifBlank { uri.host.orEmpty() },
                textoLimpio = bodyReport.cleanText.ifBlank { "No se encontró texto legible en esta página." },
                report = SafetyReport(
                    cleanText = bodyReport.cleanText,
                    riskLevel = mergedLevel,
                    flags = combinedFlags,
                    removedHiddenChars = titleReport.removedHiddenChars + bodyReport.removedHiddenChars,
                    wasModified = removedElements > 0 || titleReport.wasModified || bodyReport.wasModified,
                ),
                hiddenElementsRemoved = removedElements,
            )
        }
    }

    private fun buscarDuckDuckGoHtml(query: String): SafeSearchResponse {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val searchUrl = "https://html.duckduckgo.com/html/?q=$encoded"
        val doc = BuscadorCatalogo.fetchValidatedDocument(searchUrl, timeoutMs = 12_000)
        WebSafetyGuard.stripUnsafeAndHiddenHtml(doc)

        var blocked = 0
        var sanitized = 0
        var suspicious = 0
        val seen = HashSet<String>()
        val items = mutableListOf<SearchResultItem>()

        val nodes = doc.select("div.result, div.results_links")
        for (node in nodes) {
            val linkEl = node.selectFirst("a.result__a, h2 a[href]") ?: continue
            val rawHref = linkEl.attr("abs:href").ifBlank { linkEl.attr("href") }.trim()
            val resolvedUrl = unwrapDuckDuckGoUrl(rawHref)
            if (!VideoSecurityPolicy.isSafeHttpsUrl(resolvedUrl) ||
                VideoSecurityPolicy.isAdOrTrackerUrl(resolvedUrl) ||
                WebSafetyGuard.isDangerousDownloadUrl(resolvedUrl)
            ) {
                blocked++
                continue
            }
            if (!seen.add(resolvedUrl)) continue

            val titleReport = WebSafetyGuard.analyzeAndSanitize(linkEl.text(), maxChars = 160, preserveNewlines = false)
            val rawSnippet = node.selectFirst(".result__snippet")?.text().orEmpty()
            val snippetReport = WebSafetyGuard.analyzeAndSanitize(rawSnippet, maxChars = 360, preserveNewlines = false)
            val urlWarnings = WebSafetyGuard.inspectExternalUrl(resolvedUrl)
            val flags = (titleReport.flags + snippetReport.flags + urlWarnings).distinct()
            val punycode = WebSafetyGuard.isPunycodeHost(resolvedUrl)

            val level = when {
                punycode ||
                    titleReport.riskLevel == SafetyRiskLevel.SUSPICIOUS ||
                    snippetReport.riskLevel == SafetyRiskLevel.SUSPICIOUS -> SafetyRiskLevel.SUSPICIOUS
                flags.isNotEmpty() || titleReport.wasModified || snippetReport.wasModified -> SafetyRiskLevel.SANITIZED
                else -> SafetyRiskLevel.SAFE
            }
            when (level) {
                SafetyRiskLevel.SUSPICIOUS -> suspicious++
                SafetyRiskLevel.SANITIZED -> sanitized++
                SafetyRiskLevel.SAFE -> Unit
            }

            val host = VideoSecurityPolicy.parseHttpsUri(resolvedUrl)?.host.orEmpty().lowercase(Locale.US)
            if (titleReport.cleanText.isNotBlank()) {
                items += SearchResultItem(
                    titulo = titleReport.cleanText,
                    url = resolvedUrl,
                    dominio = host,
                    resumen = snippetReport.cleanText,
                    securityFlags = flags,
                    riskLevel = level,
                    isPunycode = punycode,
                )
            }
            if (items.size >= 20) break
        }

        return SafeSearchResponse(
            provider = SearchEngineProvider.WEB_DDG,
            query = query,
            items = items,
            blockedLinksCount = blocked,
            sanitizedItemsCount = sanitized,
            suspiciousItemsCount = suspicious,
        )
    }

    private fun buscarWikipedia(
        query: String,
        lang: String,
        provider: SearchEngineProvider,
    ): SafeSearchResponse {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val apiUrl = "https://$lang.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&format=json&utf8=1&srlimit=15"
        val jsonBody = fetchValidatedJson(apiUrl, timeoutMs = 10_000)
        val root = JSONObject(jsonBody)
        val arr = root.optJSONObject("query")?.optJSONArray("search")

        var sanitized = 0
        var suspicious = 0
        val items = mutableListOf<SearchResultItem>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rawTitle = obj.optString("title")
                val rawSnippet = obj.optString("snippet")
                val titleReport = WebSafetyGuard.analyzeAndSanitize(rawTitle, maxChars = 160, preserveNewlines = false)
                val snippetText = Jsoup.parse(rawSnippet).text()
                val snippetReport = WebSafetyGuard.analyzeAndSanitize(snippetText, maxChars = 360, preserveNewlines = false)
                val slug = URLEncoder.encode(rawTitle.replace(' ', '_'), StandardCharsets.UTF_8.name())
                val pageUrl = "https://$lang.wikipedia.org/wiki/$slug"
                if (!VideoSecurityPolicy.isSafeHttpsUrl(pageUrl)) continue

                val flags = (titleReport.flags + snippetReport.flags).distinct()
                val level = when {
                    titleReport.riskLevel == SafetyRiskLevel.SUSPICIOUS ||
                        snippetReport.riskLevel == SafetyRiskLevel.SUSPICIOUS -> SafetyRiskLevel.SUSPICIOUS
                    flags.isNotEmpty() -> SafetyRiskLevel.SANITIZED
                    else -> SafetyRiskLevel.SAFE
                }
                when (level) {
                    SafetyRiskLevel.SUSPICIOUS -> suspicious++
                    SafetyRiskLevel.SANITIZED -> sanitized++
                    SafetyRiskLevel.SAFE -> Unit
                }

                items += SearchResultItem(
                    titulo = titleReport.cleanText.ifBlank { rawTitle.take(120) },
                    url = pageUrl,
                    dominio = "$lang.wikipedia.org",
                    resumen = snippetReport.cleanText,
                    securityFlags = flags,
                    riskLevel = level,
                )
            }
        }

        return SafeSearchResponse(
            provider = provider,
            query = query,
            items = items,
            blockedLinksCount = 0,
            sanitizedItemsCount = sanitized,
            suspiciousItemsCount = suspicious,
        )
    }

    private fun fetchValidatedJson(startUrl: String, timeoutMs: Int): String {
        var currentUrl = startUrl.trim()
        repeat(VideoSecurityPolicy.MAX_REDIRECT_HOPS + 1) { hop ->
            val uri = VideoSecurityPolicy.parseHttpsUri(currentUrl)
                ?: error("Enlace no permitido: solo HTTPS público en puertos seguros.")
            if (!VideoSecurityPolicy.resolvesToPublicAddressesOnly(uri.host)) {
                error("Host bloqueado por seguridad: ${uri.host}")
            }
            val response = Jsoup.connect(currentUrl)
                .userAgent("ChatLocal-SafeSearch/1.0 (Android; HTTPS-only)")
                .ignoreContentType(true)
                .followRedirects(false)
                .timeout(timeoutMs)
                .maxBodySize(1 * 1024 * 1024)
                .execute()

            val status = response.statusCode()
            if (status in 300..399) {
                val location = response.header("Location")?.trim().orEmpty()
                if (location.isEmpty() || hop >= VideoSecurityPolicy.MAX_REDIRECT_HOPS) {
                    error("Demasiadas redirecciones al consultar el buscador.")
                }
                currentUrl = runCatching { URI(currentUrl).resolve(location).toString() }
                    .getOrNull() ?: error("Redirección inválida.")
            } else {
                val contentType = response.contentType()?.lowercase(Locale.US).orEmpty()
                if (contentType.isNotEmpty() && !contentType.contains("json") && !contentType.contains("text/plain")) {
                    error("Respuesta inesperada del buscador ($contentType).")
                }
                return response.body()
            }
        }
        error("No se pudo obtener respuesta del buscador.")
    }

    companion object {
        /** Extracts the real destination URL from DuckDuckGo's `/l/?uddg=...` redirect wrapper. */
        fun unwrapDuckDuckGoUrl(rawHref: String): String {
            val trimmed = rawHref.trim()
            if (trimmed.isEmpty()) return ""
            val normalized = when {
                trimmed.startsWith("//") -> "https:$trimmed"
                trimmed.startsWith("/") -> "https://duckduckgo.com$trimmed"
                else -> trimmed
            }
            val uri = runCatching { URI(normalized) }.getOrNull() ?: return ""
            val query = uri.rawQuery ?: return normalized
            val uddg = query.split('&')
                .firstOrNull { it.startsWith("uddg=") }
                ?.substringAfter("uddg=")
                ?: return normalized
            return runCatching {
                URLDecoder.decode(uddg, StandardCharsets.UTF_8.name())
            }.getOrDefault("")
        }
    }
}
