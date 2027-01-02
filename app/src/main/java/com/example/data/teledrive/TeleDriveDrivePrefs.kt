package com.example.data.teledrive

import android.content.Context
import androidx.core.content.edit
import org.json.JSONObject
import java.util.Locale

enum class TeleDriveSection(val label: String) {
    DRIVE("Mi Unidad"),
    RECENT("Recientes"),
    STARRED("Destacados"),
    TRASH("Papelera"),
    TRANSFERS("Transferencias"),
    AI("IA Híbrida"),
    SETTINGS("Ajustes"),
}

/**
 * Lightweight persisted workspace preferences for the TeleDrive cloud drive UI:
 * - Starred/pinned files
 * - Soft-delete virtual trash bin (never deletes Telegram messages unexpectedly)
 * - Virtual "Move to folder" path overrides
 * - Preferred Grid vs List layout
 */
object TeleDriveDrivePrefs {
    private const val PREFS_NAME = "chatlocal_teledrive_workspace"
    private const val KEY_STARRED = "starred_ids"
    private const val KEY_TRASHED = "trashed_ids"
    private const val KEY_MOVED = "moved_paths_json"
    private const val KEY_GRID = "grid_view"
    private const val KEY_VIDEO_AS_DOCUMENT = "upload_videos_as_document"

    private val codeOrTextExtensions = setOf(
        "txt", "md", "markdown", "json", "xml", "yaml", "yml", "toml", "ini", "cfg", "log",
        "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "cpp", "h", "hpp", "cs",
        "go", "rs", "php", "rb", "swift", "sql", "sh", "css", "scss", "gradle", "properties",
    )

    fun isGridView(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_GRID, true)

    fun setGridView(context: Context, grid: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putBoolean(KEY_GRID, grid) }
    }

    fun isUploadVideosAsDocument(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_VIDEO_AS_DOCUMENT, false)

    fun setUploadVideosAsDocument(context: Context, asDocument: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putBoolean(KEY_VIDEO_AS_DOCUMENT, asDocument) }
    }

    fun isWifiOnly(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("upload_wifi_only", false)

    fun setWifiOnly(context: Context, wifiOnly: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putBoolean("upload_wifi_only", wifiOnly) }
    }

    /** True si el usuario pidió solo Wi-Fi y la red actual es de datos medidos. */
    fun isUploadBlockedByNetwork(context: Context): Boolean =
        isWifiOnly(context) &&
            context.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered != false

    fun loadStarredIds(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_STARRED, emptySet())
            ?.toSet()
            .orEmpty()

    fun toggleStar(context: Context, itemId: String): Set<String> {
        val next = loadStarredIds(context).toMutableSet()
        if (!next.add(itemId)) next.remove(itemId)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putStringSet(KEY_STARRED, next) }
        return next
    }

    fun loadTrashedIds(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_TRASHED, emptySet())
            ?.toSet()
            .orEmpty()

    fun moveToTrash(context: Context, itemId: String): Set<String> {
        val next = loadTrashedIds(context).toMutableSet()
        next.add(itemId)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putStringSet(KEY_TRASHED, next) }
        return next
    }

    fun restoreFromTrash(context: Context, itemId: String): Set<String> {
        val next = loadTrashedIds(context).toMutableSet()
        next.remove(itemId)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putStringSet(KEY_TRASHED, next) }
        return next
    }

    fun emptyTrash(context: Context): Set<String> {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putStringSet(KEY_TRASHED, emptySet()) }
        return emptySet()
    }

    fun loadMovedPaths(context: Context): Map<String, String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MOVED, "{}")
            .orEmpty()
        return runCatching {
            val obj = JSONObject(raw)
            val map = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = TeleDrivePaths.normalizePath(obj.optString(k))
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun setMovedPath(context: Context, itemId: String, targetFolderPath: String): Map<String, String> {
        val current = loadMovedPaths(context).toMutableMap()
        val norm = TeleDrivePaths.normalizePath(targetFolderPath)
        if (norm.isEmpty()) current.remove(itemId) else current[itemId] = norm
        val obj = JSONObject()
        current.forEach { (k, v) -> obj.put(k, v) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putString(KEY_MOVED, obj.toString()) }
        return current
    }

    fun isCsvFile(fileName: String, mimeType: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext == "csv" || mimeType.equals("text/csv", ignoreCase = true)
    }

    fun isCodeOrTextFile(fileName: String, mimeType: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext in codeOrTextExtensions) return true
        // Never preview HTML/SVG/active web docs in rich mode; plain text only for safe text/* types.
        if (ext == "html" || ext == "htm" || ext == "svg") return false
        return mimeType.startsWith("text/", ignoreCase = true) && !isCsvFile(fileName, mimeType)
    }

    /** Safely splits a single CSV line handling quoted fields without regex backtracking. */
    fun parseCsvLine(line: String): List<String> {
        val cells = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    sb.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    cells += sb.toString().trim()
                    sb.setLength(0)
                }
                else -> sb.append(c)
            }
            i++
        }
        cells += sb.toString().trim()
        return cells
    }
}
