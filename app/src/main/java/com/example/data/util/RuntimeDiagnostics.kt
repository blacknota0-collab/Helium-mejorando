package com.example.data.util

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.StrictMode
import android.util.Log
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
