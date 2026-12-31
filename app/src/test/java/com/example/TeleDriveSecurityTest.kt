package com.example

import com.example.data.ai.cloud.AiFallbackRouter
import com.example.data.ai.cloud.CloudAiProvider
import com.example.data.ai.cloud.CloudChatMessage
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.ExplorerSource
import com.example.data.teledrive.TdLibFloodParser
import com.example.data.teledrive.TeleDriveBucket
import com.example.data.teledrive.TeleDriveCaptionTags
import com.example.data.teledrive.TeleDriveFileStager
import com.example.data.teledrive.TeleDrivePaths
import com.example.data.teledrive.TeleDriveRateLimiter
import com.example.data.teledrive.TeleDriveSearchMatcher
import com.example.data.teledrive.TeleDriveValidators
import com.example.data.teledrive.TeleDriveVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeleDriveSecurityTest {

    @Test
    fun enforcesMinSpacingAndFloodWaitCircuitBreaker() {
        var now = 10_000L
        val limiter = TeleDriveRateLimiter(clockMs = { now }, jitterMsProvider = { 3_000L })

        assertTrue(limiter.tryAcquire(TeleDriveBucket.UPLOAD_SEND).allowed)
        // Immediate second upload must be throttled (1500ms min spacing).
        val tooSoon = limiter.tryAcquire(TeleDriveBucket.UPLOAD_SEND)
        assertFalse(tooSoon.allowed)
        assertTrue(tooSoon.waitMs >= 1_000L)

        now += 1_600L
        assertTrue(limiter.tryAcquire(TeleDriveBucket.UPLOAD_SEND).allowed)

        // FLOOD_WAIT_10 -> ceil(10 * 1.25)s + 3s jitter = 15.5s -> 16s rounded pause.
        val pause1 = limiter.recordFloodWait(TeleDriveBucket.UPLOAD_SEND, 10L)
        assertEquals(15_500L, pause1)
        assertFalse(limiter.tryAcquire(TeleDriveBucket.UPLOAD_SEND).allowed)

        // 3 FLOOD_WAIT hits in 10 min must trip global soft pause protecting all buckets.
        limiter.recordFloodWait(TeleDriveBucket.SEARCH_PAGE, 5L)
        limiter.recordFloodWait(TeleDriveBucket.CHAT_LIST, 5L)
        val snap = limiter.snapshot()
        assertEquals(3, snap.floodWaitHits)
        assertTrue(snap.globalPauseRemainingSec >= 55L)
        assertFalse(limiter.tryAcquire(TeleDriveBucket.DOWNLOAD_CHUNK).allowed)
    }

    @Test
    fun sanitizesFileNamesAndFlagsDangerousExecutables() {
        assertEquals("reporte_final.pdf", TeleDriveFileStager.sanitizeFileName("../../evil/reporte_final.pdf"))
        assertEquals("archivomalo.apk", TeleDriveFileStager.sanitizeFileName("foo\\bar\\archivo\u0000malo.apk"))
        assertTrue(TeleDriveFileStager.isDangerousFileName("installer.apk"))
        assertTrue(TeleDriveFileStager.isDangerousFileName("script.sh"))
        assertFalse(TeleDriveFileStager.isDangerousFileName("vacaciones.mp4"))
        assertFalse(TeleDriveFileStager.isDangerousFileName("apuntes.pdf"))
    }

    @Test
    fun validatesTelegramCredentialsAndMasksSecrets() {
        assertNotNull(TeleDriveValidators.parseApiId("12345678"))
        assertNull(TeleDriveValidators.parseApiId("999"))
        assertNull(TeleDriveValidators.parseApiId("abc"))
        assertTrue(TeleDriveValidators.isValidApiHash("0123456789abcdef0123456789ABCDEF"))
        assertFalse(TeleDriveValidators.isValidApiHash("too-short"))
        assertFalse(TeleDriveValidators.isValidApiHash("z123456789abcdef0123456789abcdef"))
        assertEquals("••••cdef", TeleDriveVault.maskSecret("1234567890abcdef"))
        assertEquals("••••", TeleDriveVault.maskSecret("1234"))
    }

    @Test
    fun routerParsesRetryAfterAndCapsMultiBotHistory() {
        assertEquals(60L, AiFallbackRouter.parseRetryAfterSeconds(null))
        assertEquals(60L, AiFallbackRouter.parseRetryAfterSeconds("invalid"))
        assertEquals(15L, AiFallbackRouter.parseRetryAfterSeconds("3"))
        assertEquals(90L, AiFallbackRouter.parseRetryAfterSeconds("90"))
        assertEquals(300L, AiFallbackRouter.parseRetryAfterSeconds("9999"))

        assertEquals(8, CloudAiProvider.entries.size)
        CloudAiProvider.entries.forEach { p ->
            assertTrue("Must be HTTPS: ${p.endpointUrl}", p.endpointUrl.startsWith("https://"))
            assertTrue(p.allowedHost in CloudAiProvider.ALLOWED_HOSTS)
        }

        val rawHistory = (1..25).map { idx ->
            CloudChatMessage(
                role = if (idx % 2 == 0) "assistant" else "user",
                content = "msg $idx",
                senderName = if (idx % 2 == 0) "bot_a" else "Ana",
            )
        }
        val mapped = AiFallbackRouter.buildRoleMappedHistory("bot_a", rawHistory)
        assertEquals(AiFallbackRouter.MAX_HISTORY_MESSAGES, mapped.size)
        assertTrue(mapped.any { it.role == "assistant" && !it.content.startsWith("[") })
        assertTrue(mapped.any { it.role == "user" && it.content.startsWith("[Ana]:") })
    }

    @Test
    fun parsesTdLibFloodWaitMessages() {
        assertEquals(42L, TdLibFloodParser.parseFloodWaitSeconds("Too Many Requests: retry after 42"))
        assertEquals(120L, TdLibFloodParser.parseFloodWaitSeconds("FLOOD_WAIT_120"))
        assertNull(TdLibFloodParser.parseFloodWaitSeconds("PHONE_NUMBER_INVALID"))
        assertNull(TdLibFloodParser.parseFloodWaitSeconds(""))
    }

    @Test
    fun sanitizesVirtualFolderPathsAndRateLimitsChannelCreation() {
        assertEquals("Facturas", TeleDrivePaths.sanitizeSegment("  ../Facturas:*?\n  "))
        assertEquals("Facturas/2026", TeleDrivePaths.joinPath("Facturas/", "2026\\"))
        assertEquals("Facturas/Enero", TeleDrivePaths.normalizePath("Facturas///Enero/"))
        assertEquals(
            "[TD:Facturas/2026] recibo.pdf",
            TeleDrivePaths.buildUploadCaption("Facturas/2026", "recibo.pdf\n"),
        )
        assertEquals("", TeleDrivePaths.buildUploadCaption("", "recibo.pdf"))
        assertEquals(4, TeleDrivePaths.starterPresets.size)

        var now = 50_000L
        val limiter = TeleDriveRateLimiter(clockMs = { now }, jitterMsProvider = { 2_000L })
        assertTrue(limiter.tryAcquire(TeleDriveBucket.CREATE_CHANNEL).allowed)
        // Must enforce 6s spacing between private channel creations.
        assertFalse(limiter.tryAcquire(TeleDriveBucket.CREATE_CHANNEL).allowed)
        now += 6_100L
        assertTrue(limiter.tryAcquire(TeleDriveBucket.CREATE_CHANNEL).allowed)
        now += 6_100L
        assertTrue(limiter.tryAcquire(TeleDriveBucket.CREATE_CHANNEL).allowed)
        now += 6_100L
        assertTrue(limiter.tryAcquire(TeleDriveBucket.CREATE_CHANNEL).allowed)
        now += 6_100L
        // Max 4 per minute cap reached (matches the 4 starter channels).
        assertFalse(limiter.tryAcquire(TeleDriveBucket.CREATE_CHANNEL).allowed)
    }

    @Test
    fun classifiesFilesAndParsesCaptionFolderTags() {
        assertEquals(ExplorerFileCategory.PHOTO, ExplorerFileCategory.classify("captura.webp", "application/octet-stream"))
        assertEquals(ExplorerFileCategory.PHOTO, ExplorerFileCategory.classify("foto.JPG", "image/jpeg"))
        assertEquals(ExplorerFileCategory.VIDEO, ExplorerFileCategory.classify("clip.mkv", "application/octet-stream"))
        assertEquals(ExplorerFileCategory.AUDIO, ExplorerFileCategory.classify("tema.mp3", "audio/mpeg"))
        assertEquals(ExplorerFileCategory.ARCHIVE, ExplorerFileCategory.classify("respaldo.rar", "application/octet-stream"))
        assertEquals(ExplorerFileCategory.ARCHIVE, ExplorerFileCategory.classify("codigo.zip", "application/zip"))
        assertEquals(ExplorerFileCategory.DOCUMENT, ExplorerFileCategory.classify("factura.pdf", "application/pdf"))

        val caption = "[TD:Documentos/Facturas/2026] recibo.pdf"
        assertEquals("Documentos/Facturas/2026", TeleDriveCaptionTags.parseFolderPath(caption))
        assertEquals("recibo.pdf", TeleDriveCaptionTags.stripTag(caption))
        assertEquals("", TeleDriveCaptionTags.parseFolderPath("sin etiqueta"))
    }

    @Test
    fun searchesByNameAndExactExtension() {
        fun item(name: String, folder: String = "") = ExplorerFileItem(
            id = name,
            source = ExplorerSource.TELEDRIVE,
            fileName = name,
            mimeType = "application/octet-stream",
            sizeBytes = 1024L,
            dateMs = 1000L,
            folderPath = folder,
            category = ExplorerFileCategory.classify(name, "application/octet-stream"),
        )

        val jpg = item("vacaciones_playa.JPG")
        val png = item("logo_app.png")
        val mp4 = item("demo_video.mp4")
        val txt = item("notas.txt")
        val exe = item("setup.exe")
        val zip = item("respaldo_2026.zip", folder = "Respaldos")
        val json = item("datos.json")

        assertTrue(TeleDriveSearchMatcher.matches(jpg, ".jpg"))
        assertFalse(TeleDriveSearchMatcher.matches(png, ".jpg"))
        assertTrue(TeleDriveSearchMatcher.matches(png, "*.png"))
        assertTrue(TeleDriveSearchMatcher.matches(mp4, ".mp4"))
        assertTrue(TeleDriveSearchMatcher.matches(txt, ".txt"))
        assertTrue(TeleDriveSearchMatcher.matches(exe, ".exe"))
        assertTrue(TeleDriveSearchMatcher.matches(zip, ".zip"))
        assertTrue(TeleDriveSearchMatcher.matches(jpg, ".jpg .png"))
        assertTrue(TeleDriveSearchMatcher.matches(png, ".jpg .png"))
        assertFalse(TeleDriveSearchMatcher.matches(mp4, ".jpg .png"))
        assertTrue(TeleDriveSearchMatcher.matches(zip, "respaldo .zip"))
        assertFalse(TeleDriveSearchMatcher.matches(zip, "factura .zip"))
        // Strict extension ".js" must NOT match ".json"
        assertFalse(TeleDriveSearchMatcher.matches(json, ".js"))
        assertTrue(TeleDriveSearchMatcher.matches(jpg, "playa"))
    }
}
