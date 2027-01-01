package com.example

import com.example.data.ai.AgentCatalog
import com.example.data.model.Agent
import com.example.data.model.ModelMode
import com.example.data.repository.stores.AgentCatalogStore
import com.example.data.util.CacheCleaner
import com.example.data.util.UiResult
import com.example.data.util.runCatchingResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentCatalogStoreTest {

    private fun newTempDir(): File = Files.createTempDirectory("chatlocal_test_").toFile()

    @Test
    fun saveReloadUpdateDuplicateRenameDelete_roundTripsOnDisk() {
        val dir = newTempDir()
        try {
            val store = AgentCatalogStore(dir)
            val saved = store.saveCustomAgent(
                agent = Agent(
                    name = "Analista Solar",
                    instructions = "Calcula consumo kWh y baterías.",
                    temperature = 0.4,
                    colorIndex = 2,
                    avatarEmoji = "☀️",
                    modelMode = ModelMode.PRO,
                ),
                isFromRandom = true,
                nowMs = 123456L,
            )

            assertTrue(saved.id.isNotBlank())
            assertTrue(saved.isCustom)
            assertTrue(saved.isSavedFromRandom)
            assertEquals(123456L, saved.createdAt)
            assertTrue(File(dir, AgentCatalogStore.FILE_NAME).exists())

            // Reload from a fresh instance to verify persistence
            val reloaded = AgentCatalogStore(dir).load()
            assertEquals(1, reloaded.size)
            assertEquals(saved.id, reloaded.first().id)
            assertEquals("Analista Solar", reloaded.first().name)
            assertEquals(ModelMode.PRO, reloaded.first().modelMode)

            // Rename
            assertTrue(store.renameCustomAgent(saved.id, "Especialista Solar"))
            assertEquals("Especialista Solar", store.load().first().name)

            // Update
            assertTrue(
                store.updateCustomAgent(
                    reloaded.first().copy(
                        name = "Ingeniero Solar",
                        instructions = "Optimiza inversores y paneles.",
                        temperature = 0.2,
                    ),
                ),
            )
            val afterUpdate = store.load().first()
            assertEquals("Ingeniero Solar", afterUpdate.name)
            assertEquals("Optimiza inversores y paneles.", afterUpdate.instructions)
            assertEquals(0.2, afterUpdate.temperature, 0.001)

            // Duplicate
            val copy = store.duplicateCustomAgent(saved.id, nowMs = 999999L)
            assertNotNull(copy)
            assertNotEquals(saved.id, copy!!.id)
            assertTrue(copy.name.startsWith("Ingeniero Solar copia"))
            assertEquals(2, store.load().size)

            // Export / import JSON into fresh store
            val json = store.exportJson()
            val importDir = newTempDir()
            try {
                val otherStore = AgentCatalogStore(importDir)
                val added = otherStore.importJson(json)
                assertEquals(2, added)
                assertEquals(2, otherStore.load().size)
                // Re-importing same names should add 0 new entries
                assertEquals(0, otherStore.importJson(json))
            } finally {
                importDir.deleteRecursively()
            }

            // Delete
            assertTrue(store.deleteCustomAgent(saved.id))
            assertEquals(1, store.load().size)
            assertFalse(store.deleteCustomAgent("nonexistent-id"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun splitPresetsKeep101UniqueTemplates() {
        val templates = AgentCatalog.allTemplates
        assertEquals(101, templates.size)
        val uniqueNames = templates.map { it.name.trim().lowercase() }.toSet()
        assertEquals(101, uniqueNames.size)
        assertTrue(AgentCatalog.categories.contains("Todas"))
        assertTrue(AgentCatalog.categories.size >= 8)
    }

    @Test
    fun cacheCleanerPrunesOnlyStaleKnownFiles() {
        val dir = newTempDir()
        try {
            val now = 1_700_000_000_000L
            val oldPdf = File(dir, "pdf_in_old.pdf").apply {
                writeText("old")
                setLastModified(now - 10L * 60L * 60L * 1000L)
            }
            val freshPdf = File(dir, "pdf_in_fresh.pdf").apply {
                writeText("fresh")
                setLastModified(now - 60L * 60L * 1000L)
            }
            val oldPreview = File(dir, "img_preview_1.png").apply {
                writeText("old preview")
                setLastModified(now - 8L * 24L * 60L * 60L * 1000L)
            }
            val recentPreview = File(dir, "img_preview_2.png").apply {
                writeText("recent preview")
                setLastModified(now - 3L * 24L * 60L * 60L * 1000L)
            }
            val unknownFile = File(dir, "important_user_file.txt").apply {
                writeText("keep")
                setLastModified(now - 30L * 24L * 60L * 60L * 1000L)
            }

            val deleted = CacheCleaner.sweepNow(dir, nowMs = now)
            assertEquals(2, deleted)
            assertFalse(oldPdf.exists())
            assertTrue(freshPdf.exists())
            assertFalse(oldPreview.exists())
            assertTrue(recentPreview.exists())
            assertTrue(unknownFile.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun uiResultHelpersBehaveCorrectly() {
        val ok = runCatchingResult { 42 }
        assertTrue(ok.isSuccess)
        assertEquals(42, ok.getOrNull())

        val err = runCatchingResult<Int>("fallo") { throw IllegalStateException("boom") }
        assertTrue(err.isError)
        assertEquals("boom", (err as UiResult.Error).message)
        assertNull(err.getOrNull())
        assertTrue(UiResult.Loading.isLoading)
    }
}
