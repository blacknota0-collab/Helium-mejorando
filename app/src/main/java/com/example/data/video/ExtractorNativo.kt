package com.example.data.video

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.http.SslError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Hardened headless WebView ("Modo Búnker") that extracts direct ad-free HTTPS video streams
 * (.m3u8, .mpd, .mp4, .webm) while blocking cleartext traffic, private/local SSRF hosts,
 * pop-ups, downloads, file/content access, JS bridges, and ad/tracker domains.
 */
class ExtractorNativo(private val context: Context) {

    suspend fun extraerFlujoVideo(
        urlPagina: String,
        timeoutMs: Long = 18_000L,
    ): ExtractedStream? {
        if (!VideoSecurityPolicy.isSafeHttpsUrl(urlPagina)) return null
        if (VideoSecurityPolicy.isVideoStreamUrl(urlPagina)) {
            return ExtractedStream(
                streamUrl = urlPagina.trim(),
                refererUrl = VideoSecurityPolicy.extractOriginHeader(urlPagina),
            )
        }
        return withTimeoutOrNull(timeoutMs) {
            extraerDesdeWebViewBlindado(urlPagina)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    private suspend fun extraerDesdeWebViewBlindado(urlPagina: String): ExtractedStream? =
        withContext(Dispatchers.Main) {
            val uriInicial = runCatching { Uri.parse(urlPagina) }.getOrNull() ?: return@withContext null
            if (!VideoSecurityPolicy.isSafeHttpsUrl(urlPagina) ||
                VideoSecurityPolicy.isPrivateOrLocalHost(uriInicial.host)
            ) {
                return@withContext null
            }

            suspendCancellableCoroutine { continuacion ->
                val finished = AtomicBoolean(false)
                val appContext = context.applicationContext

                runCatching { WebView.setWebContentsDebuggingEnabled(false) }

                val webView = WebView(appContext).apply {
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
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
                        mediaPlaybackRequiresUserGesture = false
                        mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                        userAgentString = VideoSecurityPolicy.MOBILE_USER_AGENT
                    }
                    runCatching {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(false)
                        cm.setAcceptThirdPartyCookies(this, false)
                        cm.removeAllCookies(null)
                        WebStorage.getInstance().deleteAllData()
                    }
                    setDownloadListener { _, _, _, _, _ -> }
                    webChromeClient = object : WebChromeClient() {
                        override fun onPermissionRequest(request: PermissionRequest?) {
                            request?.deny()
                        }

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

                fun limpiarYResponder(resultado: ExtractedStream?) {
                    if (finished.compareAndSet(false, true)) {
                        runCatching {
                            webView.stopLoading()
                            webView.loadUrl("about:blank")
                            CookieManager.getInstance().removeAllCookies(null)
                            CookieManager.getInstance().flush()
                            WebStorage.getInstance().deleteAllData()
                            webView.clearHistory()
                            webView.clearCache(true)
                            webView.destroy()
                        }
                        if (continuacion.isActive) {
                            continuacion.resume(resultado)
                        }
                    }
                }

                fun emptyBlockedResponse(): WebResourceResponse =
                    WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))

                webView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val uri = request?.url ?: return true
                        val urlText = uri.toString()
                        if (!VideoSecurityPolicy.isSafeHttpsUrl(urlText) ||
                            VideoSecurityPolicy.isPrivateOrLocalHost(uri.host) ||
                            VideoSecurityPolicy.isAdOrTrackerUrl(urlText)
                        ) {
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
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        if (finished.get()) return emptyBlockedResponse()
                        val uri = request?.url ?: return emptyBlockedResponse()
                        val urlPeticion = uri.toString()

                        if (!VideoSecurityPolicy.isSafeHttpsUrl(urlPeticion) ||
                            !VideoSecurityPolicy.resolvesToPublicAddressesOnly(uri.host)
                        ) {
                            return emptyBlockedResponse()
                        }

                        if (VideoSecurityPolicy.isAdOrTrackerUrl(urlPeticion)) {
                            return emptyBlockedResponse()
                        }

                        if (VideoSecurityPolicy.isVideoStreamUrl(urlPeticion)) {
                            val referer = request.requestHeaders?.entries
                                ?.firstOrNull { it.key.equals("Referer", ignoreCase = true) }
                                ?.value
                                ?.takeIf { VideoSecurityPolicy.isSafeHttpsUrl(it) }
                                ?: VideoSecurityPolicy.extractOriginHeader(urlPagina)
                            val extracted = ExtractedStream(
                                streamUrl = urlPeticion,
                                refererUrl = referer,
                            )
                            view?.post { limpiarYResponder(extracted) }
                            return emptyBlockedResponse()
                        }

                        if (VideoSecurityPolicy.isBlockedStaticAsset(urlPeticion)) {
                            return emptyBlockedResponse()
                        }

                        return super.shouldInterceptRequest(view, request)
                    }
                }

                continuacion.invokeOnCancellation {
                    webView.post { limpiarYResponder(null) }
                }

                webView.loadUrl(urlPagina)
            }
        }
}
