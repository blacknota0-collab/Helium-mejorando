package com.example.data.image

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock

/**
 * Real device thermal monitor using Android PowerManager.currentThermalStatus +
 * live OnThermalStatusChangedListener (API 29+), predictive getThermalHeadroom (API 30+),
 * and BatteryManager.EXTRA_TEMPERATURE.
 *
 * OPTIMIZADO:
 * - IntentFilter reutilizable (evita crear uno por cada snapshot).
 * - Format de temperatura sin String.format (usa concatenación).
 * - Caché breve para getThermalHeadroom(10) (Android limita la frecuencia de lectura).
 */
object ThermalGuard {

    const val BATTERY_PAUSE_TEMP_C = 41.0f
    const val HEADROOM_WARN = 0.75f
    const val HEADROOM_CRITICAL = 0.98f
    private const val HEADROOM_CACHE_MS = 10_000L

    private val BATTERY_FILTER = IntentFilter(Intent.ACTION_BATTERY_CHANGED)

    @Volatile
    private var lastHeadroom: Float? = null

    @Volatile
    private var lastHeadroomAtMs: Long = 0L

    fun readSnapshot(context: Context, pauseTempC: Float = BATTERY_PAUSE_TEMP_C): ThermalSnapshot {
        val threshold = pauseTempC.coerceIn(38.0f, 45.0f)
        val pm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { context.getSystemService(PowerManager::class.java) }.getOrNull()
        } else {
            null
        }
        val statusLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE }
                .getOrDefault(PowerManager.THERMAL_STATUS_NONE)
        } else {
            0
        }
        val headroom = readThermalHeadroom(pm)

        val sticky = runCatching { context.registerReceiver(null, BATTERY_FILTER) }.getOrNull()
        val batteryTempC = runCatching {
            val tenths = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
            if (tenths != Int.MIN_VALUE && tenths > 0) tenths / 10f else null
        }.getOrNull()
        val isCharging = runCatching {
            val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        }.getOrDefault(false)
        val batteryLevelPct = runCatching {
            val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else null
        }.getOrNull()

        val thermalHot = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            statusLevel >= PowerManager.THERMAL_STATUS_SEVERE
        } else {
            false
        }
        val headroomBucket = classifyHeadroom(headroom)
        val batteryHot = batteryTempC != null && batteryTempC >= threshold
        val shouldPause = thermalHot || batteryHot || headroomBucket >= 2

        val statusName = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && statusLevel >= PowerManager.THERMAL_STATUS_CRITICAL -> "Crítico"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && statusLevel >= PowerManager.THERMAL_STATUS_SEVERE -> "Alto (pausa recomendada)"
            headroomBucket >= 2 -> "Límite térmico próximo"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && statusLevel >= PowerManager.THERMAL_STATUS_MODERATE -> "Tibio"
            headroomBucket == 1 -> "Térmica elevada"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && statusLevel >= PowerManager.THERMAL_STATUS_LIGHT -> "Templado"
            else -> "Normal"
        }
        val headroomHint = if (headroom != null && headroom >= 0.70f) {
            " · Margen ${formatHeadroom(headroom)}"
        } else {
            ""
        }
        val chargingHint = if (isCharging && (thermalHot || headroomBucket >= 1 || (batteryTempC != null && batteryTempC >= threshold - 2f))) {
            " · Cargando"
        } else {
            ""
        }
        val label = if (batteryTempC != null) {
            "$statusName · ${formatBatteryTemp(batteryTempC)}$headroomHint$chargingHint"
        } else {
            "$statusName$headroomHint$chargingHint"
        }

        return ThermalSnapshot(
            statusLevel = statusLevel,
            batteryTempC = batteryTempC,
            shouldPause = shouldPause,
            label = label,
            isCharging = isCharging,
            batteryLevelPct = batteryLevelPct,
            thermalHeadroom = headroom,
        )
    }

    private fun readThermalHeadroom(pm: PowerManager?): Float? {
        if (pm == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val now = SystemClock.elapsedRealtime()
        if (now - lastHeadroomAtMs < HEADROOM_CACHE_MS && lastHeadroomAtMs > 0L) {
            return lastHeadroom
        }
        val reading = runCatching { pm.getThermalHeadroom(10) }.getOrNull()
        lastHeadroomAtMs = now
        return if (reading != null && reading.isFinite() && reading >= 0f) {
            lastHeadroom = reading
            reading
        } else {
            lastHeadroom
        }
    }

    /**
     * Classifies predictive thermal headroom (0.0 = cool, 1.0 = throttling threshold):
     * 0 = cool, 1 = warm/approaching limit, 2 = critical/near throttling.
     */
    fun classifyHeadroom(headroom: Float?): Int {
        if (headroom == null || !headroom.isFinite() || headroom < 0f) return 0
        return when {
            headroom >= HEADROOM_CRITICAL -> 2
            headroom >= HEADROOM_WARN -> 1
            else -> 0
        }
    }

    /** Formats thermal headroom ratio as a compact percentage (e.g. "82%"). */
    fun formatHeadroom(headroom: Float): String {
        val pct = (headroom * 100f).toInt().coerceIn(0, 200)
        return "$pct%"
    }

    /** Formats battery temperature cleanly with a single decimal (e.g. "38.5°C"). */
    fun formatBatteryTemp(tempC: Float): String {
        val tenths = kotlin.math.round(tempC * 10f).toInt()
        val whole = tenths / 10
        val frac = kotlin.math.abs(tenths % 10)
        val sign = if (tenths < 0 && whole == 0) "-" else ""
        return "$sign$whole.$frac°C"
    }

    /**
     * Returns thermal severity bucket:
     * 0 = normal/cool, 1 = warm/moderate, 2 = hot/severe (throttle or pause recommended).
     */
    fun thermalSeverity(
        statusLevel: Int,
        batteryTempC: Float?,
        pauseTempC: Float = BATTERY_PAUSE_TEMP_C,
    ): Int {
        val threshold = pauseTempC.coerceIn(38.0f, 45.0f)
        val severe = statusLevel >= PowerManager.THERMAL_STATUS_SEVERE ||
            (batteryTempC != null && batteryTempC >= threshold)
        if (severe) return 2
        val moderate = statusLevel >= PowerManager.THERMAL_STATUS_MODERATE ||
            (batteryTempC != null && batteryTempC >= threshold - 2.0f)
        return if (moderate) 1 else 0
    }

    /** Caps LLM context budget conservatively when device thermal status is elevated. */
    fun safeContextCap(requestedTokens: Int, statusLevel: Int): Int {
        val base = requestedTokens.coerceAtLeast(1024)
        return when {
            statusLevel >= PowerManager.THERMAL_STATUS_CRITICAL -> minOf(base, 1536)
            statusLevel >= PowerManager.THERMAL_STATUS_SEVERE -> minOf(base, 2048)
            statusLevel >= PowerManager.THERMAL_STATUS_MODERATE -> minOf(base, 3072)
            else -> base
        }
    }

    fun registerListener(
        context: Context,
        onChanged: (Int) -> Unit,
    ): () -> Unit {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return {}
        val pm = context.getSystemService(PowerManager::class.java) ?: return {}
        val listener = PowerManager.OnThermalStatusChangedListener { status -> onChanged(status) }
        runCatching { pm.addThermalStatusListener(context.mainExecutor, listener) }
        return { runCatching { pm.removeThermalStatusListener(listener) } }
    }
}