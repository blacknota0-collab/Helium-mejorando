package com.example

import com.example.data.files.FileManagerEngine
import com.example.data.files.ManagedEntry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FileManagerEngineTest {

    @Test
    fun createRenameListHiddenAndDeleteFolder(): Unit = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val root = FileManagerEngine.userRootDir(ctx)
        root.deleteRecursively()
        root.mkdirs()

        val created = FileManagerEngine.createFolder(ctx, root.absolutePath, "Proyectos").getOrThrow()
        assertTrue(created.exists() && created.isDirectory)

        val hiddenFile = File(root, ".oculto.txt").apply { writeText("secreto") }
        val visibleList = FileManagerEngine.listLocalDirectory(ctx, root.absolutePath, showHidden = false)
        assertTrue(visibleList.any { it.name == "Proyectos" })
        assertFalse(visibleList.any { it.name == ".oculto.txt" })

        val withHidden = FileManagerEngine.listLocalDirectory(ctx, root.absolutePath, showHidden = true)
        assertTrue(withHidden.any { it.name == ".oculto.txt" })

        val entry = visibleList.first { it.name == "Proyectos" }
        val renamed = FileManagerEngine.renameEntry(ctx, entry, "MisNotas").getOrThrow()
        assertEquals("MisNotas", renamed.name)
        assertTrue(renamed.exists())

        val deleted = FileManagerEngine.deleteEntries(
            ctx,
            listOf(
                ManagedEntry(
                    id = "1",
                    name = renamed.name,
                    path = renamed.absolutePath,
                    parentPath = root.absolutePath,
                    isDirectory = true,
                ),
            ),
        ).getOrThrow()
        assertEquals(1, deleted)
        assertFalse(renamed.exists())
        hiddenFile.delete()
    }

    @Test
    fun compressAndExtractZipRejectsTraversalEntries() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val root = FileManagerEngine.userRootDir(ctx)
        root.deleteRecursively()
        root.mkdirs()

        val sample = File(root, "hola.txt").apply { writeText("contenido de prueba") }
        val sampleEntry = ManagedEntry(
            id = "s1",
            name = sample.name,
            path = sample.absolutePath,
            parentPath = root.absolutePath,
            isDirectory = false,
            sizeBytes = sample.length(),
        )

        val zipFile = FileManagerEngine.compressToZip(ctx, listOf(sampleEntry), root.absolutePath, "respaldo").getOrThrow()
        assertTrue(zipFile.exists() && zipFile.name.endsWith(".zip"))

        val extractedDir = FileManagerEngine.extractZip(
            ctx,
            sampleEntry.copy(id = "z1", name = zipFile.name, path = zipFile.absolutePath),
        ).getOrThrow()
        assertEquals("contenido de prueba", File(extractedDir, "hola.txt").readText())

        // Verify path-traversal entry is silently rejected
        val evilZip = File(root, "malo.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../evil.txt"))
            zos.write("bad".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("seguro.txt"))
            zos.write("ok".toByteArray())
            zos.closeEntry()
        }
        val evilOut = FileManagerEngine.extractZip(
            ctx,
            sampleEntry.copy(id = "z2", name = evilZip.name, path = evilZip.absolutePath),
        ).getOrThrow()
        assertTrue(File(evilOut, "seguro.txt").exists())
        assertFalse(File(root.parentFile, "evil.txt").exists())
        assertFalse(File(evilOut, "evil.txt").exists())
    }
}
