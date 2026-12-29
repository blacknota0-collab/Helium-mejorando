package com.example.data.util

import java.io.File
import java.util.concurrent.Executors

object CacheCleaner {
    private val tempPrefixes = arrayOf(
        "pdf_in_",
        "pdf_cnt_",
        "scan_",
        "vision_prompt_",
        "share_clean_",
    )
    private val imageCachePrefixes = arrayOf(
        "img_preview_",
        "sd_tmp_",
        "contact_sheet_",
        "thumb_",
    )
    private const val MAX_AGE_MS = 6L * 60L * 60L * 1000L
    const val STALE_IMAGE_CACHE_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L

    // Pool compartido en vez de crear un thread nuevo cada barrido
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "cache-sweep").apply { isDaemon = true }
    }

    fun sweep(cacheDir: File) {
        executor.execute {
            runCatching { sweepNow(cacheDir) }
        }
    }

    /**
     * Synchronous sweep useful for explicit cleanup calls and unit tests.
     * Deletes known ephemeral cache files older than 6h and stale Image Studio
     * preview/temp files older than 7 days.
     */
    fun sweepNow(cacheDir: File, nowMs: Long = System.currentTimeMillis()): Int {
        if (!cacheDir.exists() || !cacheDir.isDirectory) return 0
        val tempLimit = nowMs - MAX_AGE_MS
        val imageLimit = nowMs - STALE_IMAGE_CACHE_MAX_AGE_MS
        var deleted = 0

        cacheDir.listFiles()?.forEach { entry ->
            if (entry.isDirectory) {
                val isImageTempDir = entry.name.startsWith("img_") ||
                    entry.name.startsWith("sd_") ||
                    entry.name.contains("preview", ignoreCase = true) ||
                    entry.name.contains("thumb", ignoreCase = true)
                val limit = if (isImageTempDir) imageLimit else tempLimit
                entry.listFiles()?.forEach { nested ->
                    if (nested.isFile && nested.lastModified() < limit && nested.delete()) {
                        deleted++
                    }
                }
            } else if (entry.isFile) {
                val name = entry.name
                val modified = entry.lastModified()
                val matchesTemp = tempPrefixes.any { name.startsWith(it) }
                val matchesImage = imageCachePrefixes.any { name.startsWith(it) }
                if ((matchesTemp && modified < tempLimit) || (matchesImage && modified < imageLimit)) {
                    if (entry.delete()) deleted++
                }
            }
        }
        return deleted
    }
}