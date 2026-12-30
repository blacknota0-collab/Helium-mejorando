package com.example.data.video

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.util.Locale

/**
 * Centralized security policy for the ad-free Video module.
 * Enforces HTTPS-only traffic, private/loopback/link-local host blocking (including DNS resolution
 * and IPv4-mapped IPv6), ad/tracker filtering, and safe prompt sanitization for on-device AI.
 */
object VideoSecurityPolicy {

    const val MAX_AI_PROMPT_CHARS = 300
    const val MAX_REDIRECT_HOPS = 3
    const val MOBILE_USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36"

    private val private172Regex = Regex("^172\\.(1[6-9]|2[0-9]|3[0-1])\\.")
    private val cgnat100Regex = Regex("^100\\.(6[4-9]|[7-9][0-9]|1[0-1][0-9]|12[0-7])\\.")
    private val htmlTagRegex = Regex("<[^>]*>")
    private val controlCharRegex = Regex("[\\p{Cntrl}&&[^\n\t ]]")
    private val multiSpaceRegex = Regex("\\s+")

    private val adAndTrackerTokens = listOf(
        "doubleclick",
        "googlesyndication",
        "googleadservices",
        "google-analytics",
        "googletagmanager",
        "pagead",
        "popads",
        "popcash",
        "exoclick",
        "adsterra",
        "propellerads",
        "juicyads",
        "taboola",
        "outbrain",
        "mgid",
        "clickadu",
        "hilltopads",
        "adnxs",
        "criteo",
        "scorecardresearch",
        "hotjar",
        "facebook.net/tr",
        "/ads/",
        "/adserver",
        "ads.",
        "analytics",
        "tracker",
        "telemetry",
        "pixel.",
        "vast.xml",
        "vmap",
        "preroll",
        "midroll",
    )

    private val staticAssetExtensions = listOf(
        ".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg", ".ico",
        ".css", ".woff", ".woff2", ".ttf", ".otf",
    )

    private val videoStreamTokens = listOf(
        ".m3u8",
        ".mpd",
        ".mp4",
        ".webm",
        "master.txt",
        "googlevideo.com/videoplayback",
    )

    /** Returns true if [rawUrl] is a strictly HTTPS URL pointing to a public, non-local host. */
    fun isSafeHttpsUrl(rawUrl: String?): Boolean {
        val uri = parseHttpsUri(rawUrl) ?: return false
        return !isPrivateOrLocalHost(uri.host)
    }

    /** Parses [rawUrl] and returns a [URI] only if scheme is HTTPS and host is non-blank. */
    fun parseHttpsUri(rawUrl: String?): URI? {
        if (rawUrl.isNullOrBlank()) return null
        val cleaned = rawUrl.trim()
        if (cleaned.length > 4096) return null
        val uri = runCatching { URI(cleaned) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.host.isNullOrBlank()) return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        return uri
    }

    /**
     * Checks literal hostnames and IP strings against loopback, private, link-local,
     * multicast, CGNAT, and mDNS/internal suffixes.
     */
    fun isPrivateOrLocalHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return true
        val h = host.trim()
            .removePrefix("[")
            .removeSuffix("]")
            .substringBefore('%')
            .lowercase(Locale.US)
        if (h.isBlank()) return true

        if (h == "localhost" ||
            h == "0.0.0.0" ||
            h == "::" ||
            h == "::1" ||
            h == "ip6-localhost" ||
            h == "ip6-loopback" ||
            h.endsWith(".local") ||
            h.endsWith(".localhost") ||
            h.endsWith(".internal") ||
            h.endsWith(".home.arpa")
        ) {
            return true
        }

        if (h.startsWith("127.") ||
            h.startsWith("10.") ||
            h.startsWith("0.") ||
            h.startsWith("192.168.") ||
            h.startsWith("169.254.") ||
            private172Regex.containsMatchIn(h) ||
            cgnat100Regex.containsMatchIn(h)
        ) {
            return true
        }

        if (h.contains(':')) {
            if (h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe8") ||
                h.startsWith("fe9") || h.startsWith("fea") || h.startsWith("feb") ||
                h.startsWith("ff")
            ) {
                return true
            }
            if (h.startsWith("::ffff:")) {
                val mappedIpv4 = h.removePrefix("::ffff:")
                if (isPrivateOrLocalHost(mappedIpv4)) return true
            }
            val parsed = runCatching { InetAddress.getByName(h) }.getOrNull()
            if (parsed != null && isRestrictedInetAddress(parsed)) return true
        }

        return false
    }

    /**
     * Resolves DNS for [host] and ensures every returned IP address is publicly routable.
     * Should be called on an IO dispatcher before opening outbound HTTP connections.
     */
    fun resolvesToPublicAddressesOnly(host: String?): Boolean {
        if (isPrivateOrLocalHost(host)) return false
        val safeHost = host ?: return false
        val addresses = runCatching { InetAddress.getAllByName(safeHost) }.getOrNull()
        if (addresses.isNullOrEmpty()) return false
        return addresses.none { isRestrictedInetAddress(it) }
    }

    fun isRestrictedInetAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }
        return when (address) {
            is Inet4Address -> {
                val b = address.address
                val o0 = b[0].toInt() and 0xFF
                val o1 = b[1].toInt() and 0xFF
                o0 == 0 ||
                    o0 == 10 ||
                    o0 == 127 ||
                    (o0 == 169 && o1 == 254) ||
                    (o0 == 172 && o1 in 16..31) ||
                    (o0 == 192 && o1 == 168) ||
                    (o0 == 100 && o1 in 64..127)
            }
            is Inet6Address -> {
                val b = address.address
                val first = b[0].toInt() and 0xFF
                (first and 0xFE) == 0xFC
            }
            else -> true
        }
    }

    fun isAdOrTrackerUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase(Locale.US)
        return adAndTrackerTokens.any { lower.contains(it) }
    }

    fun isBlockedStaticAsset(rawUrl: String): Boolean {
        val pathOnly = rawUrl.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return staticAssetExtensions.any { pathOnly.endsWith(it) }
    }

    fun isVideoStreamUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase(Locale.US)
        if (isAdOrTrackerUrl(lower)) return false
        return videoStreamTokens.any { lower.contains(it) }
    }

    /**
     * Sanitizes user descriptions or page snippets before passing them to LiteRT-LM.
     * Strips HTML tags, control chars, normalizes whitespace, and caps length.
     */
    fun sanitizePromptForAi(rawInput: String, maxChars: Int = MAX_AI_PROMPT_CHARS): String {
        return rawInput
            .replace(htmlTagRegex, " ")
            .replace(controlCharRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
            .take(maxChars.coerceAtLeast(1))
    }

    /** Computes a safe Origin/Referer header value for ExoPlayer given a validated HTTPS URL. */
    fun extractOriginHeader(rawUrl: String?): String {
        val uri = parseHttpsUri(rawUrl) ?: return ""
        val host = uri.host ?: return ""
        val portSuffix = if (uri.port > 0 && uri.port != 443) ":${uri.port}" else ""
        return "https://$host$portSuffix/"
    }

    /** Normalizes a user-provided catalog base URL and rejects invalid or non-HTTPS values. */
    fun normalizeHttpsBaseUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim().trimEnd('/')
        val candidate = if (trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else if (!trimmed.contains("://") && trimmed.contains('.')) {
            "https://$trimmed"
        } else {
            return null
        }
        return candidate.takeIf { isSafeHttpsUrl(it) }
    }
}
