package com.example.data.video

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

enum class BlockReason {
    ALLOW,
    UNSAFE_METHOD,
    AD_OR_TRACKER_DOMAIN,
    AD_OR_TRACKER_PATH,
    DANGEROUS_DOWNLOAD,
    STATIC_ASSET,
    UNSAFE_URL,
}

data class BlockerMetrics(
    val blockedAds: Int,
    val blockedAssets: Int,
    val blockedDangerous: Int,
    val blockedMethods: Int,
)

/**
 * O(1) domain-suffix ad, tracker, cryptominer, dangerous-download, and static-asset blocker
 * for the hardened headless video extractor WebView.
 *
 * Improvements over a naive filter:
 * - Walks host labels with exact dot-boundary matching in a HashSet (avoids substring false positives).
 * - Blocks cryptominers, malvertising networks, and dangerous executable/installer downloads.
 * - Blocks non-idempotent HTTP methods (POST/PUT/DELETE/PATCH) to prevent silent telemetry/exfiltration.
 * - Returns hardened empty responses with `X-Content-Type-Options: nosniff` and `Cache-Control: no-store`.
 */
object AdAndResourceBlocker {

    private val allowedMethods = setOf("GET", "HEAD")

    private val blockedDomains = hashSetOf(
        // Core ad/tracker networks (V3 + extended)
        "doubleclick.net",
        "2mdn.net",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "pagead2.googlesyndication.com",
        "facebook.net",
        "facebook.com",
        "fbcdn.net",
        "adnxs.com",
        "adsrvr.org",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com",
        "juicyads.com",
        "trafficjunky.net",
        "mgid.com",
        "taboola.com",
        "outbrain.com",
        "yandex.ru",
        "mc.yandex.ru",
        "scorecardresearch.com",
        "criteo.com",
        "criteo.net",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "smartadserver.com",
        "histats.com",
        "dtscout.com",
        "acscdn.com",
        "adsterra.com",
        "clickadu.com",
        "hilltopads.net",
        "hilltopads.com",
        "moatads.com",
        "quantserve.com",
        "revcontent.com",
        "hotjar.com",
        "zedo.com",
        "adcolony.com",
        "applovin.com",
        "vungle.com",
        "inmobi.com",
        "ironsrc.com",
        "chartboost.com",
        "tapjoy.com",
        "amazon-adsystem.com",
        "aaxads.com",
        "adform.net",
        "casalemedia.com",
        "indexww.com",
        "bidswitch.net",
        "advertising.com",
        "serving-sys.com",
        "exponential.com",
        "onclkds.com",
        "onclickads.net",
        "onclickpredictiv.com",
        "popmyads.com",
        "shorte.st",
        "adf.ly",
        // Cryptominers & abusive scripts
        "coinhive.com",
        "coin-hive.com",
        "cryptoloot.pro",
        "crypto-loot.com",
        "coinimp.com",
        "jsecoin.com",
        "minero.cc",
        "webminepool.com",
        "authedmine.com",
    )

    private val blockedStaticExtensions = setOf(
        ".css", ".woff", ".woff2", ".ttf", ".eot", ".otf",
        ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico", ".bmp", ".avif",
    )

    private val blockedDangerousExtensions = setOf(
        ".apk", ".apks", ".xapk", ".aab", ".exe", ".msi", ".dmg", ".pkg",
        ".bat", ".cmd", ".ps1", ".sh", ".vbs", ".scr", ".jar", ".dex",
        ".so", ".dll", ".iso", ".bin", ".rar", ".7z", ".zip", ".tar", ".gz",
        ".wasm",
    )

    private val adPathTokens = listOf(
        "/ads/",
        "/adserver",
        "/pagead",
        "/popunder",
        "popunder",
        "/vast",
        "vast.xml",
        "/vmap",
        "vmap",
        "/preroll",
        "preroll",
        "/midroll",
        "midroll",
        "/postroll",
        "postroll",
        "/analytics/",
        "clicktrack",
        "adsystem",
        "pixel.gif",
        "coinhive",
        "cryptonight",
        "facebook.net/tr",
    )

    private val blockedHostPrefixes = listOf(
        "ads.",
        "adservice.",
        "analytics.",
        "tracker.",
        "telemetry.",
        "pixel.",
        "metrics.",
    )

    private val emptyResponseHeaders = mapOf(
        "Cache-Control" to "no-store, no-cache, must-revalidate",
        "X-Content-Type-Options" to "nosniff",
        "Pragma" to "no-cache",
    )

    private val blockedAdsCounter = AtomicInteger(0)
    private val blockedAssetsCounter = AtomicInteger(0)
    private val blockedDangerousCounter = AtomicInteger(0)
    private val blockedMethodsCounter = AtomicInteger(0)

    /** Returns an empty hardened response that stops ad/asset downloads without triggering retry loops. */
    fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            200,
            "OK",
            emptyResponseHeaders,
            ByteArrayInputStream(ByteArray(0)),
        )
    }

    /** Evaluates a [WebResourceRequest] and returns whether it should be blocked. */
    fun shouldBlock(request: WebResourceRequest?): Boolean {
        val req = request ?: return true
        val method = req.method?.uppercase(Locale.US) ?: "GET"
        val urlText = req.url?.toString() ?: return true
        return evaluate(urlText, method) != BlockReason.ALLOW
    }

    /** Pure-Kotlin evaluator returning the exact [BlockReason] and updating session counters. */
    fun evaluate(rawUrl: String, method: String = "GET"): BlockReason {
        val upperMethod = method.trim().uppercase(Locale.US)
        if (upperMethod !in allowedMethods) {
            blockedMethodsCounter.incrementAndGet()
            return BlockReason.UNSAFE_METHOD
        }

        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: run {
            blockedDangerousCounter.incrementAndGet()
            return BlockReason.UNSAFE_URL
        }
        val host = uri.host?.trim()?.trimEnd('.')?.lowercase(Locale.US).orEmpty()
        if (host.isEmpty()) {
            blockedDangerousCounter.incrementAndGet()
            return BlockReason.UNSAFE_URL
        }

        val path = uri.rawPath?.lowercase(Locale.US).orEmpty()
        val lowerFull = rawUrl.lowercase(Locale.US)

        if (isDomainBlocked(host)) {
            blockedAdsCounter.incrementAndGet()
            return BlockReason.AD_OR_TRACKER_DOMAIN
        }

        if (blockedHostPrefixes.any { host.startsWith(it) } ||
            adPathTokens.any { path.contains(it) || lowerFull.contains(it) }
        ) {
            blockedAdsCounter.incrementAndGet()
            return BlockReason.AD_OR_TRACKER_PATH
        }

        val ext = extractExtension(path)
        if (ext in blockedDangerousExtensions) {
            blockedDangerousCounter.incrementAndGet()
            return BlockReason.DANGEROUS_DOWNLOAD
        }

        if (ext in blockedStaticExtensions) {
            blockedAssetsCounter.incrementAndGet()
            return BlockReason.STATIC_ASSET
        }

        return BlockReason.ALLOW
    }

    /** Checks whether [host] or any parent domain exists in [blockedDomains] in O(labels) time. */
    fun isDomainBlocked(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        var currentHost = host.trim().trimEnd('.').lowercase(Locale.US)
        if (currentHost in blockedDomains) return true
        while (currentHost.contains('.')) {
            if (currentHost in blockedDomains) return true
            currentHost = currentHost.substringAfter('.')
        }
        return false
    }

    /** Returns true if [rawUrl] points to an ad, tracker, or cryptominer domain/path. */
    fun isAdOrTrackerUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        val host = uri.host?.trim()?.trimEnd('.')?.lowercase(Locale.US).orEmpty()
        if (isDomainBlocked(host)) return true
        if (blockedHostPrefixes.any { host.startsWith(it) }) return true
        val lowerFull = rawUrl.lowercase(Locale.US)
        val path = uri.rawPath?.lowercase(Locale.US).orEmpty()
        return adPathTokens.any { path.contains(it) || lowerFull.contains(it) }
    }

    /** Returns true if [rawUrl] ends with a blocked visual/style/font asset extension. */
    fun isBlockedStaticAsset(rawUrl: String): Boolean {
        val pathOnly = rawUrl.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return extractExtension(pathOnly) in blockedStaticExtensions
    }

    /** Returns true if [rawUrl] ends with a dangerous executable, script, archive, or wasm extension. */
    fun isDangerousExtension(rawUrl: String): Boolean {
        val pathOnly = rawUrl.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return extractExtension(pathOnly) in blockedDangerousExtensions
    }

    fun snapshot(): BlockerMetrics = BlockerMetrics(
        blockedAds = blockedAdsCounter.get(),
        blockedAssets = blockedAssetsCounter.get(),
        blockedDangerous = blockedDangerousCounter.get(),
        blockedMethods = blockedMethodsCounter.get(),
    )

    internal fun resetMetricsForTests() {
        blockedAdsCounter.set(0)
        blockedAssetsCounter.set(0)
        blockedDangerousCounter.set(0)
        blockedMethodsCounter.set(0)
    }

    private fun extractExtension(path: String): String {
        val lastSegment = path.substringAfterLast('/')
        val dot = lastSegment.lastIndexOf('.')
        if (dot <= 0 || dot == lastSegment.lastIndex) return ""
        return lastSegment.substring(dot)
    }
}
