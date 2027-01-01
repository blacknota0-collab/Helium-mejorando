package com.example.data.video

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.security.NetworkShield
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.util.Locale

/**
 * Validates HTTPS video URIs and builds a hardened Media3 ExoPlayer instance backed by
 * [NetworkShield.createSafeVideoClient]:
 * - DNS-pinned public IP check at socket connection time (zero DNS-rebinding window).
 * - TLS 1.2 / 1.3 only, zero disk cache, zero global cookies, zero automatic redirects.
 * - Manual redirect loop (max 3 hops) re-validating HTTPS, ports, ads, and dangerous downloads.
 * - Ephemeral `Cookie` header isolated strictly to the matching stream host/subdomain; stripped
 *   automatically on cross-domain redirects to prevent session leakage.
 * - Validated `Referer`, `Origin`, and `User-Agent` headers to avoid 403 Forbidden blocks.
 */
object ValidadorVideo {

    private val sharedVideoClient: OkHttpClient by lazy { NetworkShield.createSafeVideoClient() }
    private val contentRangeTotalRegex = Regex("""bytes\s+\d+-\d+/(\d+|\*)""", RegexOption.IGNORE_CASE)

    fun validarYLimpiarUrl(urlCruda: String?): Uri? {
        if (!VideoSecurityPolicy.isSafeHttpsUrl(urlCruda) ||
            VideoSecurityPolicy.isDangerousExtensionUrl(urlCruda.orEmpty())
        ) {
            return null
        }
        return runCatching { Uri.parse(urlCruda!!.trim()) }.getOrNull()
    }

    @OptIn(UnstableApi::class)
    fun crearReproductorSeguro(
        context: Context,
        streamProvider: () -> ExtractedStream?,
    ): ExoPlayer {
        val dataSourceFactory = crearDataSourceFactorySeguro(streamProvider)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    @OptIn(UnstableApi::class)
    fun crearReproductorSeguroLegacy(
        context: Context,
        refererProvider: () -> String,
    ): ExoPlayer = crearReproductorSeguro(context) {
        val ref = refererProvider()
        if (ref.isBlank()) null else ExtractedStream(streamUrl = ref, refererUrl = ref)
    }

    @OptIn(UnstableApi::class)
    fun crearDataSourceFactorySeguro(
        streamProvider: () -> ExtractedStream?,
    ): DataSource.Factory {
        return DataSource.Factory {
            SafePinnedVideoDataSource(
                client = sharedVideoClient,
                streamProvider = streamProvider,
            )
        }
    }

    @OptIn(UnstableApi::class)
    private class SafePinnedVideoDataSource(
        private val client: OkHttpClient,
        private val streamProvider: () -> ExtractedStream?,
    ) : DataSource {
        private val listeners = mutableListOf<TransferListener>()
        private var currentDataSpec: DataSpec? = null
        private var currentResponse: Response? = null
        private var inputStream: InputStream? = null
        private var activeUri: Uri? = null
        private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
        private var opened = false

        override fun addTransferListener(transferListener: TransferListener) {
            listeners += transferListener
        }

        override fun open(dataSpec: DataSpec): Long {
            closeQuietly()
            currentDataSpec = dataSpec
            val streamCtx = streamProvider()
            var currentUrl = dataSpec.uri.toString().trim()

            val safeReferer = streamCtx?.refererUrl?.trim()?.takeIf {
                VideoSecurityPolicy.isSafeHttpsUrl(it) && VideoSecurityPolicy.isSafeHeaderValue(it)
            }
            val safeOrigin = safeReferer?.let {
                VideoSecurityPolicy.extractOriginHeader(it).trimEnd('/')
            }?.takeIf { it.isNotEmpty() && VideoSecurityPolicy.isSafeHeaderValue(it) }
            val safeUserAgent = streamCtx?.userAgent?.takeIf {
                it.isNotBlank() && VideoSecurityPolicy.isSafeHeaderValue(it)
            } ?: VideoSecurityPolicy.MOBILE_USER_AGENT

            listeners.forEach { it.onTransferInitializing(this, dataSpec, true) }

            repeat(VideoSecurityPolicy.MAX_REDIRECT_HOPS + 1) { hop ->
                validateVideoHopUrl(currentUrl)

                val reqBuilder = Request.Builder()
                    .url(currentUrl)
                    .get()
                    .header("User-Agent", safeUserAgent)
                    .header("Accept-Encoding", "identity")
                    .header("Cache-Control", "no-store")
                    .header("DNT", "1")
                    .header("Sec-GPC", "1")

                if (safeReferer != null) reqBuilder.header("Referer", safeReferer)
                if (safeOrigin != null) reqBuilder.header("Origin", safeOrigin)

                // Isolate ephemeral session cookies strictly to matching host/subdomain over HTTPS.
                val scopedCookie = streamCtx?.cookieHeaderFor(currentUrl)
                if (!scopedCookie.isNullOrBlank()) {
                    reqBuilder.header("Cookie", scopedCookie)
                }

                // Forward extra validated DataSpec headers without letting callers override security headers.
                for ((key, value) in dataSpec.httpRequestHeaders) {
                    val lower = key.lowercase(Locale.US)
                    if (lower in PROTECTED_HEADERS) continue
                    if (VideoSecurityPolicy.isSafeHeaderValue(key) && VideoSecurityPolicy.isSafeHeaderValue(value)) {
                        reqBuilder.header(key, value)
                    }
                }

                // Range header for smooth seeking across MP4/DASH/HLS byte-range segments.
                if (dataSpec.position > 0L || dataSpec.length != C.LENGTH_UNSET.toLong()) {
                    val start = dataSpec.position.coerceAtLeast(0L)
                    val rangeValue = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                        "bytes=$start-${start + dataSpec.length - 1L}"
                    } else {
                        "bytes=$start-"
                    }
                    reqBuilder.header("Range", rangeValue)
                }

                val response = client.newCall(reqBuilder.build()).execute()
                val code = response.code
                if (code in 300..399) {
                    val location = response.header("Location")?.trim().orEmpty()
                    response.close()
                    if (location.isEmpty() || hop >= VideoSecurityPolicy.MAX_REDIRECT_HOPS) {
                        throw IOException("Demasiadas redirecciones al reproducir el video.")
                    }
                    val resolved = runCatching { URI(currentUrl).resolve(location).toString() }
                        .getOrNull() ?: throw IOException("Redirección de video inválida.")
                    validateVideoHopUrl(resolved)
                    currentUrl = resolved
                } else if (code == 416) {
                    response.close()
                    throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
                } else if (code !in 200..299) {
                    response.close()
                    throw IOException("El servidor de video respondió con código HTTP $code.")
                } else {
                    val body = response.body ?: run {
                        response.close()
                        throw IOException("Respuesta de video vacía.")
                    }
                    currentResponse = response
                    inputStream = body.byteStream()
                    activeUri = Uri.parse(currentUrl)
                    bytesRemaining = resolveBytesRemaining(response, code, dataSpec)
                    opened = true
                    listeners.forEach { it.onTransferStart(this, dataSpec, true) }
                    return bytesRemaining
                }
            }
            throw IOException("No se pudo abrir el flujo seguro de video.")
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
            val stream = inputStream ?: return C.RESULT_END_OF_INPUT
            val toRead = if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
                minOf(length.toLong(), bytesRemaining).toInt()
            } else {
                length
            }
            val read = stream.read(buffer, offset, toRead)
            if (read == -1) return C.RESULT_END_OF_INPUT
            if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
                bytesRemaining -= read.toLong()
            }
            currentDataSpec?.let { spec ->
                listeners.forEach { it.onBytesTransferred(this, spec, true, read) }
            }
            return read
        }

        override fun getUri(): Uri? = activeUri

        override fun getResponseHeaders(): Map<String, List<String>> =
            currentResponse?.headers?.toMultimap() ?: emptyMap()

        override fun close() {
            val wasOpened = opened
            val spec = currentDataSpec
            closeQuietly()
            if (wasOpened && spec != null) {
                listeners.forEach { it.onTransferEnd(this, spec, true) }
            }
        }

        private fun closeQuietly() {
            runCatching { inputStream?.close() }
            runCatching { currentResponse?.close() }
            inputStream = null
            currentResponse = null
            activeUri = null
            bytesRemaining = C.LENGTH_UNSET.toLong()
            opened = false
        }

        private fun validateVideoHopUrl(rawUrl: String) {
            if (!VideoSecurityPolicy.isSafeHttpsUrl(rawUrl)) {
                throw IOException("Flujo bloqueado: solo se permiten enlaces HTTPS públicos en puertos seguros.")
            }
            if (VideoSecurityPolicy.isAdOrTrackerUrl(rawUrl)) {
                throw IOException("Flujo bloqueado: destino identificado como publicidad o rastreo.")
            }
            if (VideoSecurityPolicy.isDangerousExtensionUrl(rawUrl)) {
                throw IOException("Flujo bloqueado: tipo de archivo potencialmente peligroso.")
            }
        }

        private fun resolveBytesRemaining(response: Response, code: Int, dataSpec: DataSpec): Long {
            val contentLength = response.header("Content-Length")?.toLongOrNull() ?: C.LENGTH_UNSET.toLong()
            if (contentLength >= 0L) {
                return if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                    minOf(contentLength, dataSpec.length)
                } else {
                    contentLength
                }
            }
            if (code == 206) {
                val rangeHeader = response.header("Content-Range").orEmpty()
                val match = contentRangeTotalRegex.find(rangeHeader)
                val total = match?.groupValues?.getOrNull(1)?.toLongOrNull()
                if (total != null && total >= dataSpec.position) {
                    val available = total - dataSpec.position
                    return if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                        minOf(available, dataSpec.length)
                    } else {
                        available
                    }
                }
            }
            return if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else C.LENGTH_UNSET.toLong()
        }
    }

    fun crearMediaItem(uri: Uri, title: String? = null): MediaItem {
        val urlTexto = uri.toString().lowercase(Locale.US)
        val builder = MediaItem.Builder().setUri(uri)
        when {
            urlTexto.contains(".m3u8") || urlTexto.contains("master.txt") ->
                builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            urlTexto.contains(".mpd") ->
                builder.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        if (!title.isNullOrBlank()) {
            builder.setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title.take(160))
                    .build(),
            )
        }
        return builder.build()
    }

    private val PROTECTED_HEADERS = setOf("cookie", "referer", "origin", "host", "user-agent", "authorization")
}
