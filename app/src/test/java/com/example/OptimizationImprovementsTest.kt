package com.example

import android.os.PowerManager
import com.example.data.ai.AgentCatalog
import com.example.data.image.ThermalGuard
import com.example.data.model.AppSettings
import com.example.data.util.AppUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class OptimizationImprovementsTest {

    @Test
    fun `formatBatteryTemp outputs single decimal without duplication`() {
        assertEquals("38.5°C", ThermalGuard.formatBatteryTemp(38.5f))
        assertEquals("41.0°C", ThermalGuard.formatBatteryTemp(41.0f))
        assertEquals("36.7°C", ThermalGuard.formatBatteryTemp(36.72f))
        assertEquals("42.0°C", ThermalGuard.formatBatteryTemp(41.96f))
        assertEquals("0.0°C", ThermalGuard.formatBatteryTemp(0.0f))
        assertEquals("-0.5°C", ThermalGuard.formatBatteryTemp(-0.5f))
    }

    @Test
    fun `thermalSeverity classifies normal warm and severe states accurately`() {
        assertEquals(0, ThermalGuard.thermalSeverity(PowerManager.THERMAL_STATUS_NONE, 35.0f, 41.0f))
        assertEquals(1, ThermalGuard.thermalSeverity(PowerManager.THERMAL_STATUS_MODERATE, 35.0f, 41.0f))
        assertEquals(1, ThermalGuard.thermalSeverity(PowerManager.THERMAL_STATUS_NONE, 39.2f, 41.0f))
        assertEquals(2, ThermalGuard.thermalSeverity(PowerManager.THERMAL_STATUS_SEVERE, 35.0f, 41.0f))
        assertEquals(2, ThermalGuard.thermalSeverity(PowerManager.THERMAL_STATUS_NONE, 41.0f, 41.0f))
        // Threshold clamped to [38, 45]
        assertEquals(2, ThermalGuard.thermalSeverity(PowerManager.THERMAL_STATUS_NONE, 38.0f, 30.0f))
    }

    @Test
    fun `safeContextCap throttles context tokens conservatively under heat`() {
        assertEquals(16384, ThermalGuard.safeContextCap(16384, PowerManager.THERMAL_STATUS_NONE))
        assertEquals(16384, ThermalGuard.safeContextCap(16384, PowerManager.THERMAL_STATUS_LIGHT))
        assertEquals(3072, ThermalGuard.safeContextCap(16384, PowerManager.THERMAL_STATUS_MODERATE))
        assertEquals(2048, ThermalGuard.safeContextCap(16384, PowerManager.THERMAL_STATUS_SEVERE))
        assertEquals(1536, ThermalGuard.safeContextCap(16384, PowerManager.THERMAL_STATUS_CRITICAL))
        assertEquals(2048, ThermalGuard.safeContextCap(2048, PowerManager.THERMAL_STATUS_MODERATE))
        assertEquals(1024, ThermalGuard.safeContextCap(512, PowerManager.THERMAL_STATUS_CRITICAL))
    }

    @Test
    fun `formatBytes and storage helper behave safely`() {
        assertEquals("512 B", AppUtils.formatBytes(512L))
        assertEquals("2 KB", AppUtils.formatBytes(2048L))
        assertEquals("1.5 MB", AppUtils.formatBytes(1_572_864L))
        assertEquals("2.00 GB", AppUtils.formatBytes(2_147_483_648L))
        // On JVM unit tests without Android StatFs implementation, helper falls back gracefully
        assertTrue(AppUtils.hasEnoughStorage(File("."), 1024L))
    }

    @Test
    fun `AppSettings defaults idleReleaseMinutes to 5`() {
        assertEquals(5, AppSettings().idleReleaseMinutes)
    }

    @Test
    fun `AgentCatalog has at least 90 unique templates`() {
        val templates = AgentCatalog.allTemplates
        assertTrue("Expected >= 90 templates, got ${templates.size}", templates.size >= 90)
        val uniqueNames = templates.map { it.name.lowercase() }.toSet()
        assertEquals("Catalog template names should all be unique", templates.size, uniqueNames.size)
    }

    @Test
    fun `generateRandomAgents creates truly procedural unique batches independent of catalog`() {
        val catalogNames = AgentCatalog.allTemplates.map { it.name.lowercase() }.toSet()
        val batchA = AgentCatalog.generateRandomAgents(count = 10, random = Random(123))
        val batchB = AgentCatalog.generateRandomAgents(count = 10, random = Random(999))

        assertEquals(10, batchA.size)
        assertEquals(10, batchB.size)
        assertEquals(10, batchA.map { it.name.lowercase() }.toSet().size)
        assertEquals(10, batchB.map { it.name.lowercase() }.toSet().size)

        // Should NOT come from the static catalog
        assertTrue(batchA.all { it.name.lowercase() !in catalogNames })
        assertTrue(batchB.all { it.name.lowercase() !in catalogNames })

        // Different seeds produce different combinations
        assertNotEquals(batchA.map { it.name }, batchB.map { it.name })
    }
}
