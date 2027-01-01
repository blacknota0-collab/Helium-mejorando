package com.example.data.ai

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.os.Build
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.example.data.image.ThermalGuard
import com.example.data.util.RuntimeDiagnostics
import com.example.data.model.Agent
import com.example.data.model.ChatMessage
import com.example.data.model.ModelMode
import com.example.data.model.ModelSlot
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

data class DeviceMemoryInfo(
    val availableMb: Long,
    val totalMb: Long,
    val appUsedMb: Long,
    val fastModelSizeMb: Long,
    val proModelSizeMb: Long,
    val isFastModelPresent: Boolean,
    val isProModelPresent: Boolean,
    val loadedSlot: ModelSlot?,
    val backendLabel: String,
    val activeContextTokens: Int,
    val nativeHeapUsedMb: Long = 0L,
    val socLabel: String = "",
    val javaHeapUsedMb: Long = 0L,
    val javaHeapLimitMb: Long = 0L,
    val processStateLabel: String = "",
    val lastCpuTimeMs: Long = 0L,
) {
    val isModelPresent: Boolean get() = isFastModelPresent || isProModelPresent
    val isLoadedInRam: Boolean get() = loadedSlot != null
    val modelSizeMb: Long get() = fastModelSizeMb + proModelSizeMb
}

data class ModelRoutingDecision(
    val slot: ModelSlot,
    val reason: String,
    val fallbackApplied: Boolean = false,
)

/**
 * Pure heuristic router that balances output quality, vision/long-context needs,
 * RAM safety, battery saving, and model-switching hysteresis.
 */
object DualModelRouter {
    private val heavyKeywords = Regex(
        "(?i)\\b(c[oó]digo|kotlin|python|java|javascript|typescript|sql|bug|error|arquitectura|algoritmo|" +
            "compara|comparar|analiza|an[aá]lisis|profundiza|detallado|demostraci[oó]n|ensayo|programa|refactor|optimiza)\\b",
    )

    fun decide(
        requestedMode: ModelMode,
        prompt: String,
        hasImage: Boolean,
        hasHeavyRag: Boolean,
        isStudyMode: Boolean,
        isBackgroundTask: Boolean,
        isVoiceMode: Boolean,
        isLowBattery: Boolean,
        availableRamMb: Long,
        proMinFreeRamMb: Int,
        fastAvailable: Boolean,
        proAvailable: Boolean,
        currentlyLoaded: ModelSlot?,
        smartRoutingEnabled: Boolean,
        hasRecentImage: Boolean = false,
    ): ModelRoutingDecision {
        // Only one model present? Always use what exists.
        if (fastAvailable && !proAvailable) {
            return ModelRoutingDecision(ModelSlot.FAST, "Solo E2B instalado")
        }
        if (proAvailable && !fastAvailable) {
            return ModelRoutingDecision(ModelSlot.PRO, "Solo E4B instalado")
        }
        if (!fastAvailable && !proAvailable) {
            return ModelRoutingDecision(ModelSlot.FAST, "Sin modelo instalado")
        }

        // Vision always prefers PRO when available and RAM allows
        if (hasImage) {
            return if (availableRamMb >= proMinFreeRamMb * 0.7) {
                ModelRoutingDecision(ModelSlot.PRO, "Imagen adjunta (visión)")
            } else {
                ModelRoutingDecision(ModelSlot.FAST, "RAM justa para visión E4B", fallbackApplied = true)
            }
        }

        // Explicit manual overrides
        when (requestedMode) {
            ModelMode.FAST -> return ModelRoutingDecision(ModelSlot.FAST, "Fijado en E2B")
            ModelMode.PRO -> {
                return if (availableRamMb < proMinFreeRamMb * 0.55) {
                    ModelRoutingDecision(ModelSlot.FAST, "RAM crítica: fallback a E2B", fallbackApplied = true)
                } else {
                    ModelRoutingDecision(ModelSlot.PRO, "Fijado en E4B")
                }
            }
            ModelMode.AUTO -> Unit
        }

        if (!smartRoutingEnabled) {
            val target = currentlyLoaded ?: ModelSlot.FAST
            return ModelRoutingDecision(target, "Enrutamiento auto desactivado")
        }

        // RAM & battery guardrails first
        if (availableRamMb < proMinFreeRamMb) {
            return ModelRoutingDecision(ModelSlot.FAST, "Protegiendo RAM (${availableRamMb} MB libres)", fallbackApplied = hasRecentImage)
        }
        if (isLowBattery && !hasHeavyRag) {
            return ModelRoutingDecision(ModelSlot.FAST, "Ahorro por batería baja")
        }

        // Keep E4B for immediate follow-up questions after a photo
        if (hasRecentImage) {
            return ModelRoutingDecision(ModelSlot.PRO, "Seguimiento de imagen reciente")
        }

        // Lightweight / latency-sensitive tasks stay on E2B
        if (isBackgroundTask || isVoiceMode) {
            return ModelRoutingDecision(ModelSlot.FAST, if (isVoiceMode) "Voz baja latencia" else "Tarea rápida")
        }

        // Complex / long-context tasks promote to E4B
        val isComplexPrompt = prompt.length > 480 || heavyKeywords.containsMatchIn(prompt)
        if (hasHeavyRag || isStudyMode || isComplexPrompt) {
            val reason = when {
                hasHeavyRag -> "Documento / contexto largo"
                isStudyMode -> "Modo estudio"
                prompt.length > 480 -> "Consulta extensa"
                else -> "Razonamiento / código"
            }
            return ModelRoutingDecision(ModelSlot.PRO, reason)
        }

        // Hysteresis: keep PRO warm ONLY when there is generous headroom.
        // 600 MB (was 300) so low-RAM moments release E4B sooner and free ~1.5-2 GB.
        if (currentlyLoaded == ModelSlot.PRO && availableRamMb >= proMinFreeRamMb + 600) {
            return ModelRoutingDecision(ModelSlot.PRO, "Reutilizando E4B en RAM")
        }

        return ModelRoutingDecision(ModelSlot.FAST, "Respuesta rápida")
    }
}

/**
 * Thread-safe LiteRT-LM engine wrapper supporting two model slots (FAST E2B / PRO E4B)
 * while strictly keeping at most ONE model resident in RAM at any time.
 */
class LocalInferenceEngine(
    private val context: Context,
    private val fastModelFile: File,
    private val proModelFile: File,
    private val cacheDir: File,
) {
    private data class LoadedEngineResult(
        val engine: Engine,
        val label: String,
        val tokens: Int,
        val hasVision: Boolean,
    )

    private val mutex = Mutex()
    private var engine: Engine? = null
    private var loadedSlot: ModelSlot? = null
    private var activeConversation: Conversation? = null
    private var activeConversationKey: String? = null
    private var backendLabel: String = "Sin cargar"
    private var activeContextTokens: Int = 4096
    private var isVisionLoaded: Boolean = false

    @Volatile
    private var streamingHandle: Conversation? = null

    // Cached memory snapshot to avoid hammering Debug.getPss() every turn.
    @Volatile
    private var lastMemInfo: DeviceMemoryInfo? = null
    @Volatile
    private var lastMemInfoAt: Long = 0L

    fun fileFor(slot: ModelSlot): File = when (slot) {
        ModelSlot.FAST -> fastModelFile
        ModelSlot.PRO -> proModelFile
    }

    val isFastPresent: Boolean get() = fastModelFile.exists()
    val isProPresent: Boolean get() = proModelFile.exists()
    val isModelPresent: Boolean get() = isFastPresent || isProPresent
    val isLoaded: Boolean get() = engine != null
    val currentLoadedSlot: ModelSlot? get() = loadedSlot

    private fun safeContextBudget(requested: Int, availableMb: Long, slot: ModelSlot): Int {
        // Dynamically trim KV-cache size on tight RAM, low-RAM devices, and elevated thermal state.
        val isLowRam = com.example.data.util.RuntimeDiagnostics.isLowRamDevice(context)
        val ramBudget = when {
            isLowRam -> minOf(requested, 4096)
            availableMb < 1400 -> minOf(requested, 4096)
            availableMb < 2200 -> minOf(requested, 8192)
            slot == ModelSlot.FAST -> requested.coerceIn(2048, 8192)
            availableMb < 3500 -> requested.coerceIn(4096, 16384)
            else -> requested.coerceIn(4096, 32768)
        }
        val thermalStatus = runCatching { ThermalGuard.readSnapshot(context).statusLevel }.getOrDefault(0)
        return ThermalGuard.safeContextCap(ramBudget, thermalStatus)
    }

    /**
     * Decodes any local image, downsamples to maxDimension (768 is plenty for 2B-4B vision),
     * enforces software ARGB_8888, composites transparency onto white, and encodes baseline
     * JPEG. Recycles aggressively to keep peak RAM ~1 bitmap at a time.
     */
    private fun prepareInferenceImageBytes(imageFile: File, maxDimension: Int = 768): ByteArray {
        require(imageFile.exists() && imageFile.length() > 0L) {
            "La imagen adjunta no existe o está vacía."
        }
        val raw = decodeSampled(imageFile, maxDimension)
            ?: error("No se pudo decodificar la imagen para el modelo.")

        val target = if (max(raw.width, raw.height) > maxDimension) {
            val ratio = maxDimension.toFloat() / max(raw.width, raw.height)
            raw.scale(
                (raw.width * ratio).toInt().coerceAtLeast(1),
                (raw.height * ratio).toInt().coerceAtLeast(1),
                true,
            ).also { scaled -> if (scaled !== raw) raw.recycle() }
        } else {
            raw
        }

        // Explicitly ensure software ARGB_8888 (never HARDWARE or RGB_565)
        val argb = if (target.config != Bitmap.Config.ARGB_8888) {
            target.copy(Bitmap.Config.ARGB_8888, false)?.also {
                if (it !== target && !target.isRecycled) target.recycle()
            } ?: error("No se pudo convertir la imagen a ARGB_8888.")
        } else {
            target
        }

        // Flatten alpha onto white so transparent WebP/PNG diagrams never turn black in JPEG
        val flat = if (argb.hasAlpha()) {
            createBitmap(argb.width, argb.height, Bitmap.Config.ARGB_8888).also { out ->
                Canvas(out).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(argb, 0f, 0f, null)
                }
                if (!argb.isRecycled) argb.recycle()
            }
        } else {
            argb
        }

        return try {
            ByteArrayOutputStream(48 * 1024).use { out ->
                check(flat.compress(Bitmap.CompressFormat.JPEG, 88, out)) {
                    "No se pudo comprimir la imagen para LiteRT-LM."
                }
                out.toByteArray()
            }
        } finally {
            if (!flat.isRecycled) flat.recycle()
        }
    }

    private fun decodeSampled(file: File, maxDimension: Int): Bitmap? {
        // Primary: native Android ImageDecoder (API 29+) performs single-pass decoding
        // and natively handles JPEG, PNG, WebP, HEIF, and AVIF efficiently on Snapdragon 8 Gen 3.
        val nativeDecoded = runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val maxRaw = max(info.size.width, info.size.height)
                if (maxRaw > maxDimension) {
                    val scale = maxDimension.toFloat() / maxRaw
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_DEFAULT
                decoder.isMutableRequired = false
            }
        }.getOrNull()
        if (nativeDecoded != null) return nativeDecoded

        // Legacy fallback if ImageDecoder rejects a malformed container
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sampleSize = 1
        val maxSide = max(bounds.outWidth, bounds.outHeight)
        if (maxSide > 0) {
            while (maxSide / (sampleSize * 2) >= maxDimension) sampleSize *= 2
        }
        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = false
            },
        )
    }

    suspend fun ensureLoaded(
        slot: ModelSlot,
        requestedMaxTokens: Int,
        enableVision: Boolean,
        onStatus: (String) -> Unit,
    ): ModelSlot = mutex.withLock {
        val targetFile = fileFor(slot)
        val memInfo = getDeviceMemoryInfo()
        val effectiveTokens = safeContextBudget(requestedMaxTokens, memInfo.availableMb, slot)

        // Reuse engine ONLY when slot + context + vision capability all match.
        // (Previously `coerceAtMost(4096)` could wrongly reuse an engine with too little context.)
        if (engine != null &&
            loadedSlot == slot &&
            activeContextTokens >= effectiveTokens &&
            (!enableVision || isVisionLoaded)
        ) {
            return@withLock slot
        }

        // Release previous model completely and let Android reclaim RAM/VRAM before opening the next
        if (engine != null) {
            onStatus("Liberando ${loadedSlot?.shortLabel ?: "modelo"}…")
            releaseLocked()
            withContext(Dispatchers.IO) {
                System.gc()
                delay(450L)
            }
        }

        check(targetFile.exists()) { "Primero elige un modelo .litertlm (${slot.label})" }
        onStatus("Cargando ${slot.shortLabel} (${effectiveTokens / 1024}k)…")

        val attemptTokens = effectiveTokens
        val fallbackTokens = (attemptTokens / 2).coerceAtLeast(2048)

        val result = withContext(Dispatchers.IO) {
            fun tryInit(
                backend: Backend,
                vision: Backend?,
                tokens: Int,
                label: String,
            ): LoadedEngineResult {
                val cfg = EngineConfig(
                    modelPath = targetFile.path,
                    backend = backend,
                    visionBackend = vision,
                    maxNumTokens = tokens,
                    cacheDir = cacheDir.path,
                )
                val instance = Engine(cfg)
                try {
                    instance.initialize()
                } catch (t: Throwable) {
                    runCatching { instance.close() }
                    throw t
                }
                return LoadedEngineResult(instance, label, tokens, hasVision = vision != null)
            }

            // Order matters: on tight RAM try CPU first so we don't spike GPU memory and OOM.
            val candidates = buildList {
                if (enableVision) {
                    if (memInfo.availableMb < 2500) {
                        add(Triple(Backend.CPU(), Backend.CPU(), fallbackTokens) to "CPU + Visión")
                        add(Triple(Backend.CPU(), Backend.CPU(), attemptTokens) to "CPU + Visión")
                        add(Triple(Backend.GPU(), Backend.GPU(), attemptTokens) to "GPU + Visión")
                    } else {
                        add(Triple(Backend.GPU(), Backend.GPU(), attemptTokens) to "GPU + Visión")
                        add(Triple(Backend.GPU(), Backend.CPU(), attemptTokens) to "GPU + Visión CPU")
                        add(Triple(Backend.CPU(), Backend.CPU(), fallbackTokens) to "CPU + Visión")
                    }
                } else {
                    add(Triple(Backend.GPU(), null, attemptTokens) to "GPU")
                    add(Triple(Backend.GPU(), null, fallbackTokens) to "GPU (${fallbackTokens / 1024}k)")
                    add(Triple(Backend.CPU(), null, fallbackTokens) to "CPU (${fallbackTokens / 1024}k)")
                }
            }

            var lastErr: Throwable? = null
            var loaded: LoadedEngineResult? = null
            for ((cfgTuple, label) in candidates) {
                try {
                    loaded = tryInit(cfgTuple.first, cfgTuple.second, cfgTuple.third, label)
                    break
                } catch (t: Throwable) {
                    lastErr = t
                    System.gc()
                }
            }
            loaded ?: throw (lastErr ?: IllegalStateException("No se pudo inicializar el modelo ${slot.shortLabel}"))
        }

        engine = result.engine
        loadedSlot = slot
        backendLabel = result.label
        activeContextTokens = result.tokens
        isVisionLoaded = result.hasVision
        onStatus("en línea · ${slot.shortLabel} · $backendLabel")
        slot
    }

    private fun buildConfig(
        agent: Agent?,
        history: List<Message> = emptyList(),
        temperatureOverride: Double? = null,
        topKOverride: Int? = null,
        topPOverride: Double? = null,
        systemInstructionOverride: String? = null,
    ): ConversationConfig {
        val sysText = systemInstructionOverride ?: agent?.instructions
        val temp = (temperatureOverride ?: agent?.temperature)?.coerceIn(0.0, 1.5)
        val sampler = if (temp != null) {
            SamplerConfig(
                topK = (topKOverride ?: if (temp <= 0.2) 10 else 64).coerceIn(1, 100),
                topP = (topPOverride ?: 0.95).coerceIn(0.1, 1.0),
                temperature = temp,
            )
        } else null
        return if (sysText != null || sampler != null) {
            ConversationConfig(
                systemInstruction = sysText?.let { Contents.of(it) },
                initialMessages = history,
                samplerConfig = sampler,
            )
        } else {
            ConversationConfig(initialMessages = history)
        }
    }

    suspend fun runSingleTurn(
        slot: ModelSlot,
        maxTokens: Int,
        prompt: String,
        systemInstruction: String? = null,
        temperature: Double = 0.5,
        topK: Int = 40,
        topP: Double = 0.95,
        imageFile: File? = null,
        onChunk: (String) -> Unit,
        onStatus: (String) -> Unit = {},
    ): String {
        val hasImage = imageFile != null && imageFile.exists()
        ensureLoaded(slot, maxTokens, enableVision = hasImage, onStatus = onStatus)
        val eng = engine ?: error("Motor no inicializado")
        resetConversation()
        val sampler = SamplerConfig(
            topK = topK.coerceIn(1, 100),
            topP = topP.coerceIn(0.1, 1.0),
            temperature = temperature.coerceIn(0.0, 1.5),
        )
        val config = if (systemInstruction != null) {
            ConversationConfig(
                systemInstruction = Contents.of(systemInstruction),
                samplerConfig = sampler,
            )
        } else {
            ConversationConfig(samplerConfig = sampler)
        }
        val imageBytes = if (hasImage) {
            withContext(Dispatchers.IO) { prepareInferenceImageBytes(imageFile) }
        } else null
        val conv = withContext(Dispatchers.IO) { eng.createConversation(config) }
        streamingHandle = conv
        val sb = StringBuilder(256)
        var lastEmitMs = 0L
        return try {
            conv.use { c ->
                val flow = if (imageBytes == null) {
                    c.sendMessageStream(prompt)
                } else {
                    // Always place image content strictly BEFORE text prompt
                    c.sendMessageStream(
                        Contents.of(
                            Content.ImageBytes(imageBytes),
                            Content.Text(prompt),
                        ),
                    )
                }
                flow.collect { token ->
                    sb.append(token.toString())
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastEmitMs >= 90L) {
                        lastEmitMs = now
                        onChunk(sb.toString())
                    }
                }
            }
            val finalOutput = sb.toString().trim()
            onChunk(finalOutput)
            finalOutput
        } finally {
            streamingHandle = null
        }
    }

    suspend fun streamChatTurn(
        slot: ModelSlot,
        maxTokens: Int,
        conversationKey: String,
        agent: Agent?,
        recentHistory: List<ChatMessage>,
        summary: String,
        prompt: String,
        imageFile: File? = null,
        forceFreshConversation: Boolean = false,
        temperatureOverride: Double? = null,
        topKOverride: Int? = null,
        topPOverride: Double? = null,
        systemInstructionOverride: String? = null,
        onChunk: (String) -> Unit,
        onStatus: (String) -> Unit,
    ): Pair<String, Long> {
        val hasImage = imageFile != null && imageFile.exists()
        ensureLoaded(slot, maxTokens, enableVision = hasImage, onStatus = onStatus)
        val eng = engine ?: error("Motor no inicializado")

        val conv = if (!forceFreshConversation && activeConversation != null && activeConversationKey == conversationKey) {
            activeConversation!!
        } else {
            resetConversation()
            val initial = buildList {
                if (summary.isNotBlank()) {
                    add(Message.user("Resumen de lo que hablamos antes: $summary"))
                    add(Message.model("Entendido."))
                }
                // Cap history to last 8 turns to bound KV-cache and system instruction size
                recentHistory.takeLast(8).forEach { msg ->
                    val trimmed = msg.text.takeLast(1500)
                    add(if (msg.isUser) Message.user(trimmed) else Message.model(trimmed))
                }
            }
            withContext(Dispatchers.IO) {
                eng.createConversation(
                    buildConfig(
                        agent = agent,
                        history = initial,
                        temperatureOverride = temperatureOverride,
                        topKOverride = topKOverride,
                        topPOverride = topPOverride,
                        systemInstructionOverride = systemInstructionOverride,
                    ),
                )
            }.also {
                activeConversation = it
                activeConversationKey = conversationKey
            }
        }

        val imageBytes = if (hasImage) {
            withContext(Dispatchers.IO) { prepareInferenceImageBytes(imageFile) }
        } else null
        streamingHandle = conv
        val sb = StringBuilder(512)
        val started = SystemClock.elapsedRealtime()
        val cpuStartedMs = Process.getElapsedCpuTime()
        var firstTokenMs = 0L
        var lastEmitMs = 0L
        return try {
            val flow = if (imageBytes == null) {
                conv.sendMessageStream(prompt)
            } else {
                // Always place image content strictly BEFORE text prompt
                conv.sendMessageStream(
                    Contents.of(
                        Content.ImageBytes(imageBytes),
                        Content.Text(prompt),
                    ),
                )
            }
            flow.collect { token ->
                if (firstTokenMs == 0L) {
                    firstTokenMs = SystemClock.elapsedRealtime() - started
                    lastTtftMs = firstTokenMs
                }
                sb.append(token.toString())
                val now = SystemClock.elapsedRealtime()
                // Throttle UI emissions to ~11 Hz to cut Compose Markdown re-parses & GC churn
                if (now - lastEmitMs >= 90L) {
                    lastEmitMs = now
                    onChunk(sb.toString())
                }
            }
            val finalOutput = sb.toString().trim()
            onChunk(finalOutput)
            val duration = SystemClock.elapsedRealtime() - started
            lastCpuTimeMs = (Process.getElapsedCpuTime() - cpuStartedMs).coerceAtLeast(0L)
            val approxTokens = (finalOutput.length / 4f).coerceAtLeast(0f)
            lastTokensPerSec = if (duration > 150L) approxTokens / (duration / 1000f) else 0f
            finalOutput to duration
        } finally {
            streamingHandle = null
        }
    }

    @Volatile
    var lastTtftMs: Long = 0L
        private set

    @Volatile
    var lastTokensPerSec: Float = 0f
        private set

    @Volatile
    var lastCpuTimeMs: Long = 0L
        private set

    fun cancelActive() {
        runCatching { streamingHandle?.cancelProcess() }
    }

    /**
     * Closes any active conversation exactly once. Avoids double-close when
     * streamingHandle === activeConversation (which could crash native LiteRT-LM).
     */
    fun resetConversation() {
        val toClose = linkedSetOf<Conversation>()
        activeConversation?.let { toClose += it }
        streamingHandle?.let { toClose += it }
        streamingHandle = null
        activeConversation = null
        activeConversationKey = null
        toClose.forEach { runCatching { it.close() } }
    }

    private fun releaseLocked() {
        cancelActive()
        resetConversation()
        runCatching { engine?.close() }
        engine = null
        loadedSlot = null
        isVisionLoaded = false
        backendLabel = "Sin cargar"
    }

    fun releaseMemory() {
        releaseLocked()
        System.gc()
    }

    /**
     * Closes the active session and model engine under lock, triggers GC, and pauses briefly
     * so Android's allocator and GPU driver reclaim native memory before opening the next model.
     */
    suspend fun releaseMemoryAndSettle(pauseMs: Long = 500L) = mutex.withLock {
        releaseLocked()
        withContext(Dispatchers.IO) {
            System.gc()
            delay(pauseMs)
        }
    }

    /**
     * Returns a cached DeviceMemoryInfo snapshot. Debug.getPss() is expensive
     * (reads /proc/self/smaps) so it's only invoked when a debugger is attached
     * and at most once per 1.5 s.
     */
    fun getDeviceMemoryInfo(forceRefresh: Boolean = false): DeviceMemoryInfo {
        val now = SystemClock.elapsedRealtime()
        if (!forceRefresh && now - lastMemInfoAt < 1500L) {
            lastMemInfo?.let { return it }
        }
        val am = context.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val nativeHeapMb = Debug.getNativeHeapAllocatedSize() / 1_048_576L
        val (javaUsedMb, javaLimitMb) = RuntimeDiagnostics.getJavaHeapUsedAndLimitMb(context)
        val processState = RuntimeDiagnostics.getMyMemoryImportanceLabel()
        val socLabel = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            listOf(android.os.Build.SOC_MANUFACTURER, android.os.Build.SOC_MODEL)
                .filter { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
                .joinToString(" ")
        } else {
            ""
        }
        val info = DeviceMemoryInfo(
            availableMb = memInfo.availMem / 1_048_576L,
            totalMb = memInfo.totalMem / 1_048_576L,
            appUsedMb = if (Debug.isDebuggerConnected()) Debug.getPss() / 1024L else 0L,
            fastModelSizeMb = if (fastModelFile.exists()) fastModelFile.length() / 1_048_576L else 0L,
            proModelSizeMb = if (proModelFile.exists()) proModelFile.length() / 1_048_576L else 0L,
            isFastModelPresent = fastModelFile.exists(),
            isProModelPresent = proModelFile.exists(),
            loadedSlot = loadedSlot,
            backendLabel = backendLabel,
            activeContextTokens = activeContextTokens,
            nativeHeapUsedMb = nativeHeapMb,
            socLabel = socLabel,
            javaHeapUsedMb = javaUsedMb,
            javaHeapLimitMb = javaLimitMb,
            processStateLabel = processState,
            lastCpuTimeMs = lastCpuTimeMs,
        )
        lastMemInfo = info
        lastMemInfoAt = now
        return info
    }
}
