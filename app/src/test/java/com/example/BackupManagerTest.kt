package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupManager
import com.example.data.repository.LocalStoreRepository
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupManagerTest {

    private lateinit var context: Context
    private lateinit var repo: LocalStoreRepository
    private lateinit var backupManager: BackupManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        repo = LocalStoreRepository(context)
        backupManager = BackupManager(context, repo)
    }

    @Test
    fun `restoreBackup restores valid archive and blocks Zip Slip traversal`() = runTest {
        val zipFile = File(context.cacheDir, "test_backup.zip")
        val evilOutside = File(repo.cacheDir, "evil_slip.txt").apply { delete() }

        ZipOutputStream(zipFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("perfil.json"))
            zip.write(JSONObject().put("sobre", "Usuario de prueba").put("breve", true).toString().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("../../evil_slip.txt"))
            zip.write("MALICIOSO".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("notas.json"))
            zip.write("[\"Nota restaurada\"]".toByteArray())
            zip.closeEntry()
        }

        val updated = backupManager.restoreBackup(Uri.fromFile(zipFile))
        assertEquals("Usuario de prueba", updated.aboutUser)
        assertTrue(updated.briefReplies)
        assertFalse("Zip Slip file must never be created", evilOutside.exists())
        assertEquals("[\"Nota restaurada\"]", File(repo.filesDir, "notas.json").readText())
        zipFile.delete()
    }

    @Test(expected = IllegalStateException::class)
    fun `restoreBackup rejects archive missing perfil json`() = runTest {
        val zipFile = File(context.cacheDir, "invalid_backup.zip")
        ZipOutputStream(zipFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("notas.txt"))
            zip.write("Sin perfil".toByteArray())
            zip.closeEntry()
        }
        try {
            backupManager.restoreBackup(Uri.fromFile(zipFile))
        } finally {
            zipFile.delete()
        }
    }
}
