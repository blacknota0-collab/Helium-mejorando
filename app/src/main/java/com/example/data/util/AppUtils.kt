package com.example.data.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.os.StatFs
import android.text.format.DateUtils
import android.util.AtomicFile
import android.webkit.MimeTypeMap
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream

/**
 * Shared low-level helpers using native Android APIs:
 * - `android.util.AtomicFile` for crash-safe file writes with rollback support.
 * - `StatFs` storage headroom guards.
 * - `ClipDescription.EXTRA_IS_SENSITIVE` (Android 13+) for private clipboard text.
 * - `DateUtils.getRelativeTimeSpanString` & `MimeTypeMap`.
 */
object AppUtils {
    const val MIN_STORAGE_RESERVE_BYTES: Long = 200L * 1024L * 1024L

    fun writeAtomically(file: File, content: String) {
        file.parentFile?.mkdirs()
        val atomicFile = AtomicFile(file)
        var out: FileOutputStream? = null
        try {
            out = atomicFile.startWrite()
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
            atomicFile.finishWrite(out)
        } catch (t: Throwable) {
            if (out != null) atomicFile.failWrite(out)
            throw t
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

    /** Formats a timestamp relative to now using native Android `DateUtils`. */
    fun formatRelativeTime(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return ""
        return DateUtils.getRelativeTimeSpanString(
            timestampMs,
            nowMs,
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        ).toString()
    }

    /** Resolves a MIME type from a file name or extension using native `MimeTypeMap`. */
    fun resolveMimeType(fileNameOrExt: String, fallback: String = "application/octet-stream"): String {
        val ext = fileNameOrExt.substringAfterLast('.', fileNameOrExt).lowercase()
        if (ext.isBlank()) return fallback
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: fallback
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

    fun copyToClipboard(
        context: Context,
        label: String,
        text: String,
        toastMessage: String = "Copiado",
        isSensitive: Boolean = false,
    ) {
        val clip = ClipData.newPlainText(label, text)
        if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
        if (toastMessage.isNotBlank()) {
            Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
        }
    }

    /** Escapes HTML special characters using native `TextUtils.htmlEncode`. */
    fun escapeHtml(text: String): String = android.text.TextUtils.htmlEncode(text)

    /** Formats large numbers compactly (e.g. "1.2 K") using ICU `CompactDecimalFormat`. */
    fun formatCompactNumber(value: Number): String = runCatching {
        android.icu.text.CompactDecimalFormat
            .getInstance(java.util.Locale.getDefault(), android.icu.text.CompactDecimalFormat.CompactStyle.SHORT)
            .format(value)
    }.getOrElse { value.toString() }

    /** Joins list items according to device locale using ICU `ListFormatter` (API 26+). */
    fun formatLocalizedList(items: List<String>): String {
        if (items.isEmpty()) return ""
        if (items.size == 1) return items[0]
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { android.icu.text.ListFormatter.getInstance().format(items) }
                .getOrElse { items.joinToString(", ") }
        } else {
            items.joinToString(", ")
        }
    }
}