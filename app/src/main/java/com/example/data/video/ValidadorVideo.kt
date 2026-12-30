package com.example.data.video

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.util.Locale

/**
 * Validates HTTPS video URIs and builds a hardened Media3 ExoPlayer instance
 * with cross-protocol redirects disabled, dynamic validated Referer/Origin headers,
 * and proper HLS/DASH MIME detection.
 */
object ValidadorVideo {

    fun validarYLimpiarUrl(urlCruda: String?): Uri? {
        if (!VideoSecurityPolicy.isSafeHttpsUrl(urlCruda)) return null
        return runCatching { Uri.parse(urlCruda!!.trim()) }.getOrNull()
    }

    @OptIn(UnstableApi::class)
    fun crearReproductorSeguro(
        context: Context,
        refererProvider: () -> String,
    ): ExoPlayer {
        val dataSourceFactory = crearDataSourceFactorySeguro(refererProvider)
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
    fun crearDataSourceFactorySeguro(refererProvider: () -> String): DataSource.Factory {
        return DataSource.Factory {
            val rawReferer = refererProvider().trim()
            val safeReferer = rawReferer.takeIf { VideoSecurityPolicy.isSafeHttpsUrl(it) }
            val props = buildMap {
                if (safeReferer != null) {
                    put("Referer", safeReferer)
                    val origin = VideoSecurityPolicy.extractOriginHeader(safeReferer).trimEnd('/')
                    if (origin.isNotEmpty()) put("Origin", origin)
                }
            }
            DefaultHttpDataSource.Factory()
                .setUserAgent(VideoSecurityPolicy.MOBILE_USER_AGENT)
                .setAllowCrossProtocolRedirects(false)
                .setConnectTimeoutMs(10_000)
                .setReadTimeoutMs(15_000)
                .setDefaultRequestProperties(props)
                .createDataSource()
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
}
