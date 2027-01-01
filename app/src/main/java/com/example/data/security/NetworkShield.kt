package com.example.data.security

import com.example.data.video.VideoSecurityPolicy
import okhttp3.ConnectionSpec
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.TlsVersion
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class ShieldMetrics(
    val blockedHosts: Int,
    val blockedRedirects: Int,
    val rateLimited: Int,
    val scrubbedMessages: Int,
    val totalVerifiedRequests: Int,
)

data class SafeHttpResponse(
    val finalUrl: String,
    val statusCode: Int,
    val contentType: String,
    val bodyText: String,
)

/**
 * Centralized IP, TLS, and API protection layer for outbound network traffic.
 *
 * Safeguards:
 * - Eliminates DNS-rebinding TOCTOU by validating every resolved IP inside OkHttp's [Dns] hook
 *   for the exact socket connection that sends the request.
 * - Forces TLS 1.2 / TLS 1.3 only (no cleartext, no SSLv3/TLS 1.0/1.1).
 * - Disables cookies (`CookieJar.NO_COOKIES`), disk caching, and automatic redirects.
 * - Re-validates HTTPS scheme, allowed ports (443/8443), optional API host allowlist, and public IPs
 *   on every redirect hop (max 3 hops).
 * - Enforces per-bucket sliding-window rate limits to protect user IP and prevent request loops.
 * - Caps response bodies using a streaming byte limiter to prevent memory exhaustion.
 * - Scrubs sensitive query params and token-like patterns from error messages and logs.
 */
object NetworkShield {

    val ALLOWED_DDG_HOSTS: Set<String> = setOf("html.duckduckgo.com", "duckduckgo.com")
    val ALLOWED_WIKIPEDIA_HOSTS: Set<String> = setOf("es.wikipedia.org", "en.wikipedia.org")

    private const val RATE_WINDOW_MS = 60_000L
    private const val DEFAULT_CONNECT_TIMEOUT_SEC = 8L
    private const val DEFAULT_READ_TIMEOUT_SEC = 10L
    private const val DEFAULT_CALL_TIMEOUT_SEC = 15L
    private const val COPY_BUFFER_BYTES = 8 * 1024

    private val blockedHostsCounter = AtomicInteger(0)
    private val blockedRedirectsCounter = AtomicInteger(0)
    private val rateLimitedCounter = AtomicInteger(0)
    private val scrubbedMessagesCounter = AtomicInteger(0)
    private val verifiedRequestsCounter = AtomicInteger(0)

    private val rateBuckets = ConcurrentHashMap<String, ArrayDeque<Long>>()

    private val strictTlsSpec: ConnectionSpec = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
        .tlsVersions(TlsVersion.TLS_1_3, TlsVersion.TLS_1_2)
        .build()

    private val sensitiveQueryParamRegex = Regex(
        """(?i)([?&](?:api[_-]?key|access[_-]?token|auth[_-]?token|token|key|secret|password|passwd|session[_-]?id|signature|sig)=)([^&#\s]+)""",
    )
    private val bearerHeaderRegex = Regex("""(?i)\bBearer\s+[A-Za-z0-9._\-+/=]{8,}""")
    private val commonTokenRegex = Regex("""\b(?:AIza[0-9A-Za-z_\-]{20,}|sk-[0-9A-Za-z_\-]{16,}|ghp_[0-9A-Za-z]{20,}|gho_[0-9A-Za-z]{20,}|xox[baprs]-[0-9A-Za-z\-]{12,})\b""")

    /**
     * OkHttp [Dns] implementation that blocks private/loopback/link-local/reserved IPs
     * right at socket connection time so DNS rebinding cannot bypass host checks.
     */
    val pinnedPublicDns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val cleanHost = hostname.trim().trimEnd('.')
            if (VideoSecurityPolicy.isPrivateOrLocalHost(cleanHost)) {
                blockedHostsCounter.incrementAndGet()
                throw UnknownHostException("Host privado o local bloqueado: $cleanHost")
            }
            val addresses = InetAddress.getAllByName(cleanHost)
            if (addresses.isEmpty() || addresses.any { VideoSecurityPolicy.isRestrictedInetAddress(it) }) {
                blockedHostsCounter.incrementAndGet()
                throw UnknownHostException("Dirección IP no pública bloqueada: $cleanHost")
            }
            return addresses.toList()
        }
    }

    /** Shared hardened OkHttpClient for outbound HTTPS API/page requests (no cookies, no cache, no auto-redirects). */
    val apiClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionSpecs(listOf(strictTlsSpec))
            .dns(pinnedPublicDns)
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(DEFAULT_CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(DEFAULT_READ_TIMEOUT_SEC, TimeUnit.SECONDS)
            .callTimeout(DEFAULT_CALL_TIMEOUT_SEC, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                if (!VideoSecurityPolicy.isSafeHttpsUrl(url)) {
                    blockedHostsCounter.incrementAndGet()
                    throw IOException("Conexión bloqueada: solo HTTPS público en puertos 443 u 8443.")
                }
                chain.proceed(req)
            }
            .build()
    }

    /** Builds a hardened OkHttpClient tailored for Coil remote image loading. */
    fun createSafeImageClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectionSpecs(listOf(strictTlsSpec))
            .dns(pinnedPublicDns)
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(true)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(DEFAULT_CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(DEFAULT_READ_TIMEOUT_SEC, TimeUnit.SECONDS)
            .callTimeout(DEFAULT_CALL_TIMEOUT_SEC, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                if (!VideoSecurityPolicy.isSafeHttpsUrl(req.url.toString())) {
                    blockedHostsCounter.incrementAndGet()
                    throw IOException("Carga de imagen bloqueada: solo HTTPS público en puertos seguros.")
                }
                val hardenedReq = req.newBuilder()
                    .header("DNT", "1")
                    .header("Sec-GPC", "1")
                    .build()
                chain.proceed(hardenedReq)
            }
            .build()
    }

    /**
     * Builds a hardened OkHttpClient for Media3 ExoPlayer video streaming.
     * Omits a global callTimeout so long playback sessions remain open while keeping
     * DNS-pinned public-IP checks, TLS 1.2/1.3, zero cookies, zero disk cache, and manual redirects.
     */
    fun createSafeVideoClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectionSpecs(listOf(strictTlsSpec))
            .dns(pinnedPublicDns)
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(10L, TimeUnit.SECONDS)
            .readTimeout(15L, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                if (!VideoSecurityPolicy.isSafeHttpsUrl(req.url.toString())) {
                    blockedHostsCounter.incrementAndGet()
                    throw IOException("Flujo bloqueado: solo HTTPS público en puertos 443 u 8443.")
                }
                val hardenedReq = req.newBuilder()
                    .header("DNT", "1")
                    .header("Sec-GPC", "1")
                    .build()
                chain.proceed(hardenedReq)
            }
            .build()
    }

    /**
     * Builds a hardened OkHttpClient for outbound Cloud AI `/chat/completions` calls.
     * Uses TLS 1.2/1.3 only, DNS-pinned public IPs, zero cookies, zero disk cache,
     * zero automatic redirects, and slightly longer read timeout for LLM generation.
     */
    fun createSafeAiClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectionSpecs(listOf(strictTlsSpec))
            .dns(pinnedPublicDns)
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(12L, TimeUnit.SECONDS)
            .readTimeout(35L, TimeUnit.SECONDS)
            .callTimeout(45L, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                if (!VideoSecurityPolicy.isSafeHttpsUrl(req.url.toString())) {
                    blockedHostsCounter.incrementAndGet()
                    throw IOException("API de IA bloqueada: solo HTTPS público en puertos 443 u 8443.")
                }
                val hardenedReq = req.newBuilder()
                    .header("DNT", "1")
                    .header("Sec-GPC", "1")
                    .header("Cache-Control", "no-store")
                    .build()
                chain.proceed(hardenedReq)
            }
            .build()
    }

    /** Checks whether [host] belongs to [allowedHosts] (exact lowercase match). */
    fun isHostAllowed(host: String?, allowedHosts: Set<String>?): Boolean {
        if (allowedHosts.isNullOrEmpty()) return true
        val normalized = host?.trim()?.trimEnd('.')?.lowercase(Locale.US) ?: return false
        return normalized in allowedHosts
    }

    /** Sliding-window rate limiter protecting APIs and the user's IP from request bursts/loops. */
    fun checkRateLimit(bucket: String, maxRequestsPerMinute: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        val queue = rateBuckets.getOrPut(bucket) { ArrayDeque() }
        synchronized(queue) {
            val cutoff = nowMs - RATE_WINDOW_MS
            while (queue.isNotEmpty() && queue.first() < cutoff) {
                queue.removeFirst()
            }
            if (queue.size >= maxRequestsPerMinute) {
                rateLimitedCounter.incrementAndGet()
                return false
            }
            queue.addLast(nowMs)
            return true
        }
    }

    /**
     * Fetches an HTTPS resource with DNS-pinned public-IP validation, TLS 1.2/1.3 enforcement,
     * manual redirect re-validation, optional host allowlist, rate limiting, and bounded streaming reads.
     */
    fun fetchHttpsPinned(
        startUrl: String,
        allowedHosts: Set<String>? = null,
        allowedContentTypes: Set<String> = setOf("text/html", "application/xhtml", "text/plain", "xml"),
        maxBodyBytes: Int = 2 * 1024 * 1024,
        rateBucket: String = "general",
        maxRequestsPerMinute: Int = 24,
        userAgent: String = "ChatLocal-SafeClient/1.0 (Android; HTTPS-only)",
    ): SafeHttpResponse {
        if (!checkRateLimit(rateBucket, maxRequestsPerMinute)) {
            error("Demasiadas solicitudes seguidas. Espera unos segundos antes de reintentar.")
        }

        var currentUrl = startUrl.trim()
        repeat(VideoSecurityPolicy.MAX_REDIRECT_HOPS + 1) { hop ->
            val uri = VideoSecurityPolicy.parseHttpsUri(currentUrl)
            if (uri == null) {
                blockedHostsCounter.incrementAndGet()
                error("Enlace no permitido: solo HTTPS público en puertos 443 u 8443.")
            }
            if (!isHostAllowed(uri.host, allowedHosts)) {
                blockedRedirectsCounter.incrementAndGet()
                error("Destino bloqueado fuera de los servidores permitidos.")
            }

            val req = Request.Builder()
                .url(currentUrl)
                .get()
                .header("User-Agent", userAgent)
                .header("DNT", "1")
                .header("Sec-GPC", "1")
                .header("Cache-Control", "no-store")
                .header("Accept-Encoding", "gzip")
                .build()

            apiClient.newCall(req).execute().use { res ->
                val code = res.code
                if (code in 300..399) {
                    val location = res.header("Location")?.trim().orEmpty()
                    if (location.isEmpty() || hop >= VideoSecurityPolicy.MAX_REDIRECT_HOPS) {
                        blockedRedirectsCounter.incrementAndGet()
                        error("Demasiadas redirecciones al conectar.")
                    }
                    val resolved = runCatching { URI(currentUrl).resolve(location).toString() }
                        .getOrNull()
                    if (resolved == null || !VideoSecurityPolicy.isSafeHttpsUrl(resolved)) {
                        blockedRedirectsCounter.incrementAndGet()
                        error("Redirección bloqueada por seguridad.")
                    }
                    val targetHost = VideoSecurityPolicy.parseHttpsUri(resolved)?.host
                    if (!isHostAllowed(targetHost, allowedHosts)) {
                        blockedRedirectsCounter.incrementAndGet()
                        error("Redirección bloqueada hacia un servidor externo no autorizado.")
                    }
                    currentUrl = resolved
                } else {
                    if (code !in 200..299) {
                        error("El servidor respondió con código HTTP $code.")
                    }
                    val contentType = res.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                    if (contentType.isNotEmpty() && allowedContentTypes.none { contentType.contains(it) }) {
                        error("Tipo de contenido no permitido por seguridad.")
                    }
                    val declaredLen = res.header("Content-Length")?.toLongOrNull() ?: -1L
                    if (declaredLen > maxBodyBytes.toLong()) {
                        error("La respuesta supera el tamaño máximo seguro.")
                    }
                    val bodyBytes = res.body?.byteStream()?.let { stream ->
                        readStreamBounded(stream, maxBodyBytes)
                    } ?: ByteArray(0)
                    verifiedRequestsCounter.incrementAndGet()
                    return SafeHttpResponse(
                        finalUrl = currentUrl,
                        statusCode = code,
                        contentType = contentType,
                        bodyText = bodyBytes.toString(Charsets.UTF_8),
                    )
                }
            }
        }
        error("No se pudo completar la conexión segura.")
    }

    private fun readStreamBounded(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(maxBytes, 32 * 1024))
        val buf = ByteArray(COPY_BUFFER_BYTES)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                error("La respuesta supera el tamaño máximo seguro.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    /** Redacts API keys, Bearer headers, and sensitive query parameters before showing errors/logs. */
    fun scrubSensitiveTokens(raw: String): String {
        if (raw.isEmpty()) return raw
        var out = sensitiveQueryParamRegex.replace(raw, "$1[oculto]")
        out = bearerHeaderRegex.replace(out, "Bearer [oculto]")
        out = commonTokenRegex.replace(out, "[clave-oculta]")
        if (out != raw) scrubbedMessagesCounter.incrementAndGet()
        return out
    }

    fun snapshot(): ShieldMetrics = ShieldMetrics(
        blockedHosts = blockedHostsCounter.get(),
        blockedRedirects = blockedRedirectsCounter.get(),
        rateLimited = rateLimitedCounter.get(),
        scrubbedMessages = scrubbedMessagesCounter.get(),
        totalVerifiedRequests = verifiedRequestsCounter.get(),
    )

    internal fun resetRateBucketsForTests() {
        rateBuckets.clear()
    }
}
