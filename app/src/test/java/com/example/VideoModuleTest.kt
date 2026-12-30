package com.example

import com.example.data.video.BuscadorInteligenteIA
import com.example.data.video.FuenteVideo
import com.example.data.video.VideoSecurityPolicy
import com.example.data.video.formatVideoDurationMs
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoModuleTest {

    @Test
    fun blocksCleartextAndDangerousSchemes() {
        assertFalse(VideoSecurityPolicy.isSafeHttpsUrl("http://example.com/video.m3u8"))
        assertFalse(VideoSecurityPolicy.isSafeHttpsUrl("javascript:alert(1)"))
        assertFalse(VideoSecurityPolicy.isSafeHttpsUrl("file:///etc/passwd"))
        assertFalse(VideoSecurityPolicy.isSafeHttpsUrl("content://media/external/video/1"))
        assertFalse(VideoSecurityPolicy.isSafeHttpsUrl("data:text/html,<h1>hi</h1>"))
        assertFalse(VideoSecurityPolicy.isSafeHttpsUrl("https://user:pass@example.com/v.mp4"))
        assertFalse(VideoSecurityPolicy.isSafeHttpsUrl(""))
        assertFalse(VideoSecurityPolicy.isSafeHttpsUrl(null))
    }

    @Test
    fun blocksLocalAndPrivateSsrfHosts() {
        val blocked = listOf(
            "https://localhost/video.m3u8",
            "https://127.0.0.1:8082/stream.mp4",
            "https://127.4.5.6/a.m3u8",
            "https://0.0.0.0/a.m3u8",
            "https://10.0.0.1/a.m3u8",
            "https://192.168.1.10/a.mp4",
            "https://169.254.169.254/latest/meta-data/",
            "https://172.16.0.5/a.m3u8",
            "https://172.31.255.1/a.m3u8",
            "https://100.64.0.1/a.m3u8",
            "https://nas.local/movie.mp4",
            "https://service.internal/a.m3u8",
            "https://[::1]/a.m3u8",
            "https://[fe80::1]/a.m3u8",
            "https://[fc00::1]/a.m3u8",
            "https://[fd12:3456::1]/a.m3u8",
            "https://[::ffff:127.0.0.1]/a.m3u8",
        )
        blocked.forEach { url ->
            assertFalse("Expected blocked: $url", VideoSecurityPolicy.isSafeHttpsUrl(url))
        }
    }

    @Test
    fun allowsPublicHttpsUrlsAndDetectsVideoStreams() {
        assertTrue(VideoSecurityPolicy.isSafeHttpsUrl("https://cdn.example.org/hls/master.m3u8"))
        assertTrue(VideoSecurityPolicy.isSafeHttpsUrl("https://172.32.0.1/public.mp4"))
        assertTrue(VideoSecurityPolicy.isVideoStreamUrl("https://cdn.example.org/hls/master.m3u8?token=abc"))
        assertTrue(VideoSecurityPolicy.isVideoStreamUrl("https://cdn.example.org/video.mp4"))
        assertTrue(VideoSecurityPolicy.isVideoStreamUrl("https://cdn.example.org/manifest.mpd"))
        assertTrue(VideoSecurityPolicy.isVideoStreamUrl("https://cdn.example.org/master.txt"))
        assertFalse(VideoSecurityPolicy.isVideoStreamUrl("https://doubleclick.net/ads/preroll.mp4"))
        assertFalse(VideoSecurityPolicy.isVideoStreamUrl("https://cdn.example.org/analytics/video.m3u8"))
    }

    @Test
    fun blocksAdTrackerAndStaticAssets() {
        assertTrue(VideoSecurityPolicy.isAdOrTrackerUrl("https://googleads.g.doubleclick.net/pagead/ads"))
        assertTrue(VideoSecurityPolicy.isAdOrTrackerUrl("https://cdn.example.org/vast.xml"))
        assertTrue(VideoSecurityPolicy.isAdOrTrackerUrl("https://scripts.popads.net/pop.js"))
        assertTrue(VideoSecurityPolicy.isBlockedStaticAsset("https://cdn.example.org/poster.jpg?w=300"))
        assertTrue(VideoSecurityPolicy.isBlockedStaticAsset("https://cdn.example.org/style.css"))
        assertFalse(VideoSecurityPolicy.isBlockedStaticAsset("https://cdn.example.org/master.m3u8"))
    }

    @Test
    fun sanitizesAiPromptAndCleansTitleResponse() = runTest {
        var capturedPrompt = ""
        val buscador = BuscadorInteligenteIA { _, userPrompt ->
            capturedPrompt = userPrompt
            "  \"El viaje de Chihiro.\"\nGracias por preguntar  "
        }
        val dirty = "  <script>alert(1)</script>  película\u0000 de niña   en mundo de espíritus " + "a".repeat(400)
        val result = buscador.identificarTitulo(dirty)
        assertEquals("El viaje de Chihiro", result)
        assertFalse(capturedPrompt.contains("<script>"))
        assertFalse(capturedPrompt.contains("\u0000"))
        assertTrue(capturedPrompt.length <= VideoSecurityPolicy.MAX_AI_PROMPT_CHARS)
    }

    @Test
    fun normalizesBaseUrlAndBuildsSearchUrl() {
        assertEquals("https://mi-sitio.org", VideoSecurityPolicy.normalizeHttpsBaseUrl("mi-sitio.org/"))
        assertNull(VideoSecurityPolicy.normalizeHttpsBaseUrl("http://mi-sitio.org"))
        assertNull(VideoSecurityPolicy.normalizeHttpsBaseUrl("127.0.0.1"))
        val src = FuenteVideo(nombre = "Test", urlBase = "https://mi-sitio.org", rutaBusqueda = "/buscar?q={query}")
        assertEquals("https://mi-sitio.org/buscar?q=hola+mundo", src.buildSearchUrl("hola mundo", "hola+mundo"))
    }

    @Test
    fun formatsVideoDurationsCleanly() {
        assertEquals("0:00", formatVideoDurationMs(0L))
        assertEquals("1:05", formatVideoDurationMs(65_000L))
        assertEquals("1:02:03", formatVideoDurationMs(3_723_000L))
    }
}
