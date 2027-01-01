package com.example

import com.example.data.ai.cloud.CloudAiAgents
import com.example.data.ai.cloud.CloudAiProvider
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.ExplorerSource
import com.example.data.teledrive.TeleDriveFileDedup
import com.example.ui.screens.media.NeriPlayerPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeleDriveAndMediaUpdatesTest {

    @Test
    fun deduplicateCollapsesLegacyUuidPrefixAndKeepsBestMetadata() {
        val placeholder = ExplorerFileItem(
            id = "up_100_abc",
            source = ExplorerSource.TELEDRIVE,
            chatId = 100L,
            messageId = 0L,
            fileId = 0,
            fileName = "Por Sus Besos - Tito Double P.mp3",
            mimeType = "audio/mpeg",
            sizeBytes = 7_450_112L,
            dateMs = 1_000L,
            category = ExplorerFileCategory.AUDIO,
            localPath = "",
            isDownloaded = false,
            folderPath = "Música",
        )
        val tdlibLegacy = ExplorerFileItem(
            id = "td_100_55",
            source = ExplorerSource.TELEDRIVE,
            chatId = 100L,
            messageId = 55L,
            fileId = 9001,
            fileName = "1212b744_Por_Sus_Besos_-_Tito_Double_P.mp3",
            mimeType = "audio/mpeg",
            sizeBytes = 7_450_112L,
            dateMs = 2_000L,
            category = ExplorerFileCategory.AUDIO,
            localPath = "/data/user/0/com.example/files/td/song.mp3",
            isDownloaded = true,
            folderPath = "",
        )

        val result = TeleDriveFileDedup.deduplicate(listOf(placeholder, tdlibLegacy))
        assertEquals(1, result.size)
        val merged = result.single()
        assertEquals("Por Sus Besos - Tito Double P.mp3", merged.fileName)
        assertTrue(merged.isDownloaded)
        assertEquals(9001, merged.fileId)
        assertEquals("/data/user/0/com.example/files/td/song.mp3", merged.localPath)
        assertEquals("Música", merged.folderPath)
        assertEquals(2_000L, merged.dateMs)
    }

    @Test
    fun deduplicateKeepsDifferentSizeOrChatFilesSeparate() {
        val a = ExplorerFileItem(
            id = "td_1_1",
            source = ExplorerSource.TELEDRIVE,
            chatId = 1L,
            fileId = 1,
            fileName = "clip.mp4",
            mimeType = "video/mp4",
            sizeBytes = 1000L,
            dateMs = 1L,
            category = ExplorerFileCategory.VIDEO,
        )
        val b = a.copy(id = "td_2_1", chatId = 2L)
        val c = a.copy(id = "td_1_2", sizeBytes = 2000L)

        val result = TeleDriveFileDedup.deduplicate(listOf(a, b, c))
        assertEquals(3, result.size)
    }

    @Test
    fun legacyPrefixDetectionAndCleaning() {
        assertTrue(TeleDriveFileDedup.hasLegacyUuidPrefix("a903e0d7_FUERZA_REGIDA.mp3"))
        assertFalse(TeleDriveFileDedup.hasLegacyUuidPrefix("FUERZA REGIDA.mp3"))
        assertEquals(
            "FUERZA_REGIDA.mp3",
            TeleDriveFileDedup.cleanDisplayName("a903e0d7_FUERZA_REGIDA.mp3"),
        )
    }

    @Test
    fun cloudAiAgentsCoversAllProvidersAndMentionTargeting() {
        assertEquals(CloudAiProvider.entries.size, CloudAiAgents.specs.size)
        assertEquals(
            CloudAiProvider.entries.toSet(),
            CloudAiAgents.specs.map { it.provider }.toSet(),
        )
        assertEquals(
            listOf(CloudAiProvider.GEMINI),
            CloudAiAgents.selectTargetsForGroupMessage("Hola @gemini resume esto"),
        )
        assertEquals(
            listOf(CloudAiProvider.GROQ, CloudAiProvider.MISTRAL),
            CloudAiAgents.selectTargetsForGroupMessage("Comparen @groq y @mistral"),
        )
        assertEquals(
            CloudAiAgents.specs.size,
            CloudAiAgents.selectTargetsForGroupMessage("Pregunta para todos sin mención").size,
        )
    }

    @Test
    fun neriPlayerParsesLrcAndArtistTitle() {
        val (artist, title) = NeriPlayerPrefs.parseArtistAndTitle(
            "Fuerza_Regida - Tu_Sancho.mp3",
            "App local",
        )
        assertEquals("Fuerza Regida", artist)
        assertEquals("Tu Sancho", title)

        val (fallbackArtist, singleTitle) = NeriPlayerPrefs.parseArtistAndTitle(
            "Instrumental_Beat.flac",
            "TeleDrive",
        )
        assertEquals("TeleDrive", fallbackArtist)
        assertEquals("Instrumental Beat", singleTitle)

        val lrc = """
            [01:12.50]Segunda línea
            [00:05.2]Primera línea
            [invalida]Ignorar
            [00:20.00]   
        """.trimIndent()
        val parsed = NeriPlayerPrefs.parseLrc(lrc)
        assertEquals(2, parsed.size)
        assertEquals(5_200L, parsed[0].timeMs)
        assertEquals("Primera línea", parsed[0].text)
        assertEquals(72_500L, parsed[1].timeMs)
        assertEquals("Segunda línea", parsed[1].text)
        assertEquals("1:12", NeriPlayerPrefs.formatDuration(72_500L))
    }
}
