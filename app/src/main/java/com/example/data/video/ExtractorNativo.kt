package com.example.data.video

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/**
 * Hardened headless WebView ("Modo Búnker V3") that extracts direct HTTPS video streams
 * (.m3u8, .mpd, .mp4, .webm) from pages and nested iframes (same-origin recursive DOM scan +
 * cross-origin safe hop with Referer propagation) while blocking ads, trackers, cryptominers,
 * dangerous downloads, non-GET/HEAD exfiltration methods, Service Workers, pop-ups,
 * cleartext traffic, private/reserved IPs, and third-party cookies.
 */
class ExtractorNativo(private val context: Context) {

    suspend fun extraerFlujoVideo(
        urlPagina: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        maxIframeDepth: Int = DEFAULT_MAX_IFRAME_DEPTH,
    ): ExtractedStream? {
        val cleanPageUrl = urlPagina.trim()
        if (!VideoSecurityPolicy.isSafeHttpsUrl(cleanPageUrl) ||
            VideoSecurityPolicy.isDangerousExtensionUrl(cleanPageUrl)
        ) {
            return null
        }
        val initialHost = VideoSecurityPolicy.parseHttpsUri(cleanPageUrl)?.host ?: return null
        val isPublic = withContext(Dispatchers.IO) {
            VideoSecurityPolicy.resolvesToPublicAddressesOnly(initialHost)
        }
        if (!isPublic) return null

        if (VideoSecurityPolicy.isVideoStreamUrl(cleanPageUrl)) {
            return ExtractedStream(
                streamUrl = cleanPageUrl,
                refererUrl = VideoSecurityPolicy.extractOriginHeader(cleanPageUrl),
                userAgent = VideoSecurityPolicy.MOBILE_USER_AGENT,
            )
        }
        return withTimeoutOrNull(timeoutMs.coerceIn(5_000L, 30_000L)) {
            extraerDesdeWebViewBlindado(
                targetUrl = cleanPageUrl,
                maxIframeDepth = maxIframeDepth.coerceIn(1, MAX_ALLOWED_IFRAME_DEPTH),
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    private suspend fun extraerDesdeWebViewBlindado(
        targetUrl: String,
        maxIframeDepth: Int,
    ): ExtractedStream? = withContext(Dispatchers.Main) {
        val uriInicial = runCatching { Uri.parse(targetUrl) }.getOrNull() ?: return@withContext null
        if (!VideoSecurityPolicy.isSafeHttpsUrl(targetUrl) ||
            VideoSecurityPolicy.isPrivateOrLocalHost(uriInicial.host)
        ) {
            return@withContext null
        }

        // Disable WebView debugging & Service Workers globally so pages cannot persist in background.
        runCatching { WebView.setWebContentsDebuggingEnabled(false) }
        runCatching {
            val swController = ServiceWorkerController.getInstance()
            swController.serviceWorkerWebSettings.apply {
                allowContentAccess = false
                allowFileAccess = false
                blockNetworkLoads = true
                cacheMode = WebSettings.LOAD_NO_CACHE
            }
            swController.setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest?): WebResourceResponse {
                    return AdAndResourceBlocker.emptyResponse()
                }
            })
        }

        suspendCancellableCoroutine { continuacion ->
            val finished = AtomicBoolean(false)
            val interceptedCount = AtomicInteger(0)
            val blockedCount = AtomicInteger(0)
            val iframeDepth = AtomicInteger(0)
            val activePageUrlRef = AtomicReference(targetUrl)
            val visitedUrls = LinkedHashSet<String>().apply { add(targetUrl) }
            val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val pendingJobs = mutableListOf<Job>()
            val appContext = context.applicationContext

            val webView = WebView(appContext).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = false
                    blockNetworkImage = true
                    mediaPlaybackRequiresUserGesture = false
                    allowFileAccess = false
                    allowContentAccess = false
                    allowFileAccessFromFileURLs = false
                    allowUniversalAccessFromFileURLs = false
                    setSupportMultipleWindows(false)
                    javaScriptCanOpenWindowsAutomatically = false
                    saveFormData = false
                    databaseEnabled = false
                    setGeolocationEnabled(false)
                    safeBrowsingEnabled = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    userAgentString = VideoSecurityPolicy.MOBILE_USER_AGENT
                }
                // Clear prior state; allow first-party ephemeral cookies only during extraction
                // so anti-403 player session tokens work, while blocking ALL third-party cookies.
                runCatching {
                    val cm = CookieManager.getInstance()
                    cm.removeAllCookies(null)
                    cm.flush()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(this, false)
                    WebStorage.getInstance().deleteAllData()
                }
                setDownloadListener { _, _, _, _, _ ->
                    blockedCount.incrementAndGet()
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onPermissionRequest(request: PermissionRequest?) {
                        request?.deny()
                    }

                    override fun onGeolocationPermissionsShowPrompt(
                        origin: String?,
                        callback: GeolocationPermissions.Callback?,
                    ) {
                        callback?.invoke(origin, false, false)
                    }

                    override fun onCreateWindow(
                        view: WebView?,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: android.os.Message?,
                    ): Boolean = false

                    override fun onJsAlert(
                        view: WebView?,
                        url: String?,
                        message: String?,
                        result: JsResult?,
                    ): Boolean {
                        result?.cancel()
                        return true
                    }

                    override fun onJsConfirm(
                        view: WebView?,
                        url: String?,
                        message: String?,
                        result: JsResult?,
                    ): Boolean {
                        result?.cancel()
                        return true
                    }

                    override fun onJsPrompt(
                        view: WebView?,
                        url: String?,
                        message: String?,
                        defaultValue: String?,
                        result: JsPromptResult?,
                    ): Boolean {
                        result?.cancel()
                        return true
                    }

                    override fun onShowFileChooser(
                        webView: WebView?,
                        filePathCallback: ValueCallback<Array<Uri>>?,
                        fileChooserParams: FileChooserParams?,
                    ): Boolean {
                        filePathCallback?.onReceiveValue(null)
                        return true
                    }
                }
            }

            fun wipeCookiesAndDestroy() {
                runCatching {
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(false)
                    cm.setAcceptThirdPartyCookies(webView, false)
                    cm.removeAllCookies(null)
                    cm.flush()
                }
                runCatching { WebStorage.getInstance().deleteAllData() }
                runCatching {
                    webView.stopLoading()
                    webView.loadUrl("about:blank")
                    webView.clearHistory()
                    webView.clearCache(true)
                    webView.destroy()
                }
            }

            fun captureAndFinish(rawVideoUrl: String, rawReferer: String) {
                if (finished.get()) return
                val cleanVideoUrl = rawVideoUrl.trim()
                if (!VideoSecurityPolicy.isSafeHttpsUrl(cleanVideoUrl) ||
                    VideoSecurityPolicy.isAdOrTrackerUrl(cleanVideoUrl) ||
                    VideoSecurityPolicy.isDangerousExtensionUrl(cleanVideoUrl)
                ) {
                    return
                }
                val safeReferer = rawReferer.trim().takeIf {
                    VideoSecurityPolicy.isSafeHttpsUrl(it) && VideoSecurityPolicy.isSafeHeaderValue(it)
                } ?: VideoSecurityPolicy.extractOriginHeader(activePageUrlRef.get())

                // Capture ephemeral cookie only for the stream host (or referer host if same site),
                // binding cookieAllowedHost strictly to the host that actually owns the cookie,
                // then immediately wipe CookieManager before resuming.
                val cookieMatch = runCatching {
                    val cm = CookieManager.getInstance()
                    val fromStream = cm.getCookie(cleanVideoUrl)?.takeIf { it.isNotBlank() }
                    if (fromStream != null) {
                        VideoSecurityPolicy.parseHttpsUri(cleanVideoUrl)?.host to fromStream
                    } else {
                        val fromReferer = cm.getCookie(safeReferer)?.takeIf { it.isNotBlank() }
                        if (fromReferer != null) {
                            VideoSecurityPolicy.parseHttpsUri(safeReferer)?.host to fromReferer
                        } else {
                            null
                        }
                    }
                }.getOrNull()
                val safeCookie = VideoSecurityPolicy.sanitizeCookieHeader(cookieMatch?.second)
                val cookieOwnerHost = cookieMatch?.first?.takeIf { safeCookie != null }

                if (finished.compareAndSet(false, true)) {
                    pendingJobs.forEach { it.cancel() }
                    pendingJobs.clear()
                    wipeCookiesAndDestroy()
                    val result = ExtractedStream(
                        streamUrl = cleanVideoUrl,
                        refererUrl = safeReferer,
                        userAgent = VideoSecurityPolicy.MOBILE_USER_AGENT,
                        cookies = safeCookie,
                        cookieAllowedHost = cookieOwnerHost,
                        iframeDepthUsed = iframeDepth.get(),
                        blockedRequestsCount = blockedCount.get(),
                    )
                    if (continuacion.isActive) {
                        continuacion.resume(result)
                    }
                }
            }

            fun cancelAndDestroy() {
                if (finished.compareAndSet(false, true)) {
                    pendingJobs.forEach { it.cancel() }
                    pendingJobs.clear()
                    wipeCookiesAndDestroy()
                    if (continuacion.isActive) {
                        continuacion.resume(null)
                    }
                }
            }

            fun runDomInspection(view: WebView?, pageUrl: String) {
                if (finished.get() || view == null) return
                inspectDomForVideoOrIframe(view) { foundVideoUrl, foundIframeUrl ->
                    if (finished.get()) return@inspectDomForVideoOrIframe
                    when {
                        !foundVideoUrl.isNullOrBlank() &&
                            VideoSecurityPolicy.isSafeHttpsUrl(foundVideoUrl) &&
                            VideoSecurityPolicy.isVideoStreamUrl(foundVideoUrl) -> {
                            val job = workerScope.launch {
                                val host = VideoSecurityPolicy.parseHttpsUri(foundVideoUrl)?.host
                                val publicOk = withContext(Dispatchers.IO) {
                                    VideoSecurityPolicy.resolvesToPublicAddressesOnly(host)
                                }
                                if (publicOk && !finished.get()) {
                                    captureAndFinish(foundVideoUrl, pageUrl)
                                }
                            }
                            pendingJobs += job
                        }

                        !foundIframeUrl.isNullOrBlank() &&
                            iframeDepth.get() < maxIframeDepth &&
                            visitedUrls.size < MAX_VISITED_URLS &&
                            VideoSecurityPolicy.isSafeHttpsUrl(foundIframeUrl) &&
                            !VideoSecurityPolicy.isAdOrTrackerUrl(foundIframeUrl) &&
                            !VideoSecurityPolicy.isDangerousExtensionUrl(foundIframeUrl) -> {
                            val added = synchronized(visitedUrls) { visitedUrls.add(foundIframeUrl) }
                            if (!added) return@inspectDomForVideoOrIframe
                            val job = workerScope.launch {
                                val host = VideoSecurityPolicy.parseHttpsUri(foundIframeUrl)?.host
                                val publicOk = withContext(Dispatchers.IO) {
                                    VideoSecurityPolicy.resolvesToPublicAddressesOnly(host)
                                }
                                if (!publicOk || finished.get()) {
                                    blockedCount.incrementAndGet()
                                    return@launch
                                }
                                iframeDepth.incrementAndGet()
                                activePageUrlRef.set(foundIframeUrl)
                                val safeRef = pageUrl.takeIf {
                                    VideoSecurityPolicy.isSafeHttpsUrl(it) &&
                                        VideoSecurityPolicy.isSafeHeaderValue(it)
                                } ?: targetUrl
                                view.loadUrl(foundIframeUrl, mapOf("Referer" to safeRef))
                            }
                            pendingJobs += job
                        }
                    }
                }
            }

            webView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    if (finished.get()) return true
                    val uri = request?.url ?: return true
                    val urlText = uri.toString()
                    if (!VideoSecurityPolicy.isSafeHttpsUrl(urlText) ||
                        VideoSecurityPolicy.isPrivateOrLocalHost(uri.host) ||
                        VideoSecurityPolicy.isAdOrTrackerUrl(urlText) ||
                        VideoSecurityPolicy.isDangerousExtensionUrl(urlText) ||
                        visitedUrls.size >= MAX_VISITED_URLS
                    ) {
                        blockedCount.incrementAndGet()
                        return true
                    }
                    // Block pop-up navigations outside main frame without user gesture.
                    if (request.isForMainFrame && !synchronized(visitedUrls) { visitedUrls.add(urlText) }) {
                        return true
                    }
                    return false
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: SslErrorHandler?,
                    error: SslError?,
                ) {
                    handler?.cancel()
                    blockedCount.incrementAndGet()
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?,
                ): Boolean {
                    cancelAndDestroy()
                    return true
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    if (finished.get()) return AdAndResourceBlocker.emptyResponse()
                    if (interceptedCount.incrementAndGet() > MAX_INTERCEPTED_REQUESTS) {
                        blockedCount.incrementAndGet()
                        return AdAndResourceBlocker.emptyResponse()
                    }

                    val req = request ?: return AdAndResourceBlocker.emptyResponse()
                    val uri = req.url ?: return AdAndResourceBlocker.emptyResponse()
                    val urlPeticion = uri.toString()
                    val method = req.method ?: "GET"

                    // 1. Strict HTTPS + public DNS check (safe here: runs on WebView background IO thread).
                    if (!VideoSecurityPolicy.isSafeHttpsUrl(urlPeticion) ||
                        !VideoSecurityPolicy.resolvesToPublicAddressesOnly(uri.host)
                    ) {
                        blockedCount.incrementAndGet()
                        return AdAndResourceBlocker.emptyResponse()
                    }

                    // 2. Highest priority: detect valid video stream (.m3u8, .mp4, .mpd, .webm) BEFORE
                    // static asset filtering, while rejecting ads/dangerous extensions/non-GET methods.
                    if (method.equals("GET", ignoreCase = true) || method.equals("HEAD", ignoreCase = true)) {
                        if (VideoSecurityPolicy.isVideoStreamUrl(urlPeticion)) {
                            val requestReferer = req.requestHeaders?.entries
                                ?.firstOrNull { it.key.equals("Referer", ignoreCase = true) }
                                ?.value
                                ?.takeIf {
                                    VideoSecurityPolicy.isSafeHttpsUrl(it) &&
                                        VideoSecurityPolicy.isSafeHeaderValue(it)
                                }
                                ?: activePageUrlRef.get()
                            view?.post { captureAndFinish(urlPeticion, requestReferer) }
                            return AdAndResourceBlocker.emptyResponse()
                        }
                    }

                    // 3. O(1) ad, tracker, cryptominer, dangerous download, non-GET/HEAD method & asset filter.
                    if (AdAndResourceBlocker.evaluate(urlPeticion, method) != BlockReason.ALLOW) {
                        blockedCount.incrementAndGet()
                        return AdAndResourceBlocker.emptyResponse()
                    }

                    return super.shouldInterceptRequest(view, req)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (finished.get()) return
                    val current = url?.takeIf { VideoSecurityPolicy.isSafeHttpsUrl(it) }
                        ?: activePageUrlRef.get()
                    activePageUrlRef.set(current)

                    // Immediate DOM scan + bounded retries for lazy-loaded JS players.
                    runDomInspection(view, current)
                    val retryJob = workerScope.launch {
                        for (waitMs in DOM_RETRY_DELAYS_MS) {
                            delay(waitMs)
                            if (finished.get()) break
                            runDomInspection(view, activePageUrlRef.get())
                        }
                    }
                    pendingJobs += retryJob
                }
            }

            continuacion.invokeOnCancellation {
                webView.post { cancelAndDestroy() }
            }

            webView.loadUrl(targetUrl)
        }
    }

    private fun inspectDomForVideoOrIframe(
        webView: WebView,
        onResult: (videoUrl: String?, iframeUrl: String?) -> Unit,
    ) {
        val jsCode = """
            (function() {
                var MAX_DEPTH = 4;
                var clicks = 0;

                function safeHttpUrl(raw) {
                    if (!raw || typeof raw !== 'string') return '';
                    var trimmed = raw.trim();
                    if (trimmed.indexOf('https://') === 0) return trimmed;
                    return '';
                }

                function isLikelyAdUrl(url) {
                    var lower = url.toLowerCase();
                    return lower.indexOf('/ads/') !== -1 ||
                        lower.indexOf('doubleclick') !== -1 ||
                        lower.indexOf('googlesyndication') !== -1 ||
                        lower.indexOf('facebook') !== -1 ||
                        lower.indexOf('popads') !== -1 ||
                        lower.indexOf('popunder') !== -1 ||
                        lower.indexOf('exoclick') !== -1 ||
                        lower.indexOf('vast') !== -1 ||
                        lower.indexOf('analytics') !== -1;
                }

                function scanDocument(doc, depth) {
                    if (!doc || depth > MAX_DEPTH) return null;
                    try {
                        var v = doc.querySelector('video');
                        if (v) {
                            var vSrc = safeHttpUrl(v.currentSrc || v.src || '');
                            if (vSrc && !isLikelyAdUrl(vSrc)) return vSrc;
                        }
                        var sources = doc.querySelectorAll('video source');
                        for (var sIdx = 0; sIdx < sources.length; sIdx++) {
                            var sSrc = safeHttpUrl(sources[sIdx].src || sources[sIdx].getAttribute('src') || '');
                            if (sSrc && !isLikelyAdUrl(sSrc)) return sSrc;
                        }

                        if (clicks < 2) {
                            var btn = doc.querySelector('.vjs-big-play-button, button[aria-label*="Play" i], button[aria-label*="Reproducir" i], .jw-display-icon-container');
                            if (btn && btn.tagName !== 'A') {
                                clicks++;
                                try { btn.click(); } catch (e) {}
                            }
                        }

                        var frames = doc.querySelectorAll('iframe');
                        for (var i = 0; i < frames.length; i++) {
                            try {
                                var innerDoc = frames[i].contentDocument || (frames[i].contentWindow && frames[i].contentWindow.document);
                                var nestedVideo = scanDocument(innerDoc, depth + 1);
                                if (nestedVideo) return nestedVideo;
                            } catch (e) {}
                        }
                    } catch (e) {}
                    return null;
                }

                var directVideo = scanDocument(document, 0);
                if (directVideo) {
                    return JSON.stringify({ video: directVideo, iframe: '' });
                }

                var iframes = Array.prototype.slice.call(document.querySelectorAll('iframe'));
                var bestIframe = '';
                var bestScore = -1;
                for (var j = 0; j < iframes.length; j++) {
                    var f = iframes[j];
                    var src = safeHttpUrl(f.src || f.getAttribute('data-src') || '');
                    if (!src || isLikelyAdUrl(src)) continue;
                    var w = f.offsetWidth || 0;
                    var h = f.offsetHeight || 0;
                    if (w < 200 && h < 120 && iframes.length > 1) continue;
                    var score = (w * h) + (iframes.length === 1 ? 10000 : 0);
                    if (score > bestScore) {
                        bestScore = score;
                        bestIframe = src;
                    }
                }
                return JSON.stringify({ video: '', iframe: bestIframe });
            })();
        """.trimIndent()

        runCatching {
            webView.evaluateJavascript(jsCode) { rawResult ->
                if (rawResult.isNullOrBlank() || rawResult.length > MAX_JS_RESULT_CHARS) {
                    onResult(null, null)
                    return@evaluateJavascript
                }
                try {
                    val jsonStr = JSONTokener(rawResult).nextValue() as? String ?: "{}"
                    val json = JSONObject(jsonStr)
                    val video = json.optString("video").trim().takeIf { it.isNotEmpty() && it.length <= 2048 }
                    val iframe = json.optString("iframe").trim().takeIf { it.isNotEmpty() && it.length <= 2048 }
                    onResult(video, iframe)
                } catch (_: Exception) {
                    onResult(null, null)
                }
            }
        }.onFailure {
            onResult(null, null)
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 18_000L
        const val DEFAULT_MAX_IFRAME_DEPTH = 3
        private const val MAX_ALLOWED_IFRAME_DEPTH = 4
        private const val MAX_VISITED_URLS = 10
        private const val MAX_INTERCEPTED_REQUESTS = 180
        private const val MAX_JS_RESULT_CHARS = 8_192
        private val DOM_RETRY_DELAYS_MS = longArrayOf(1_200L, 1_800L)
    }
}
