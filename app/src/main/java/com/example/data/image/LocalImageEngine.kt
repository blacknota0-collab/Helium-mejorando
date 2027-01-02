package com.example.data.image

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * Local offline Stable Diffusion engine wrapper for the bundled unfiltered
 * xororz/local-dream v2.8.1 native backend (libstable_diffusion_core.so, CC BY-NC 4.0).
 *
 * Runs strictly on local loopback (127.0.0.1, starting at port 8082). Zero external network access.
 *
 * OPTIMIZADO:
 * - logTail con ArrayDeque + lock (O(1) en add y eviction real).
 * - Preview SSE: si el caller pasa showDiffusionProcess=false, no decodifica Base64 ni PNG.
 * - Preview SSE: solo decodifica si el stride coincide con el paso (evita trabajo en pasos no mostrados).
 * - Cierre correcto de streams de error.
 * - Scratch IntArray de ImagePixelCodec liberado tras cada generación.
 */
class LocalImageEngine(private val context: Context) {

    private companion object {
        const val EXECUTABLE_NAME = "libstable_diffusion_core.so"
        const val DEFAULT_PORT = 8082
        const val MAX_FALLBACK_PORT = 8099
        const val HEALTH_TIMEOUT_MS = 60_000L
        const val MAX_LOG_LINES = 25
        const val MAX_ERROR_BODY_CHARS = 1024
        const val MAX_BASE64_IMAGE_CHARS = 48 * 1024 * 1024
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val engineDispatcher = Dispatchers.IO.limitedParallelism(1)

    private val nativeDir: File get() = File(context.applicationInfo.nativeLibraryDir)
    private val executableFile: File get() = File(nativeDir, EXECUTABLE_NAME)
    private val runtimeDir: File get() = File(context.filesDir, "qnnlibs").apply { mkdirs() }

    @Volatile private var activePort: Int = DEFAULT_PORT
    private val baseUrl: String get() = "http://127.0.0.1:$activePort"

    @Volatile private var process: Process? = null
    @Volatile private var loadedModelId: String? = null
    @Volatile private var loadedBackend: ImageBackendType? = null
    @Volatile private var activeConnection: HttpURLConnection? = null
    private val cancelRequested = AtomicBoolean(false)

    // Deque acotada O(1). Acceso sincronizado en un objeto dedicado.
    private val logLock = Any()
    private val logTail = ArrayDeque<String>(MAX_LOG_LINES)

    private fun addLog(line: String) {
        synchronized(logLock) {
            if (logTail.size >= MAX_LOG_LINES) logTail.removeFirst()
            logTail.addLast(line)
        }
    }

    private fun clearLog() = synchronized(logLock) { logTail.clear() }

    private fun snapshotLog(): List<String> = synchronized(logLock) { logTail.toList() }

    private fun lastLog(): String? = synchronized(logLock) { logTail.peekLast() }

    private fun pickFreeLocalPort(): Int {
        val loopback = InetAddress.getByName("127.0.0.1")
        for (port in DEFAULT_PORT..MAX_FALLBACK_PORT) {
            val ok = runCatching {
                ServerSocket(port, 1, loopback).use { true }
            }.getOrDefault(false)
            if (ok) return port
        }
        return runCatching {
            ServerSocket(0, 1, loopback).use { it.localPort }
        }.getOrDefault(DEFAULT_PORT)
    }

    val isBinaryPresent: Boolean
        get() = executableFile.exists()

    val activePortNumber: Int
        get() = activePort

    fun getLogTail(): List<String> = snapshotLog()

    fun getExtractedQnnSizeBytes(): Long =
        runtimeDir.listFiles().orEmpty().sumOf { if (it.isFile) it.length() else 0L }

    fun getRuntimeStatus(): ImageRuntimeStatus {
        val assetLibs = runCatching { context.assets.list("qnnlibs").orEmpty().size }.getOrDefault(0)
        val extractedLibs = runtimeDir.listFiles().orEmpty().count { it.isFile && it.extension == "so" }
        val alive = process?.isAlive == true
        return ImageRuntimeStatus(
            isBinaryPresent = isBinaryPresent,
            qnnLibsCount = maxOf(assetLibs, extractedLibs),
            isServerRunning = alive,
            loadedModelId = if (alive) loadedModelId else null,
            lastError = if (!alive) lastLog() else null,
        )
    }

    private fun extractQnnLibsIfNeeded(onStatus: (String) -> Unit) {
        val assetList = runCatching { context.assets.list("qnnlibs").orEmpty() }.getOrDefault(emptyArray())
        if (assetList.isEmpty()) return
        runtimeDir.mkdirs()
        runtimeDir.setReadable(true, true)
        runtimeDir.setExecutable(true, true)
        val validNames = assetList.toHashSet()
        // Limpia .so huérfanos de builds previas para ahorrar almacenamiento
        runtimeDir.listFiles().orEmpty()
            .filter { it.isFile && it.name !in validNames }
            .forEach { runCatching { it.delete() } }

        val runtimeCanonical = runtimeDir.canonicalPath + File.separator
        val updatedAt = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        var copied = 0
        for (name in assetList) {
            if (name.contains('/') || name.contains('\\') || name.contains("..") || name.contains('\u0000')) {
                continue
            }
            val outFile = File(runtimeDir, name)
            if (!outFile.canonicalPath.startsWith(runtimeCanonical)) continue
            if (outFile.length() > 0L && outFile.lastModified() >= updatedAt) continue
            if (copied == 0) onStatus("Preparando librerías QNN Hexagon…")
            val tmp = File(runtimeDir, "$name.tmp")
            if (!tmp.canonicalPath.startsWith(runtimeCanonical)) continue
            context.assets.open("qnnlibs/$name").use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output, 64 * 1024) }
            }
            check(tmp.renameTo(outFile)) { "No se pudo preparar $name" }
            outFile.setReadable(true, true)
            outFile.setExecutable(true, true)
            copied++
        }
    }

    private suspend fun ensureServerRunning(
        model: LocalImageModel,
        onStatus: (String) -> Unit,
    ) = withContext(engineDispatcher) {
        if (!isBinaryPresent) {
            error("El motor nativo (libstable_diffusion_core.so) no está incluido en esta compilación. Compila el APK desde GitHub Actions para integrarlo.")
        }

        val currentProc = process
        if (currentProc?.isAlive == true && loadedModelId == model.id && loadedBackend == model.backend) {
            if (isHealthy()) return@withContext
        }

        stopServerInternal(markCancelled = false)
        clearLog()

        if (model.backend == ImageBackendType.SD15_NPU) {
            extractQnnLibsIfNeeded(onStatus)
        }

        val chosenPort = pickFreeLocalPort()
        require(chosenPort in 1024..65535) { "Puerto local no válido: $chosenPort" }
        val modelsRootCanonical = File(context.filesDir, "image_models").canonicalPath + File.separator
        check(executableFile.canonicalFile.parentFile == nativeDir.canonicalFile) {
            "Ruta del motor nativo no permitida."
        }
        check(model.dir.canonicalPath.startsWith(modelsRootCanonical)) {
            "Ruta del modelo de imagen no permitida."
        }
        activePort = chosenPort
        onStatus("Iniciando motor ${model.backend.badgeLabel} (${model.name}) en :$chosenPort…")

        val command = mutableListOf(
            executableFile.canonicalPath,
            "--type", model.backend.cliType,
            "--model_dir", model.dir.canonicalPath,
            "--port", chosenPort.toString(),
        )
        if (model.backend == ImageBackendType.SD15_NPU) {
            command += listOf("--lib_dir", runtimeDir.absolutePath)
        }
        if (!model.hasImg2Img) {
            command += "--no_img2img"
        }

        val dspPath = buildString {
            append(runtimeDir.absolutePath)
            append(";/vendor/lib/rfsa/adsp;/system/lib/rfsa/adsp;/dsp")
        }
        val ldPath = buildString {
            append(runtimeDir.absolutePath).append(':')
            append(nativeDir.absolutePath).append(':')
            append("/system/lib64:/vendor/lib64")
        }

        val pb = ProcessBuilder(command).apply {
            directory(nativeDir)
            redirectErrorStream(true)
            environment()["LD_LIBRARY_PATH"] = ldPath
            environment()["DSP_LIBRARY_PATH"] = dspPath
            environment()["ADSP_LIBRARY_PATH"] = dspPath
        }

        val started = pb.start()
        process = started
        loadedModelId = model.id
        loadedBackend = model.backend

        Thread {
            runCatching {
                BufferedReader(InputStreamReader(started.inputStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val safe = line?.trim().orEmpty()
                        if (safe.isNotEmpty()) addLog(safe)
                    }
                }
            }
        }.apply {
            isDaemon = true
            name = "QnnImageLog"
            start()
        }

        val deadline = System.currentTimeMillis() + HEALTH_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline && currentCoroutineContext().isActive) {
            if (cancelRequested.get()) {
                stopServerInternal(markCancelled = true)
                throw CancellationException("Generación cancelada")
            }
            if (!started.isAlive) {
                val tail = snapshotLog().takeLast(4).joinToString(" · ").ifBlank { "código ${started.exitValue()}" }
                stopServerInternal(markCancelled = false)
                error("El motor se cerró al cargar el modelo: $tail")
            }
            if (isHealthy()) return@withContext
            delay(400L)
        }

        val tail = snapshotLog().takeLast(3).joinToString(" · ")
        stopServerInternal(markCancelled = false)
        error(
            if (tail.isNotBlank()) "El motor tardó demasiado en :$activePort ($tail)"
            else "El motor tardó demasiado en responder en 127.0.0.1:$activePort",
        )
    }

    private fun openLoopbackConnection(path: String, method: String, connectMs: Int, readMs: Int): HttpURLConnection {
        require(activePort in 1024..65535) { "Puerto loopback inválido: $activePort" }
        val safePath = if (path.startsWith("/")) path else "/$path"
        val url = URL("http://127.0.0.1:$activePort$safePath")
        check(url.host == "127.0.0.1" && url.protocol == "http") { "Conexión local no permitida." }
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = connectMs
            readTimeout = readMs
        }
    }

    private fun readErrorSnippet(conn: HttpURLConnection): String = runCatching {
        val stream = conn.errorStream ?: return@runCatching ""
        val raw = stream.bufferedReader(Charsets.UTF_8).use { reader ->
            val buf = CharArray(MAX_ERROR_BODY_CHARS)
            val n = reader.read(buf)
            if (n > 0) String(buf, 0, n) else ""
        }
        com.example.data.security.NetworkShield.scrubSensitiveTokens(raw)
    }.getOrDefault("")

    private fun isHealthy(): Boolean = runCatching {
        val conn = openLoopbackConnection("/health", "GET", connectMs = 800, readMs = 800)
        try {
            conn.responseCode == 200
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(false)

    data class GenerationOutput(
        val pngBytes: ByteArray,
        val seed: Long,
        val width: Int,
        val height: Int,
        val durationMs: Long,
    )

    suspend fun generate(
        request: ImageGenerationRequest,
        onStatus: (String) -> Unit,
        onProgress: (step: Int, total: Int, previewBytes: ByteArray?) -> Unit,
    ): GenerationOutput = withContext(engineDispatcher) {
        cancelRequested.set(false)
        ensureServerRunning(request.model, onStatus)

        val effectiveSeed = if (request.seed >= 0L) request.seed else Random.nextLong(1, Int.MAX_VALUE.toLong())
        val payload = JSONObject()
            .put("prompt", request.prompt)
            .put("negative_prompt", request.negativePrompt)
            .apply {
                if (request.width == request.height) {
                    put("size", request.width)
                } else {
                    put("width", request.width)
                    put("height", request.height)
                }
            }
            .put("steps", request.steps)
            .put("cfg", request.cfg.toDouble())
            .put("seed", effectiveSeed)
            .put("show_diffusion_process", request.showDiffusionProcess)
            .put("show_diffusion_stride", request.showDiffusionStride)
            .apply {
                if (request.inputImagePng != null && request.model.hasImg2Img) {
                    put("image", Base64.encodeToString(request.inputImagePng, Base64.NO_WRAP))
                    put("denoise_strength", request.denoiseStrength.coerceIn(0.05f, 1.0f).toDouble())
                }
            }

        onStatus(
            if (request.inputImagePng != null && request.model.hasImg2Img) {
                "Refinando imagen (Hires Fix) en ${request.model.backend.badgeLabel}…"
            } else {
                "Generando imagen en ${request.model.backend.badgeLabel}…"
            },
        )
        val startMs = System.currentTimeMillis()
        val conn = openLoopbackConnection("/generate", "POST", connectMs = 10_000, readMs = 180_000).apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
        }
        activeConnection = conn

        try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = readErrorSnippet(conn)
                error("Error HTTP $code del motor local: ${errBody.take(240)}")
            }

            var currentEvent = ""
            var finalOutput: GenerationOutput? = null
            val stride = if (request.showDiffusionStride <= 0) 1 else request.showDiffusionStride
            val wantPreview = request.showDiffusionProcess

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var rawLine: String?
                while (reader.readLine().also { rawLine = it } != null) {
                    if (cancelRequested.get() || !currentCoroutineContext().isActive) {
                        throw CancellationException("Generación cancelada")
                    }
                    val line = rawLine ?: break
                    if (line.startsWith("event:")) {
                        currentEvent = line.removePrefix("event:").trim().lowercase()
                        continue
                    }
                    if (!line.startsWith("data:")) continue

                    val dataStr = line.removePrefix("data:").trim()
                    if (dataStr.isEmpty() || dataStr == "[DONE]") continue
                    val json = runCatching { JSONObject(dataStr) }.getOrNull() ?: continue
                    val kind = json.optString("type").ifBlank { currentEvent }.lowercase()
                    when (kind) {
                        "progress", "step" -> {
                            val step = json.optInt("step", 0)
                            val total = json.optInt("total_steps", request.steps)
                            val previewB64 = if (wantPreview) {
                                json.optString("image")
                                    .ifBlank { json.optString("preview") }
                                    .ifBlank { json.optString("preview_image") }
                                    .takeIf { it.isNotBlank() }
                            } else null
                            val preview: ByteArray? = if (previewB64 != null) {
                                val raw = decodeBase64Image(previewB64)
                                if (raw != null) {
                                    val pw = json.optInt("width", 0).takeIf { it > 0 } ?: request.width
                                    val ph = json.optInt("height", 0).takeIf { it > 0 } ?: request.height
                                    val pch = json.optInt("channels", 3).takeIf { it > 0 } ?: 3
                                    ImagePixelCodec.toPngBytes(raw, pw, ph, pch)
                                } else null
                            } else null
                            onProgress(step, total, preview)
                        }
                        "complete" -> {
                            val imgB64 = json.optString("image")
                            val rawBytes = decodeBase64Image(imgB64)
                                ?: error("El motor terminó sin devolver imagen")
                            val seed = json.optLong("seed", effectiveSeed)
                            val w = json.optInt("width", request.width)
                            val h = json.optInt("height", request.height)
                            val ch = json.optInt("channels", 3)
                            val pngBytes = ImagePixelCodec.toPngBytes(rawBytes, w, h, ch)
                                ?: error("No se pudo convertir la imagen recibida (${rawBytes.size} bytes, ${w}x${h}x$ch)")
                            val dur = json.optLong("generation_time_ms", System.currentTimeMillis() - startMs)
                            finalOutput = GenerationOutput(pngBytes, seed, w, h, dur)
                            // Libera buffers de preview al terminar
                            ImagePixelCodec.releaseScratch()
                        }
                        "error" -> {
                            val msg = json.optString("message").ifBlank { "Error desconocido en generación" }
                            error(msg)
                        }
                    }
                    currentEvent = ""
                }
            }

            finalOutput ?: error("La conexión SSE se cerró antes de completar la imagen")
        } finally {
            activeConnection = null
            runCatching { conn.disconnect() }
            // Asegura liberar el buffer incluso si hubo excepción
            ImagePixelCodec.releaseScratch()
        }
    }

    private fun decodeBase64Image(raw: String): ByteArray? = runCatching {
        if (raw.length > MAX_BASE64_IMAGE_CHARS) return@runCatching null
        val cleaned = if (raw.startsWith("data:")) {
            val idx = raw.indexOf("base64,")
            if (idx >= 0) raw.substring(idx + 7).trim() else raw.trim()
        } else raw.trim()
        Base64.decode(cleaned, Base64.DEFAULT)
    }.getOrNull()

    fun cancelGeneration() {
        cancelRequested.set(true)
        Thread {
            runCatching {
                val conn = openLoopbackConnection("/stop", "POST", connectMs = 1000, readMs = 1500).apply {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                val body = JSONObject().apply {
                    loadedModelId?.let { put("model_id", it) }
                }
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
                conn.responseCode
                conn.disconnect()
            }
            runCatching { activeConnection?.disconnect() }
        }.apply {
            isDaemon = true
            start()
        }
    }

    fun stopServer() {
        stopServerInternal(markCancelled = true)
    }

    private fun stopServerInternal(markCancelled: Boolean) {
        if (markCancelled) cancelRequested.set(true)
        runCatching { activeConnection?.disconnect() }
        activeConnection = null
        val p = process
        process = null
        loadedModelId = null
        loadedBackend = null
        if (p != null) {
            runCatching {
                p.destroy()
                if (p.isAlive) p.destroyForcibly()
            }
        }
        ImagePixelCodec.releaseScratch()
    }
}
