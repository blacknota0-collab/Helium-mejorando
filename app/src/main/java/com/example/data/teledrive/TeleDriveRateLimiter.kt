package com.example.data.teledrive

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
import kotlin.random.Random

/** Operation buckets with independent conservative budgets to prevent Telegram FLOOD_WAIT bans. */
enum class TeleDriveBucket(
    val label: String,
    val minSpacingMs: Long,
    val maxPerMinute: Int,
    val maxConcurrent: Int,
) {
    SEARCH_PAGE("Búsqueda en carpetas", minSpacingMs = 650L, maxPerMinute = 20, maxConcurrent = 1),
    CHAT_LIST("Lista de canales", minSpacingMs = 1_000L, maxPerMinute = 10, maxConcurrent = 1),
    UPLOAD_SEND("Subidas", minSpacingMs = 1_500L, maxPerMinute = 12, maxConcurrent = 1),
    DOWNLOAD_CHUNK("Descargas", minSpacingMs = 250L, maxPerMinute = 40, maxConcurrent = 2),
    STREAM_SEEK("Streaming video", minSpacingMs = 350L, maxPerMinute = 30, maxConcurrent = 2),
    AUTH("Inicio de sesión", minSpacingMs = 2_000L, maxPerMinute = 4, maxConcurrent = 1),
    CREATE_CHANNEL("Crear canales", minSpacingMs = 6_000L, maxPerMinute = 4, maxConcurrent = 1),
}

data class RateLimitDecision(
    val allowed: Boolean,
    val waitMs: Long = 0L,
    val reason: String = "",
)

data class TeleDriveRateMetrics(
    val allowedRequests: Int,
    val throttledRequests: Int,
    val floodWaitHits: Int,
    val globalPauseRemainingSec: Long,
    val pausedBuckets: Map<TeleDriveBucket, Long>,
)

/**
 * Anti-ban / anti-FLOOD_WAIT traffic governor for TeleDrive.
 *
 * Safeguards:
 * - Independent per-bucket minimum spacing AND sliding 60-second window caps.
 * - Automatic `FLOOD_WAIT_X` circuit breaker that pauses the affected bucket for
 *   `ceil(X * 1.25) + jitter(2..8s)` instead of hammering retries.
 * - Global soft pause if Telegram issues 3+ FLOOD_WAIT responses within 10 minutes.
 */
class TeleDriveRateLimiter(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val jitterMsProvider: () -> Long = { Random.nextLong(2_000L, 8_001L) },
) {
    private val lastRequestMs = ConcurrentHashMap<TeleDriveBucket, Long>()
    private val bucketBlockedUntilMs = ConcurrentHashMap<TeleDriveBucket, Long>()
    private val bucketWindows = ConcurrentHashMap<TeleDriveBucket, ArrayDeque<Long>>()
    private val floodHistoryMs = ArrayDeque<Long>()
    private val globalBlockedUntilMs = AtomicLong(0L)

    private val allowedCounter = AtomicInteger(0)
    private val throttledCounter = AtomicInteger(0)
    private val floodHitsCounter = AtomicInteger(0)

    /** Checks whether a request in [bucket] can execute now and consumes a slot if allowed. */
    @Synchronized
    fun tryAcquire(bucket: TeleDriveBucket): RateLimitDecision {
        val now = clockMs()

        val globalUntil = globalBlockedUntilMs.get()
        if (now < globalUntil) {
            throttledCounter.incrementAndGet()
            return RateLimitDecision(
                allowed = false,
                waitMs = globalUntil - now,
                reason = "Pausa global preventiva activa para proteger tu cuenta de Telegram.",
            )
        }

        val bucketUntil = bucketBlockedUntilMs[bucket] ?: 0L
        if (now < bucketUntil) {
            throttledCounter.incrementAndGet()
            return RateLimitDecision(
                allowed = false,
                waitMs = bucketUntil - now,
                reason = "Enfriamiento activo en ${bucket.label} tras límite temporal de Telegram.",
            )
        }

        val last = lastRequestMs[bucket] ?: 0L
        val spacingRemaining = bucket.minSpacingMs - (now - last)
        if (last > 0L && spacingRemaining > 0L) {
            throttledCounter.incrementAndGet()
            return RateLimitDecision(
                allowed = false,
                waitMs = spacingRemaining,
                reason = "Espaciado preventivo en ${bucket.label}.",
            )
        }

        val window = bucketWindows.getOrPut(bucket) { ArrayDeque() }
        val cutoff = now - WINDOW_MS
        while (window.isNotEmpty() && window.first() < cutoff) {
            window.removeFirst()
        }
        if (window.size >= bucket.maxPerMinute) {
            val wait = (window.first() + WINDOW_MS - now).coerceAtLeast(1_000L)
            throttledCounter.incrementAndGet()
            return RateLimitDecision(
                allowed = false,
                waitMs = wait,
                reason = "Tope por minuto alcanzado en ${bucket.label}.",
            )
        }

        window.addLast(now)
        lastRequestMs[bucket] = now
        allowedCounter.incrementAndGet()
        return RateLimitDecision(allowed = true)
    }

    /**
     * Records a Telegram `FLOOD_WAIT_X` response and pauses [bucket] for
     * `ceil(X * 1.25) + jitter(2..8s)`. Triggers a global soft pause after 3 hits in 10 minutes.
     */
    @Synchronized
    fun recordFloodWait(bucket: TeleDriveBucket, retryAfterSeconds: Long): Long {
        val now = clockMs()
        val safeSeconds = retryAfterSeconds.coerceIn(1L, MAX_FLOOD_PAUSE_SEC)
        val backoffMs = ceil(safeSeconds * 1_250.0).toLong() + jitterMsProvider().coerceIn(0L, 15_000L)
        val until = now + backoffMs
        bucketBlockedUntilMs[bucket] = maxOf(bucketBlockedUntilMs[bucket] ?: 0L, until)
        floodHitsCounter.incrementAndGet()

        val cutoff = now - GLOBAL_WINDOW_MS
        while (floodHistoryMs.isNotEmpty() && floodHistoryMs.first() < cutoff) {
            floodHistoryMs.removeFirst()
        }
        floodHistoryMs.addLast(now)
        if (floodHistoryMs.size >= GLOBAL_TRIP_THRESHOLD) {
            val globalPauseMs = maxOf(backoffMs, MIN_GLOBAL_PAUSE_MS)
            globalBlockedUntilMs.updateAndGet { prev -> maxOf(prev, now + globalPauseMs) }
        }
        return backoffMs
    }

    /** Returns live anti-ban telemetry for the TeleDrive UI. */
    @Synchronized
    fun snapshot(): TeleDriveRateMetrics {
        val now = clockMs()
        val globalSec = ((globalBlockedUntilMs.get() - now).coerceAtLeast(0L) + 999L) / 1000L
        val paused = buildMap {
            for (bucket in TeleDriveBucket.entries) {
                val remMs = (bucketBlockedUntilMs[bucket] ?: 0L) - now
                if (remMs > 0L) {
                    put(bucket, (remMs + 999L) / 1000L)
                }
            }
        }
        return TeleDriveRateMetrics(
            allowedRequests = allowedCounter.get(),
            throttledRequests = throttledCounter.get(),
            floodWaitHits = floodHitsCounter.get(),
            globalPauseRemainingSec = globalSec,
            pausedBuckets = paused,
        )
    }

    @Synchronized
    fun reset() {
        lastRequestMs.clear()
        bucketBlockedUntilMs.clear()
        bucketWindows.clear()
        floodHistoryMs.clear()
        globalBlockedUntilMs.set(0L)
    }

    companion object {
        private const val WINDOW_MS = 60_000L
        private const val GLOBAL_WINDOW_MS = 10 * 60_000L
        private const val GLOBAL_TRIP_THRESHOLD = 3
        private const val MIN_GLOBAL_PAUSE_MS = 60_000L
        private const val MAX_FLOOD_PAUSE_SEC = 86_400L

        /** Shared process-wide governor so every TeleDrive screen/service shares the same budgets. */
        val shared: TeleDriveRateLimiter by lazy { TeleDriveRateLimiter() }
    }
}
