package com.example.ui.screens.files

import android.graphics.drawable.Icon
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.files.FileManagerEngine
import com.example.data.files.FmClipboard
import com.example.data.files.FmClipboardMode

@Composable
internal fun FmSelectionBar(d: FmDeps) {
    val fmState = d.fmState
    val context = d.context
    val displayedEntries = d.displayedEntries
    val toast = d.toast
    var clipboard by fmState::clipboard
    var compressTargets by fmState::compressTargets
    var deleteTargets by fmState::deleteTargets
    var selectedIds by fmState::selectedIds
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { selectedIds = emptySet() }) {
            Icon(Icons.Outlined.Close, contentDescription = "Cancelar selección")
        }
        Text(
            text = "${selectedIds.size}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        val chosen = displayedEntries.filter { it.id in selectedIds }
        val hasLocalFiles = chosen.any { !it.isDirectory && !it.isCloud }
        if (hasLocalFiles) {
            IconButton(
                onClick = {
                    d.uploadBatchToTeleDrive(chosen)
                    selectedIds = emptySet()
                },
                modifier = Modifier.testTag("fm_selection_upload_cloud"),
            ) {
                Icon(
                    Icons.Outlined.CloudUpload,
                    contentDescription = "Subir a la nube",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        IconButton(onClick = {
            clipboard = FmClipboard(FmClipboardMode.CUT, chosen)
            selectedIds = emptySet()
            toast("${chosen.size} cortado(s)")
        }) { Icon(Icons.Outlined.ContentCut, contentDescription = "Cortar") }
        IconButton(onClick = {
            clipboard = FmClipboard(FmClipboardMode.COPY, chosen)
            selectedIds = emptySet()
            toast("${chosen.size} copiado(s)")
        }) { Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar") }
        IconButton(onClick = {
            compressTargets = chosen
            selectedIds = emptySet()
        }) { Icon(Icons.Outlined.FolderZip, contentDescription = "Comprimir") }
        IconButton(onClick = {
            FileManagerEngine.shareEntries(context, chosen)
                .onFailure { toast(it.message ?: "No se pudo compartir.") }
        }) { Icon(Icons.Outlined.Share, contentDescription = "Compartir") }
        IconButton(onClick = {
            deleteTargets = chosen
            selectedIds = emptySet()
        }) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = "Eliminar",
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}
