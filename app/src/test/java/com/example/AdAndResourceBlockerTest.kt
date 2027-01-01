package com.example

import com.example.data.video.AdAndResourceBlocker
import com.example.data.video.BlockReason
import com.example.data.video.ExtractedStream
import com.example.data.video.VideoSecurityPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AdAndResourceBlockerTest {

    @Before
    fun setUp() {
        AdAndResourceBlocker.resetMetricsForTests()
    }

    @Test
    fun blocksAdAndCryptominerDomainsWithExactBoundaryMatching() {
        assertEquals(BlockReason.AD_OR_TRACKER_DOMAIN, AdAndResourceBlocker.evaluate("https://googleads.g.doubleclick.net/pagead/ads"))
        assertEquals(BlockReason.AD_OR_TRACKER_DOMAIN, AdAndResourceBlocker.evaluate("https://sub.popads.net/pop.js"))
        assertEquals(BlockReason.AD_OR_TRACKER_DOMAIN, AdAndResourceBlocker.evaluate("https://coinhive.com/lib/miner.js"))
        assertEquals(BlockReason.AD_OR_TRACKER_DOMAIN, AdAndResourceBlocker.evaluate("https://www.exoclick.com/banner"))
        // Dot-boundary safety: lookalike benign domain must NOT falsely match "doubleclick.net".
        assertEquals(BlockReason.ALLOW, AdAndResourceBlocker.evaluate("https://notdoubleclick.net/player.js"))
        assertEquals(BlockReason.ALLOW, AdAndResourceBlocker.evaluate("https://cdn.example.org/hls/master.m3u8"))
    }

    @Test
    fun blocksUnsafeHttpMethodsAndDangerousExtensions() {
        assertEquals(BlockReason.UNSAFE_METHOD, AdAndResourceBlocker.evaluate("https://cdn.example.org/collect", "POST"))
        assertEquals(BlockReason.UNSAFE_METHOD, AdAndResourceBlocker.evaluate("https://cdn.example.org/beacon", "PUT"))
        assertEquals(BlockReason.UNSAFE_METHOD, AdAndResourceBlocker.evaluate("https://cdn.example.org/x", "DELETE"))
        assertEquals(BlockReason.ALLOW, AdAndResourceBlocker.evaluate("https://cdn.example.org/video.mp4", "HEAD"))
        assertEquals(BlockReason.DANGEROUS_DOWNLOAD, AdAndResourceBlocker.evaluate("https://cdn.example.org/update.apk"))
        assertEquals(BlockReason.DANGEROUS_DOWNLOAD, AdAndResourceBlocker.evaluate("https://cdn.example.org/setup.exe?v=1"))
        assertEquals(BlockReason.DANGEROUS_DOWNLOAD, AdAndResourceBlocker.evaluate("https://cdn.example.org/miner.wasm"))
        assertEquals(BlockReason.STATIC_ASSET, AdAndResourceBlocker.evaluate("https://cdn.example.org/theme.css"))
        assertEquals(BlockReason.STATIC_ASSET, AdAndResourceBlocker.evaluate("https://cdn.example.org/font.woff2"))
        val metrics = AdAndResourceBlocker.snapshot()
        assertEquals(3, metrics.blockedMethods)
        assertEquals(3, metrics.blockedDangerous)
        assertEquals(2, metrics.blockedAssets)
    }

    @Test
    fun blocksAdStreamsAndDangerousVideoPaths() {
        assertFalse(VideoSecurityPolicy.isVideoStreamUrl("https://cdn.example.org/ads/video.mp4"))
        assertFalse(VideoSecurityPolicy.isVideoStreamUrl("https://cdn.example.org/analytics/stream.m3u8"))
        assertFalse(VideoSecurityPolicy.isVideoStreamUrl("https://cdn.example.org/video.mp4.apk"))
        assertTrue(VideoSecurityPolicy.isVideoStreamUrl("https://cdn.example.org/hls/master.m3u8?token=xyz"))
    }

    @Test
    fun sanitizesCookiesAndEnforcesStrictHostScoping() {
        assertNull(VideoSecurityPolicy.sanitizeCookieHeader("session=abc\r\nX-Injected: 1"))
        assertNull(VideoSecurityPolicy.sanitizeCookieHeader("bad name=123"))
        assertNull(VideoSecurityPolicy.sanitizeCookieHeader(""))
        val clean = VideoSecurityPolicy.sanitizeCookieHeader("cf_clearance=tok123; invalid_entry; lang=es")
        assertNotNull(clean)
        assertEquals("cf_clearance=tok123; lang=es", clean)

        assertTrue(VideoSecurityPolicy.isSameHostOrSubdomain("cdn.video.org", "video.org"))
        assertTrue(VideoSecurityPolicy.isSameHostOrSubdomain("video.org", "video.org"))
        assertFalse(VideoSecurityPolicy.isSameHostOrSubdomain("evilvideo.org", "video.org"))
        assertFalse(VideoSecurityPolicy.isSameHostOrSubdomain("cdn.other.net", "video.org"))
        assertFalse(VideoSecurityPolicy.isSameHostOrSubdomain("127.0.0.1", "127.0.0.1"))
    }

    @Test
    fun isolatesCookiesPerHostAndRedactsToString() {
        val extracted = ExtractedStream(
            streamUrl = "https://cdn.example.org/hls/master.m3u8",
            refererUrl = "https://player.example.org/embed/1",
            cookies = "token=super_secret_123",
            cookieAllowedHost = "cdn.example.org",
        )
        assertEquals("token=super_secret_123", extracted.cookieHeaderFor("https://cdn.example.org/seg1.ts"))
        assertEquals("token=super_secret_123", extracted.cookieHeaderFor("https://edge1.cdn.example.org/seg2.ts"))
        assertNull(extracted.cookieHeaderFor("https://thirdparty.tracker.net/seg.ts"))
        assertNull(extracted.cookieHeaderFor("http://cdn.example.org/seg1.ts"))
        assertFalse(extracted.toString().contains("super_secret_123"))
        assertTrue(extracted.toString().contains("[redacted]"))
    }
}
