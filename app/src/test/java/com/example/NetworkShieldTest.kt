package com.example

import com.example.data.security.NetworkShield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException

class NetworkShieldTest {

    @Test
    fun enforcesStrictApiHostAllowlist() {
        assertTrue(NetworkShield.isHostAllowed("html.duckduckgo.com", NetworkShield.ALLOWED_DDG_HOSTS))
        assertTrue(NetworkShield.isHostAllowed("duckduckgo.com.", NetworkShield.ALLOWED_DDG_HOSTS))
        assertFalse(NetworkShield.isHostAllowed("evil.example", NetworkShield.ALLOWED_DDG_HOSTS))
        assertFalse(NetworkShield.isHostAllowed("duckduckgo.com.evil.example", NetworkShield.ALLOWED_DDG_HOSTS))

        assertTrue(NetworkShield.isHostAllowed("es.wikipedia.org", NetworkShield.ALLOWED_WIKIPEDIA_HOSTS))
        assertTrue(NetworkShield.isHostAllowed("en.wikipedia.org", NetworkShield.ALLOWED_WIKIPEDIA_HOSTS))
        assertFalse(NetworkShield.isHostAllowed("fr.wikipedia.org", NetworkShield.ALLOWED_WIKIPEDIA_HOSTS))
        assertTrue(NetworkShield.isHostAllowed("any-public.org", null))
    }

    @Test
    fun enforcesSlidingWindowRateLimit() {
        NetworkShield.resetRateBucketsForTests()
        val t0 = 1_000_000L
        assertTrue(NetworkShield.checkRateLimit("test_api", maxRequestsPerMinute = 2, nowMs = t0))
        assertTrue(NetworkShield.checkRateLimit("test_api", maxRequestsPerMinute = 2, nowMs = t0 + 1_000L))
        assertFalse(NetworkShield.checkRateLimit("test_api", maxRequestsPerMinute = 2, nowMs = t0 + 2_000L))
        assertTrue(NetworkShield.checkRateLimit("test_api", maxRequestsPerMinute = 2, nowMs = t0 + 61_000L))
    }

    @Test
    fun scrubsSensitiveTokensAndQuerySecrets() {
        val raw = "Error en https://api.example.org/data?api_key=MYSECRET123&token=abc987 " +
            "Bearer eyJhbGciOiJIUzI1NiJ9.payload " +
            "AIzaSyDummyKeyForTesting1234567890 sk-1234567890abcdef1234"
        val cleaned = NetworkShield.scrubSensitiveTokens(raw)
        assertFalse(cleaned.contains("MYSECRET123"))
        assertFalse(cleaned.contains("abc987"))
        assertFalse(cleaned.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(cleaned.contains("AIzaSyDummyKeyForTesting1234567890"))
        assertFalse(cleaned.contains("sk-1234567890abcdef1234"))
        assertTrue(cleaned.contains("[oculto]"))
        assertTrue(cleaned.contains("[clave-oculta]"))
        assertEquals("Mensaje limpio normal", NetworkShield.scrubSensitiveTokens("Mensaje limpio normal"))
    }

    @Test(expected = UnknownHostException::class)
    fun pinnedDnsBlocksLoopbackHost() {
        NetworkShield.pinnedPublicDns.lookup("127.0.0.1")
    }

    @Test(expected = UnknownHostException::class)
    fun pinnedDnsBlocksPrivateHost() {
        NetworkShield.pinnedPublicDns.lookup("192.168.1.1")
    }

    @Test(expected = UnknownHostException::class)
    fun pinnedDnsBlocksMetadataIp() {
        NetworkShield.pinnedPublicDns.lookup("169.254.169.254")
    }
}
