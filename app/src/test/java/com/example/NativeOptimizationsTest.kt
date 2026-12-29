package com.example

import android.app.ApplicationExitInfo
import com.example.data.util.CacheCleaner
import com.example.data.util.RuntimeDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NativeOptimizationsTest {

    @Test
    fun evictToQuotaRemovesOldestKnownTempFilesFirst() {
        val dir = Files.createTempDirectory("chatlocal_quota_").toFile()
        try {
            val baseTime = 1_700_000_000_000L
            val oldest = File(dir, "img_preview_1.png").apply {
                writeBytes(ByteArray(1024))
                setLastModified(baseTime - 3000L)
            }
            val middle = File(dir, "img_preview_2.png").apply {
                writeBytes(ByteArray(1024))
                setLastModified(baseTime - 2000L)
            }
            val newest = File(dir, "img_preview_3.png").apply {
                writeBytes(ByteArray(1024))
                setLastModified(baseTime - 1000L)
            }
            val userFile = File(dir, "keep_me.txt").apply {
                writeBytes(ByteArray(512))
                setLastModified(baseTime - 9000L)
            }

            // Total = 3584 bytes; target = 1600 bytes -> must delete oldest and middle (leaving newest + keep_me)
            val removed = CacheCleaner.evictToQuota(dir, targetMaxBytes = 1600L)
            assertEquals(2, removed)
            assertFalse(oldest.exists())
            assertFalse(middle.exists())
            assertTrue(newest.exists())
            assertTrue(userFile.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun runtimeDiagnosticsClassifiesLowMemoryExit() {
        val (lmLabel, isLm) = RuntimeDiagnostics.classifyExitReason(ApplicationExitInfo.REASON_LOW_MEMORY)
        assertTrue(isLm)
        assertTrue(lmLabel.contains("Memoria", ignoreCase = true))

        val (_, isUser) = RuntimeDiagnostics.classifyExitReason(ApplicationExitInfo.REASON_USER_REQUESTED)
        assertFalse(isUser)
    }

    @Test
    fun atomicWriteAndMimeTypeWorkWithNativeApis() {
        val dir = Files.createTempDirectory("chatlocal_atomic_").toFile()
        try {
            val target = File(dir, "sample.json")
            com.example.data.util.AppUtils.writeAtomically(target, "{\"ok\":true}")
            assertTrue(target.exists())
            assertEquals("{\"ok\":true}", target.readText())
            // Overwrite atomically
            com.example.data.util.AppUtils.writeAtomically(target, "{\"ok\":2}")
            assertEquals("{\"ok\":2}", target.readText())
            assertEquals("application/pdf", com.example.data.util.AppUtils.resolveMimeType("notes.pdf"))
            assertEquals("text/plain", com.example.data.util.AppUtils.resolveMimeType("readme.txt"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun trabajoServiceActionConstantsAreDistinctForIpc() {
        assertFalse(com.example.TrabajoService.ACTION_STOP == com.example.TrabajoService.ACTION_STOP_BROADCAST)
        assertTrue(com.example.TrabajoService.MSG_GET_WORKER_STATS != com.example.TrabajoService.MSG_STOP_WORKER)
    }

    @Test
    fun thermalHeadroomClassificationAndFormatHandleEdgeCases() {
        assertEquals(0, com.example.data.image.ThermalGuard.classifyHeadroom(null))
        assertEquals(0, com.example.data.image.ThermalGuard.classifyHeadroom(Float.NaN))
        assertEquals(0, com.example.data.image.ThermalGuard.classifyHeadroom(-0.5f))
        assertEquals(0, com.example.data.image.ThermalGuard.classifyHeadroom(0.45f))
        assertEquals(1, com.example.data.image.ThermalGuard.classifyHeadroom(0.82f))
        assertEquals(2, com.example.data.image.ThermalGuard.classifyHeadroom(1.01f))
        assertEquals("82%", com.example.data.image.ThermalGuard.formatHeadroom(0.82f))
        assertEquals("200%", com.example.data.image.ThermalGuard.formatHeadroom(2.5f))
    }

    @Test
    fun runtimeDiagnosticsClassifiesProcessImportanceAndDefaults() {
        assertEquals(
            "Primer plano",
            RuntimeDiagnostics.classifyImportance(android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND),
        )
        assertEquals(
            "En caché",
            RuntimeDiagnostics.classifyImportance(android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED),
        )
        val info = com.example.data.ai.DeviceMemoryInfo(
            availableMb = 4096L,
            totalMb = 12288L,
            appUsedMb = 0L,
            fastModelSizeMb = 0L,
            proModelSizeMb = 0L,
            isFastModelPresent = false,
            isProModelPresent = false,
            loadedSlot = null,
            backendLabel = "Sin cargar",
            activeContextTokens = 2048,
        )
        assertEquals(0L, info.javaHeapUsedMb)
        assertEquals(0L, info.javaHeapLimitMb)
        assertEquals("", info.processStateLabel)
        assertEquals(0L, info.lastCpuTimeMs)
    }

    @Test
    fun appUtilsNativeTextHelpersFormatProperly() {
        val escaped = com.example.data.util.AppUtils.escapeHtml("<b>Hola & adiós</b>")
        assertTrue(escaped.contains("&lt;b&gt;"))
        assertTrue(escaped.contains("&amp;"))

        assertEquals("", com.example.data.util.AppUtils.formatLocalizedList(emptyList()))
        assertEquals("Uno", com.example.data.util.AppUtils.formatLocalizedList(listOf("Uno")))
        val joined = com.example.data.util.AppUtils.formatLocalizedList(listOf("Uno", "Dos", "Tres"))
        assertTrue(joined.contains("Uno") && joined.contains("Dos") && joined.contains("Tres"))
    }

    @Test
    fun expectedFlowExceptionSkipsStackTrace() {
        val ex = com.example.data.util.ExpectedFlowException("cancelado")
        assertEquals("cancelado", ex.message)
        assertTrue(ex.stackTrace.isEmpty())
    }

    @Test
    fun procStatusParserExtractsRssSwapAndThreads() {
        val sample = """
            Name:   com.example
            State:  S (sleeping)
            VmRSS:   2048000 kB
            VmSwap:    51200 kB
            Threads:        42
        """.trimIndent()
        val parsed = RuntimeDiagnostics.parseProcStatus(sample)
        assertTrue(parsed != null)
        assertEquals(2000L, parsed!!.vmRssMb)
        assertEquals(50L, parsed.vmSwapMb)
        assertEquals(42, parsed.threads)
    }

    @Test
    fun standbyBucketClassifierReturnsSpanishLabels() {
        assertEquals(
            "Activo",
            RuntimeDiagnostics.classifyStandbyBucket(android.app.usage.UsageStatsManager.STANDBY_BUCKET_ACTIVE),
        )
        assertEquals(
            "Restringido",
            RuntimeDiagnostics.classifyStandbyBucket(android.app.usage.UsageStatsManager.STANDBY_BUCKET_RESTRICTED),
        )
    }
}
