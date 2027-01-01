package com.example.data.video

import com.example.data.security.WebSafetyGuard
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

    private val allowedHttpsPorts = setOf(-1, 443, 8443)
    private val private172Regex = Regex("^172\\.(1[6-9]|2[0-9]|3[0-1])\\.")
    private val cgnat100Regex = Regex("^100\\.(6[4-9]|[7-9][0-9]|1[0-1][0-9]|12[0-7])\\.")
    private val standardIpv4Regex = Regex("^\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}$")
    private val numericOrHexHostRegex = Regex("^(0x[0-9a-f]+|\\d+)(\\.((0x[0-9a-f]+)|\\d+)){0,3}$")
    private val anyControlOrWhitespaceRegex = Regex("[\\p{Cntrl}\\s]")
    private val validCookieNameRegex = Regex("^[!#$%&'*+\\-.^_`|~0-9A-Za-z]{1,64}$")

    private val videoStreamTokens = listOf(
        ".m3u8",
        ".mpd",
        ".mp4",
        ".webm",
        "master.txt",
        "googlevideo.com/videoplayback",
    )

    /** Returns true if [port] is the default HTTPS port (-1 or 443) or alternate HTTPS (8443). */
    fun isAllowedPort(port: Int): Boolean = port in allowedHttpsPorts

    /** Returns true if [value] contains no CR/LF or other control characters. */
    fun isSafeHeaderValue(value: String?): Boolean {
        if (value == null) return false
        return value.none { it.code < 0x20 || it.code == 0x7F }
    }

    /** Returns true if [rawUrl] is a strictly HTTPS URL pointing to a public host on an allowed port. */
    fun isSafeHttpsUrl(rawUrl: String?): Boolean {
        val uri = parseHttpsUri(rawUrl) ?: return false
        return !isPrivateOrLocalHost(uri.host)
    }

    /** Parses [rawUrl] and returns a [URI] only if scheme is HTTPS, port is allowed, and host is valid. */
    fun parseHttpsUri(rawUrl: String?): URI? {
        if (rawUrl.isNullOrBlank()) return null
        val cleaned = rawUrl.trim()
        if (cleaned.length > 4096) return null
        if (cleaned.contains('\\') || anyControlOrWhitespaceRegex.containsMatchIn(cleaned)) return null
        val uri = runCatching { URI(cleaned) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.host.isNullOrBlank()) return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        if (!isAllowedPort(uri.port)) return null
        return uri
    }

    /**
     * Checks literal hostnames and IP strings against loopback, private, link-local,
     * multicast, CGNAT, reserved, non-canonical numeric IPv4 tricks, and internal suffixes.
     */
    fun isPrivateOrLocalHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return true
        val h = host.trim()
            .removePrefix("[")
            .removeSuffix("]")
            .substringBefore('%')
            .trimEnd('.')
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

        // Reject decimal integer, hex, octal, or short-form IPv4 host tricks (e.g. 2130706433, 0x7f000001, 127.1).
        if (!h.contains(':') && numericOrHexHostRegex.matches(h)) {
            if (!standardIpv4Regex.matches(h)) return true
            val octets = h.split('.')
            if (octets.any { it.length > 1 && it.startsWith('0') }) return true
            val nums = octets.mapNotNull { it.toIntOrNull() }
            if (nums.size != 4 || nums.any { it !in 0..255 }) return true
            if (isRestrictedIpv4Octets(nums[0], nums[1], nums[2])) return true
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
                h.startsWith("ff") || h.startsWith("2001:db8:") ||
                h.startsWith("2001:0db8:") || h.startsWith("2002:") ||
                h.startsWith("2001:0:") || h.startsWith("2001:0000:")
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
        val safeHost = host?.trim()?.trimEnd('.') ?: return false
        val addresses = runCatching { InetAddress.getAllByName(safeHost) }.getOrNull()
        if (addresses.isNullOrEmpty()) return false
        return addresses.none { isRestrictedInetAddress(it) }
    }

    private fun isRestrictedIpv4Octets(o0: Int, o1: Int, o2: Int): Boolean {
        return o0 == 0 ||
            o0 == 10 ||
            o0 == 127 ||
            (o0 == 100 && o1 in 64..127) ||
            (o0 == 169 && o1 == 254) ||
            (o0 == 172 && o1 in 16..31) ||
            (o0 == 192 && o1 == 0 && (o2 == 0 || o2 == 2)) ||
            (o0 == 192 && o1 == 168) ||
            (o0 == 198 && (o1 == 18 || o1 == 19)) ||
            (o0 == 198 && o1 == 51 && o2 == 100) ||
            (o0 == 203 && o1 == 0 && o2 == 113) ||
            o0 >= 224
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
                isRestrictedIpv4Octets(
                    o0 = b[0].toInt() and 0xFF,
                    o1 = b[1].toInt() and 0xFF,
                    o2 = b[2].toInt() and 0xFF,
                )
            }
            is Inet6Address -> {
                val b = address.address
                val b0 = b[0].toInt() and 0xFF
                val b1 = b[1].toInt() and 0xFF
                val b2 = b[2].toInt() and 0xFF
                val b3 = b[3].toInt() and 0xFF
                // Unique local fc00::/7
                if ((b0 and 0xFE) == 0xFC) return true
                // Link-local fe80::/10
                if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true
                // Documentation 2001:db8::/32
                if (b0 == 0x20 && b1 == 0x01 && b2 == 0x0D && b3 == 0xB8) return true
                // Teredo 2001:0000::/32
                if (b0 == 0x20 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) return true
                // 6to4 2002::/16
                if (b0 == 0x20 && b1 == 0x02) return true
                // IPv4-mapped ::ffff:0:0/96
                val isMapped = (0..9).all { b[it].toInt() == 0 } &&
                    (b[10].toInt() and 0xFF) == 0xFF &&
                    (b[11].toInt() and 0xFF) == 0xFF
                if (isMapped) {
                    return isRestrictedIpv4Octets(
                        o0 = b[12].toInt() and 0xFF,
                        o1 = b[13].toInt() and 0xFF,
                        o2 = b[14].toInt() and 0xFF,
                    )
                }
                false
            }
            else -> true
        }
    }

    fun isAdOrTrackerUrl(rawUrl: String): Boolean {
        return AdAndResourceBlocker.isAdOrTrackerUrl(rawUrl)
    }

    fun isBlockedStaticAsset(rawUrl: String): Boolean {
        return AdAndResourceBlocker.isBlockedStaticAsset(rawUrl)
    }

    fun isDangerousExtensionUrl(rawUrl: String): Boolean {
        return AdAndResourceBlocker.isDangerousExtension(rawUrl) ||
            WebSafetyGuard.isDangerousDownloadUrl(rawUrl)
    }

    fun isVideoStreamUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase(Locale.US)
        if (isAdOrTrackerUrl(lower) || isDangerousExtensionUrl(lower)) return false
        return videoStreamTokens.any { lower.contains(it) }
    }

    /**
     * Checks that [candidateHost] is either identical to [baseHost] or a direct/nested subdomain of it.
     * Prevents leaking ephemeral session cookies to unrelated redirect/CDN hosts.
     */
    fun isSameHostOrSubdomain(candidateHost: String?, baseHost: String?): Boolean {
        val cand = candidateHost?.trim()?.trimEnd('.')?.lowercase(Locale.US).orEmpty()
        val base = baseHost?.trim()?.trimEnd('.')?.lowercase(Locale.US).orEmpty()
        if (cand.isEmpty() || base.isEmpty() || !base.contains('.')) return false
        if (isPrivateOrLocalHost(cand) || isPrivateOrLocalHost(base)) return false
        return cand == base || cand.endsWith(".$base")
    }

    /**
     * Validates and trims a raw Cookie header string obtained from WebView's CookieManager.
     * Drops invalid names, control characters, excessive pairs, and oversized payloads.
     */
    fun sanitizeCookieHeader(rawCookie: String?, maxChars: Int = 1024, maxPairs: Int = 12): String? {
        if (rawCookie.isNullOrBlank()) return null
        if (!isSafeHeaderValue(rawCookie)) return null
        val cleanPairs = mutableListOf<String>()
        for (part in rawCookie.split(';')) {
            if (cleanPairs.size >= maxPairs) break
            val trimmed = part.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx <= 0) continue
            val name = trimmed.substring(0, eqIdx).trim()
            val value = trimmed.substring(eqIdx + 1).trim()
            if (!validCookieNameRegex.matches(name)) continue
            if (value.isEmpty() || value.any { it.code < 0x21 || it.code == 0x7F || it == ';' }) continue
            val pair = "$name=$value"
            val projected = if (cleanPairs.isEmpty()) pair.length else cleanPairs.sumOf { it.length + 2 } + pair.length
            if (projected > maxChars) break
            cleanPairs += pair
        }
        return cleanPairs.joinToString("; ").takeIf { it.isNotEmpty() }
    }

    /**
     * Sanitizes user descriptions or page snippets before passing them to LiteRT-LM.
     * Strips HTML tags, invisible/tag Unicode, control chars, role delimiters, and caps length.
     */
    fun sanitizePromptForAi(rawInput: String, maxChars: Int = MAX_AI_PROMPT_CHARS): String {
        return WebSafetyGuard.sanitizeShortText(rawInput, maxChars = maxChars)
    }

    /** Computes a safe Origin/Referer header value for ExoPlayer given a validated HTTPS URL. */
    fun extractOriginHeader(rawUrl: String?): String {
        val uri = parseHttpsUri(rawUrl) ?: return ""
        val host = uri.host ?: return ""
        val portSuffix = if (uri.port > 0 && uri.port != 443) ":${uri.port}" else ""
        val origin = "https://$host$portSuffix/"
        return origin.takeIf { isSafeHeaderValue(it) }.orEmpty()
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
