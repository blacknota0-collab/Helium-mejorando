package com.example

import com.example.data.teledrive.db.DriveConverters
import com.example.data.teledrive.db.DriveSyncStatus
import com.example.data.teledrive.sync.FloodWaitException
import com.example.data.teledrive.sync.UploadWorker
import com.example.ui.screens.chat.ChatTxtShareHelper
import com.example.ui.viewmodel.AttachedFileContext
import com.example.ui.viewmodel.ChatRole
import com.example.ui.viewmodel.EcosystemChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EcosystemUnitTest {

    @Test
    fun driveConvertersRoundTripAndFallback() {
        val conv = DriveConverters()
        DriveSyncStatus.entries.forEach { status ->
            assertEquals(status, conv.toSyncStatus(conv.fromSyncStatus(status)))
        }
        assertEquals(DriveSyncStatus.LOCAL_ONLY, conv.toSyncStatus("UNKNOWN_STATE"))
    }

    @Test
    fun floodWaitParserExtractsSeconds() {
        assertEquals(42L, UploadWorker.parseFloodWaitSeconds("FLOOD_WAIT_42"))
        assertEquals(15L, UploadWorker.parseFloodWaitSeconds("Error: flood_wait: 15 seconds"))
        assertEquals(120L, UploadWorker.parseFloodWaitSeconds("FLOOD_WAIT 120"))
        assertNull(UploadWorker.parseFloodWaitSeconds("Network timeout"))
        assertEquals(77L, UploadWorker.extractFloodWaitSeconds(FloodWaitException(77L)))
    }

    @Test
    fun chatTxtFormatterIncludesAttachmentAndRoles() {
        val msgs = listOf(
            EcosystemChatMessage(
                id = "1",
                role = ChatRole.USER,
                text = "Resume este archivo",
                attachment = AttachedFileContext("notas.kt", "fun main() {}", truncated = true),
                timestampMs = 1_700_000_000_000L,
            ),
            EcosystemChatMessage(
                id = "2",
                role = ChatRole.ASSISTANT,
                text = "Es un punto de entrada en Kotlin.",
                timestampMs = 1_700_000_005_000L,
            ),
        )
        val txt = ChatTxtShareHelper.formatConversationAsTxt("Prueba", msgs)
        assertTrue(txt.contains("notas.kt (recortado)"))
        assertTrue(txt.contains("[TÚ"))
        assertTrue(txt.contains("[IA LOCAL"))
        assertTrue(txt.contains("Es un punto de entrada en Kotlin."))
        assertTrue(ChatTxtShareHelper.buildExportFileName("Análisis Kotlin").endsWith(".txt"))
    }
}
