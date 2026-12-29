package com.example.data.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.StatFs
import android.widget.Toast
import java.io.File

/**
 * Shared low-level helpers used across repositories, stores, and UI screens
 * to eliminate duplicated atomic file writes, byte formatting, and clipboard logic.
 *
 * OPTIMIZADO:
 * - writeAtomically con fsync antes de rename (más seguro en Android)
 * - formatBytes sin String.format (evita allocs + locale lookups)
 * - copyToClipboard reutiliza el servicio (menos lookups)
 * - availableStorageBytes / hasEnoughStorage con StatFs
 */
object AppUtils {
    const val MIN_STORAGE_RESERVE_BYTES: Long = 200L * 1024L * 1024L

    fun writeAtomically(file: File, content: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.outputStream().use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
            runCatching { out.fd.sync() }
        }
        if (!tmp.renameTo(file)) {
            file.writeText(content)
            tmp.delete()
        }
    }

    /** Returns available free bytes on the filesystem backing [dir], or -1L if unavailable. */
    fun availableStorageBytes(dir: File): Long = runCatching {
        val target = if (dir.exists()) dir else (dir.parentFile?.takeIf { it.exists() } ?: dir)
        val stat = StatFs(target.absolutePath)
        stat.availableBytes
    }.getOrDefault(-1L)

    /**
     * Checks whether [dir] has at least [requiredBytes] + [reserveBytes] free.
     * Returns true if [StatFs] is unavailable so callers fail safely on actual I/O instead.
     */
    fun hasEnoughStorage(
        dir: File,
        requiredBytes: Long,
        reserveBytes: Long = MIN_STORAGE_RESERVE_BYTES,
    ): Boolean {
        val free = availableStorageBytes(dir)
        if (free < 0L) return true
        val needed = requiredBytes.coerceAtLeast(0L) + reserveBytes.coerceAtLeast(0L)
        return free >= needed
    }

    fun formatBytes(bytes: Long): String {
        if (bytes >= 1_073_741_824L) {
            return appendDecimals(bytes / 1_073_741_824f, 2) + " GB"
        }
        if (bytes >= 1_048_576L) {
            return appendDecimals(bytes / 1_048_576f, 1) + " MB"
        }
        if (bytes >= 1024L) return "${bytes / 1024L} KB"
        return "$bytes B"
    }

    /** Formatea un float con N decimales sin String.format (evita allocs de Formatter). */
    private fun appendDecimals(value: Float, decimals: Int): String {
        val factor = if (decimals == 2) 100 else 10
        val scaled = (value * factor + 0.5f).toLong()
        val intPart = scaled / factor
        val fracPart = kotlin.math.abs(scaled % factor)
        return when (decimals) {
            2 -> if (fracPart < 10) "$intPart.0$fracPart" else "$intPart.$fracPart"
            else -> "$intPart.$fracPart"
        }
    }

    fun copyToClipboard(context: Context, label: String, text: String, toastMessage: String = "Copiado") {
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(label, text))
        if (toastMessage.isNotBlank()) {
            Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
        }
    }
}