package com.example

import com.example.ui.viewmodel.*
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.ExplorerSource
import com.example.data.teledrive.TeleDriveFileStager
import com.example.data.teledrive.TeleDriveMimeCatalog
import com.example.data.teledrive.TeleDriveSearchMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeleDriveMimeAndStagerTest {

    @Test
    fun resolvesReliableMimeWhenPlatformReturnsGenericOctetStream() {
        assertEquals("video/mp4", TeleDriveMimeCatalog.resolveMime("vacaciones.mp4", "application/octet-stream"))
        assertEquals("video/x-matroska", TeleDriveMimeCatalog.resolveMime("pelicula.mkv", null))
        assertEquals("application/zip", TeleDriveMimeCatalog.resolveMime("proyecto.zip", "application/octet-stream"))
        assertEquals("application/vnd.rar", TeleDriveMimeCatalog.resolveMime("respaldo.rar", "*/*"))
        assertEquals("application/x-7z-compressed", TeleDriveMimeCatalog.resolveMime("archivo.7z", ""))
        assertEquals("text/x-kotlin", TeleDriveMimeCatalog.resolveMime("MainActivity.kt", "application/octet-stream"))
        assertEquals("text/plain", TeleDriveMimeCatalog.resolveMime("notas.txt", null))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            TeleDriveMimeCatalog.resolveMime("contrato.docx", "application/octet-stream"),
        )
        assertEquals("application/pdf", TeleDriveMimeCatalog.resolveMime("recibo.pdf", ""))
        assertEquals("audio/mpeg", TeleDriveMimeCatalog.resolveMime("cancion.mp3", "application/octet-stream"))
    }

    @Test
    fun classifiesAllFormatsIncludingCodeAndArchives() {
        assertEquals(ExplorerFileCategory.VIDEO, ExplorerFileCategory.classify("clip.mp4", "application/octet-stream"))
        assertEquals(ExplorerFileCategory.AUDIO, ExplorerFileCategory.classify("track.mp3", "audio/mpeg"))
        assertEquals(ExplorerFileCategory.PHOTO, ExplorerFileCategory.classify("foto.heic", "application/octet-stream"))
        assertEquals(ExplorerFileCategory.ARCHIVE, ExplorerFileCategory.classify("backup.zip", "application/octet-stream"))
        assertEquals(ExplorerFileCategory.ARCHIVE, ExplorerFileCategory.classify("backup.7z", ""))
        assertEquals(ExplorerFileCategory.DOCUMENT, ExplorerFileCategory.classify("informe.docx", "application/octet-stream"))
        assertEquals(ExplorerFileCategory.DOCUMENT, ExplorerFileCategory.classify("factura.pdf", "application/pdf"))
        assertEquals(ExplorerFileCategory.CODE, ExplorerFileCategory.classify("TeleDrive.kt", "application/octet-stream"))
        assertEquals(ExplorerFileCategory.CODE, ExplorerFileCategory.classify("leeme.txt", "text/plain"))
        assertEquals(ExplorerFileCategory.CODE, ExplorerFileCategory.classify("config.json", "application/json"))
    }

    @Test
    fun distinguishesTypeScriptFromVideoTransportStream() {
        assertTrue(TeleDriveMimeCatalog.isVideo("movie.ts", "video/mp2t"))
        assertFalse(TeleDriveMimeCatalog.isVideo("index.ts", "text/typescript"))
        assertTrue(TeleDriveMimeCatalog.isCodeOrText("index.ts", "text/typescript"))
        assertEquals(ExplorerFileCategory.CODE, ExplorerFileCategory.classify("index.ts", "text/typescript"))
        assertEquals(ExplorerFileCategory.VIDEO, ExplorerFileCategory.classify("movie.ts", "video/mp2t"))
    }

    @Test
    fun sanitizeAndTruncatePreserveExtensionsOnLongFilenames() {
        val longMp4 = "a".repeat(160) + ".mp4"
        val sanitizedMp4 = TeleDriveFileStager.sanitizeFileName(longMp4)
        assertTrue(sanitizedMp4.length <= 120)
        assertTrue(sanitizedMp4.endsWith(".mp4"))

        val longDocx = "Informe_anual_".repeat(15) + ".docx"
        val sanitizedDocx = TeleDriveFileStager.sanitizeFileName(longDocx)
        assertTrue(sanitizedDocx.length <= 120)
        assertTrue(sanitizedDocx.endsWith(".docx"))

        assertEquals("mi_video.mp4", TeleDriveMimeCatalog.ensureExtension("mi_video", "video/mp4"))
        assertEquals("respaldo.zip", TeleDriveMimeCatalog.ensureExtension("respaldo", "application/zip"))
        assertEquals("ya_tiene.kt", TeleDriveMimeCatalog.ensureExtension("ya_tiene.kt", "application/octet-stream"))
    }

    @Test
    fun badgesAndSearchMatcherSupportNewFormats() {
        assertEquals("MP4", TeleDriveMimeCatalog.badgeLabel("clip.mp4", "video/mp4"))
        assertEquals("DOCX", TeleDriveMimeCatalog.badgeLabel("plan.docx", "application/octet-stream"))
        assertEquals("KT", TeleDriveMimeCatalog.badgeLabel("ViewModel.kt", "text/x-kotlin"))
        assertEquals("ZIP", TeleDriveMimeCatalog.badgeLabel("datos.zip", "application/zip"))

        val ktItem = ExplorerFileItem(
            id = "1",
            source = ExplorerSource.TELEDRIVE,
            fileName = "MainActivity.kt",
            mimeType = "text/x-kotlin",
            sizeBytes = 4_200L,
            dateMs = 100L,
            category = ExplorerFileCategory.CODE,
        )
        assertTrue(TeleDriveSearchMatcher.matches(ktItem, ".kt"))
        assertFalse(TeleDriveSearchMatcher.matches(ktItem, ".mp4"))
        assertTrue(TeleDriveSearchMatcher.quickExtensions.contains(".mp4"))
        assertTrue(TeleDriveSearchMatcher.quickExtensions.contains(".docx"))
        assertTrue(TeleDriveSearchMatcher.quickExtensions.contains(".kt"))
        assertTrue(TeleDriveSearchMatcher.quickExtensions.contains(".zip"))
    }
}
