package com.example.data.util

import android.content.Context
import android.os.Build
import android.os.storage.StorageManager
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
    private const val QUOTA_HIGH_WATERMARK = 0.80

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
     * Quota-aware background cache sweep using Android StorageManager.getCacheQuotaBytes() (API 26+).
     * Prunes age-expired files first; if cache usage still exceeds 80% of the OS quota, evicts the
     * oldest known temporary/preview files until usage drops safely below the target.
     */
    fun sweepWithQuota(context: Context, cacheDir: File) {
        val appContext = context.applicationContext
        executor.execute {
            runCatching {
                sweepNow(cacheDir)
                val quotaBytes = resolveCacheQuotaBytes(appContext, cacheDir)
                if (quotaBytes > 0L) {
                    evictToQuota(cacheDir, (quotaBytes * QUOTA_HIGH_WATERMARK).toLong())
                }
            }
        }
    }

    private fun resolveCacheQuotaBytes(context: Context, cacheDir: File): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return 0L
        return runCatching {
            val sm = context.getSystemService(StorageManager::class.java) ?: return 0L
            val uuid = sm.getUuidForPath(cacheDir)
            sm.getCacheQuotaBytes(uuid)
        }.getOrDefault(0L)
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

    /** Evicts oldest known temp/preview files until total cache bytes <= [targetMaxBytes]. */
    fun evictToQuota(cacheDir: File, targetMaxBytes: Long): Int {
        if (!cacheDir.exists() || !cacheDir.isDirectory || targetMaxBytes <= 0L) return 0
        val allCandidates = mutableListOf<File>()
        var totalBytes = 0L
        cacheDir.walkTopDown().forEach { f ->
            if (f.isFile) {
                totalBytes += f.length()
                val name = f.name
                val isKnownTemp = tempPrefixes.any { name.startsWith(it) } ||
                    imageCachePrefixes.any { name.startsWith(it) } ||
                    f.parentFile?.let { p ->
                        p != cacheDir && (
                            p.name.startsWith("img_") ||
                                p.name.startsWith("sd_") ||
                                p.name.contains("preview", ignoreCase = true) ||
                                p.name.contains("thumb", ignoreCase = true)
                            )
                    } == true
                if (isKnownTemp) allCandidates.add(f)
            }
        }
        if (totalBytes <= targetMaxBytes) return 0
        allCandidates.sortBy { it.lastModified() }
        var removed = 0
        for (file in allCandidates) {
            if (totalBytes <= targetMaxBytes) break
            val len = file.length()
            if (file.delete()) {
                totalBytes -= len
                removed++
            }
        }
        return removed
    }
}