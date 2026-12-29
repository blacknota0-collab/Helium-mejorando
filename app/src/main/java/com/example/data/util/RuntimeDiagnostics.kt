package com.example.data.util

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.StrictMode
import android.util.Log
import android.view.Choreographer
import com.example.BuildConfig

/**
 * Native Android runtime diagnostics:
 * - Debug-only StrictMode (log-only) to catch main-thread disk I/O, leaked streams, and Activity leaks.
 * - ApplicationExitInfo (Android 11+) to detect prior OOM / low-memory kills.
 * - Low-RAM device check helper.
 */
object RuntimeDiagnostics {

    private const val TAG = "ChatLocalDiag"
    private const val PREFS_NAME = "runtime_diagnostics"
    private const val KEY_LAST_EXIT_TS = "last_seen_exit_ts"

    data class ExitSummary(
        val reasonCode: Int,
        val reasonLabel: String,
        val isLowMemory: Boolean,
        val timestampMs: Long,
    )

    /** Enables non-fatal StrictMode checks in debug builds only. */
    fun enableDebugStrictMode() {
        if (!BuildConfig.DEBUG) return
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectActivityLeaks()
                .detectLeakedClosableObjects()
                .detectLeakedSqlLiteObjects()
                .penaltyLog()
                .build(),
        )
    }

    /** Returns true if Android flags this device as memory-constrained. */
    fun isLowRamDevice(context: Context): Boolean = runCatching {
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
    }.getOrDefault(false)

    /** Returns true when Android/One UI restricts this app from running background work (API 28+). */
    fun isBackgroundRestricted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true }
                .getOrDefault(false)
        } else {
            false
        }

    /**
     * Debug-only Choreographer frame monitor that logs dropped frames (> [thresholdMs])
     * without external profiling libraries. Returns a stop callback.
     */
    fun startFrameDropMonitor(thresholdMs: Long = 24L): () -> Unit {
        if (!BuildConfig.DEBUG) return {}
        val choreographer = runCatching { Choreographer.getInstance() }.getOrNull() ?: return {}
        var active = true
        var lastFrameNs = 0L
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!active) return
                if (lastFrameNs != 0L) {
                    val deltaMs = (frameTimeNanos - lastFrameNs) / 1_000_000L
                    if (deltaMs > thresholdMs) {
                        Log.d(TAG, "Frame drop: ${deltaMs}ms")
                    }
                }
                lastFrameNs = frameTimeNanos
                choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(callback)
        return {
            active = false
            choreographer.removeFrameCallback(callback)
        }
    }

    /**
     * Checks `ActivityManager.getHistoricalProcessExitReasons` (API 30+) and returns the most recent
     * noteworthy exit reason ONLY once per exit timestamp, so the UI can gently warn after an OOM kill.
     */
    fun consumeRecentLowMemoryExit(context: Context): ExitSummary? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            val am = context.getSystemService(ActivityManager::class.java) ?: return null
            val latest = am.getHistoricalProcessExitReasons(context.packageName, 0, 3)
                .firstOrNull() ?: return null
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val lastSeenTs = prefs.getLong(KEY_LAST_EXIT_TS, 0L)
            if (latest.timestamp <= lastSeenTs) return null
            prefs.edit().putLong(KEY_LAST_EXIT_TS, latest.timestamp).apply()

            val summary = formatExitInfo(latest)
            if (summary.isLowMemory) {
                Log.w(TAG, "Previous session killed for low memory: ${summary.reasonLabel}")
                summary
            } else {
                Log.i(TAG, "Previous exit: ${summary.reasonLabel}")
                null
            }
        }.getOrNull()
    }

    /** Maps an ApplicationExitInfo code into a readable Spanish label. */
    fun classifyExitReason(reason: Int): Pair<String, Boolean> = when (reason) {
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Memoria insuficiente (LMK/OOM)" to true
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Cierre nativo" to false
        ApplicationExitInfo.REASON_CRASH -> "Error de aplicación" to false
        ApplicationExitInfo.REASON_ANR -> "Aplicación sin respuesta (ANR)" to false
        ApplicationExitInfo.REASON_USER_REQUESTED -> "Cerrada por el usuario" to false
        else -> "Salida del sistema ($reason)" to false
    }

    /** Maps a RunningAppProcessInfo importance code into a concise Spanish label. */
    fun classifyImportance(importance: Int): String = when (importance) {
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "Primer plano"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "Servicio activo"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "Visible"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "Perceptible"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "Servicio"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED -> "En caché"
        else -> "Segundo plano ($importance)"
    }

    /** Reads the current process importance using ActivityManager.getMyMemoryState. */
    fun getMyMemoryImportanceLabel(): String = runCatching {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        classifyImportance(info.importance)
    }.getOrDefault("Desconocido")

    /** Returns (usedMb, limitMb) for the JVM heap using Runtime + ActivityManager memoryClass. */
    fun getJavaHeapUsedAndLimitMb(context: Context): Pair<Long, Long> {
        val rt = Runtime.getRuntime()
        val usedMb = ((rt.totalMemory() - rt.freeMemory()) / 1_048_576L).coerceAtLeast(0L)
        val limitMb = runCatching {
            val am = context.getSystemService(ActivityManager::class.java)
            (am?.largeMemoryClass ?: am?.memoryClass ?: (rt.maxMemory() / 1_048_576L).toInt()).toLong()
        }.getOrDefault(rt.maxMemory() / 1_048_576L)
        return usedMb to limitMb.coerceAtLeast(usedMb)
    }

    private fun formatExitInfo(info: ApplicationExitInfo): ExitSummary {
        val (label, isLowMem) = classifyExitReason(info.reason)
        return ExitSummary(
            reasonCode = info.reason,
            reasonLabel = label,
            isLowMemory = isLowMem,
            timestampMs = info.timestamp,
        )
    }
}
