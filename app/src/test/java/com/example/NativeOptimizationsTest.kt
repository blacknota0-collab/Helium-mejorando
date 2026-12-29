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
}
