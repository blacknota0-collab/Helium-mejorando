package com.example.data.image

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/**
 * Real device thermal monitor using Android PowerManager.currentThermalStatus +
 * live OnThermalStatusChangedListener (API 29+) and BatteryManager.EXTRA_TEMPERATURE.
 *
 * OPTIMIZADO:
 * - IntentFilter reutilizable (evita crear uno por cada snapshot).
 * - Format de temperatura sin String.format (usa concatenación).
 */
object ThermalGuard {

    const val BATTERY_PAUSE_TEMP_C = 41.0f

    private val BATTERY_FILTER = IntentFilter(Intent.ACTION_BATTERY_CHANGED)

    fun readSnapshot(context: Context, pauseTempC: Float = BATTERY_PAUSE_TEMP_C): ThermalSnapshot {
        val threshold = pauseTempC.coerceIn(38.0f, 45.0f)
        val statusLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val pm = context.getSystemService(PowerManager::class.java)
                pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
            }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)
        } else {
            0
        }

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
        val batteryHot = batteryTempC != null && batteryTempC >= threshold
        val shouldPause = thermalHot || batteryHot

        val statusName = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && statusLevel >= PowerManager.THERMAL_STATUS_CRITICAL -> "Crítico"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && statusLevel >= PowerManager.THERMAL_STATUS_SEVERE -> "Alto (pausa recomendada)"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && statusLevel >= PowerManager.THERMAL_STATUS_MODERATE -> "Tibio"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && statusLevel >= PowerManager.THERMAL_STATUS_LIGHT -> "Templado"
            else -> "Normal"
        }
        val chargingHint = if (isCharging && (thermalHot || (batteryTempC != null && batteryTempC >= threshold - 2f))) {
            " · Cargando"
        } else {
            ""
        }
        val label = if (batteryTempC != null) {
            "$statusName · ${formatBatteryTemp(batteryTempC)}$chargingHint"
        } else {
            "$statusName$chargingHint"
        }

        return ThermalSnapshot(
            statusLevel = statusLevel,
            batteryTempC = batteryTempC,
            shouldPause = shouldPause,
            label = label,
            isCharging = isCharging,
            batteryLevelPct = batteryLevelPct,
        )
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