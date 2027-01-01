package com.example.ui.screens.chat

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.ui.viewmodel.ChatRole
import com.example.ui.viewmodel.EcosystemChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportedChatTxt(
    val file: File,
    val fileName: String,
    val content: String,
)

interface TeleDriveTxtUploader {
    fun uploadChatTxt(
        exported: ExportedChatTxt,
        folderName: String = "Chats Locales",
        onResult: (Result<String>) -> Unit,
    )

    suspend fun uploadChatTxtSuspend(
        exported: ExportedChatTxt,
        folderName: String = "Chats Locales",
    ): Result<String>
}

object ChatTxtShareHelper {

    private const val EXPORTS_DIR = "exports"

    fun formatConversationAsTxt(
        sessionTitle: String,
        messages: List<EcosystemChatMessage>,
    ): String = buildString {
        val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
        appendLine("====================================================")
        appendLine("Chat Local · $sessionTitle")
        appendLine("Exportado: ${dateFmt.format(Date())}")
        appendLine("====================================================")
        appendLine()
        messages.forEach { msg ->
            val roleLabel = when (msg.role) {
                ChatRole.USER -> "TÚ"
                ChatRole.ASSISTANT -> "IA LOCAL"
                ChatRole.SYSTEM -> "SISTEMA"
            }
            val stamp = if (msg.timestampMs > 0L) dateFmt.format(Date(msg.timestampMs)) else ""
            appendLine("[$roleLabel${if (stamp.isNotBlank()) " · $stamp" else ""}]")
            msg.attachment?.let { att ->
                appendLine("Adjunto: ${att.fileName}${if (att.truncated) " (recortado)" else ""}")
            }
            appendLine(msg.text.ifBlank { if (msg.isError) "(Error de generación)" else "" })
            appendLine()
        }
    }

    fun buildExportFileName(prefix: String = "chat_local"): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safePrefix = prefix.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9_-]+"), "_")
            .trim('_')
            .ifBlank { "chat_local" }
        return "${safePrefix}_${stamp}.txt"
    }

    suspend fun writeChatTxtToCache(
        context: Context,
        messages: List<EcosystemChatMessage>,
        sessionTitle: String = "Análisis de archivos",
        fileName: String = buildExportFileName(),
    ): Result<ExportedChatTxt> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.applicationContext.cacheDir, EXPORTS_DIR).apply { mkdirs() }
            val safeName = if (fileName.endsWith(".txt", ignoreCase = true)) fileName else "$fileName.txt"
            val outFile = File(dir, safeName)
            val content = formatConversationAsTxt(sessionTitle, messages)
            outFile.writeText(content, Charsets.UTF_8)
            ExportedChatTxt(
                file = outFile,
                fileName = safeName,
                content = content,
            )
        }
    }

    fun shareTxtFileWithChooser(
        context: Context,
        exported: ExportedChatTxt,
    ): Result<Unit> = runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            exported.file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, exported.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Compartir conversación (.txt)").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
