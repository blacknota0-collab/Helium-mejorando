package com.example.ui.screens.files

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.data.files.FileManagerEngine
import com.example.data.files.FileSection
import com.example.data.files.FmBookmark
import com.example.data.files.FmClipboard
import com.example.data.files.FmClipboardMode
import com.example.data.files.ManagedEntry
import kotlinx.coroutines.launch

@Composable
internal fun FmItemMenu(d: FmDeps, entry: ManagedEntry) {
    val fmState = d.fmState
    val context = d.context
    val isVirtualRoot = d.isVirtualRoot
    val openEntry = d.openEntry
    val scope = d.scope
    val toast = d.toast
    val uploadToTeleDrive = d.uploadToTeleDrive
    var bookmarks by fmState::bookmarks
    var clipboard by fmState::clipboard
    var compressTargets by fmState::compressTargets
    var currentDirPath by fmState::currentDirPath
    var deleteTargets by fmState::deleteTargets
    var openItemMenuId by fmState::openItemMenuId
    var propertiesTarget by fmState::propertiesTarget
    var refreshTick by fmState::refreshTick
    var renameTarget by fmState::renameTarget
    var section by fmState::section
    val isVmRoot = section == FileSection.APP_STORAGE && currentDirPath.isBlank() && entry.isDirectory
    FileItemOverflowMenu(
        expanded = openItemMenuId == entry.id,
        entry = entry,
        isBookmarked = bookmarks.any { it.path == entry.path },
        isVirtualRoot = isVmRoot,
        onDismiss = { openItemMenuId = null },
        onOpen = { openEntry(entry) },
        onDownloadCloud = { openEntry(entry) },
        onCut = { clipboard = FmClipboard(FmClipboardMode.CUT, listOf(entry)); toast("Cortado: ${entry.name}") },
        onCopy = { clipboard = FmClipboard(FmClipboardMode.COPY, listOf(entry)); toast("Copiado: ${entry.name}") },
        onRename = { renameTarget = entry },
        onToggleEncrypt = {
            scope.launch {
                FileManagerEngine.toggleEncryptFile(context, entry)
                    .onSuccess {
                        toast(if (entry.isEncrypted) "Descifrado: ${it.name}" else "Cifrado: ${it.name}")
                        refreshTick++
                    }
                    .onFailure { toast(it.message ?: "No se pudo cifrar/descifrar.") }
            }
        },
        onCompressZip = { compressTargets = listOf(entry) },
        onExtractZip = {
            scope.launch {
                FileManagerEngine.extractZip(context, entry)
                    .onSuccess { toast("Extraído en ${it.name}"); refreshTick++ }
                    .onFailure { toast(it.message ?: "No se pudo extraer.") }
            }
        },
        onSaveToGallery = {
            scope.launch {
                FileManagerEngine.saveToGallery(context, entry)
                    .onSuccess(toast)
                    .onFailure { toast(it.message ?: "Error al guardar.") }
            }
        },
        onSaveToDownloads = {
            scope.launch {
                FileManagerEngine.saveToDownloads(context, entry)
                    .onSuccess(toast)
                    .onFailure { toast(it.message ?: "Error al guardar.") }
            }
        },
        onUploadToTeleDrive = { uploadToTeleDrive(entry) },
        onShare = {
            FileManagerEngine.shareEntries(context, listOf(entry))
                .onFailure { toast(it.message ?: "No se pudo compartir.") }
        },
        onCopyPath = {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("ruta", entry.path.ifBlank { entry.name }))
            toast("Ruta copiada")
        },
        onToggleBookmark = {
            bookmarks = FileManagerEngine.toggleBookmark(
                context,
                FmBookmark(
                    label = entry.name,
                    path = entry.path,
                    isSaf = entry.safUri != null,
                    isCloud = entry.isCloud,
                    chatId = entry.chatId,
                ),
            )
        },
        onProperties = { propertiesTarget = entry },
        onDelete = { deleteTargets = listOf(entry) },
    )
}
