package com.example.ui.screens.teledrive


import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.teledrive.TdAuthState
import com.example.data.teledrive.TdLibStatusSnapshot
import com.example.data.teledrive.TeleDriveFolderEntity
import com.example.data.teledrive.TeleDriveUploadJobEntity
import com.example.data.teledrive.TeleDriveUploadStatus
import com.example.data.teledrive.TeleDriveVirtualFolderEntity
import com.example.ui.theme.LocalChatColors

@Composable
internal fun TeleDriveCloudQueueTab(
    tdStatus: TdLibStatusSnapshot,
    folders: List<TeleDriveFolderEntity>,
    virtualFolders: List<TeleDriveVirtualFolderEntity>,
    isProvisioning: Boolean,
    structureFeedback: String?,
    hasCredentials: Boolean,
    dbKeyFingerprint: String,
    tdFeedback: String?,
    rateAllowed: Int,
    rateThrottled: Int,
    floodHits: Int,
    globalPauseSec: Long,
    stagingStatus: String?,
    uploadVideosAsDocument: Boolean,
    jobs: List<TeleDriveUploadJobEntity>,
    onToggleVideosAsDocument: (Boolean) -> Unit,
    onStartTdLib: () -> Unit,
    onSubmitPhone: (String) -> Unit,
    onSubmitCode: (String) -> Unit,
    onSubmitPassword: (String) -> Unit,
    onRefreshFolders: () -> Unit,
    onSelectFolder: (TeleDriveFolderEntity) -> Unit,
    onSelectVirtualPath: (String) -> Unit,
    onCreateChannel: (String) -> Unit,
    onCreateVirtualFolder: (String) -> Unit,
    onDeleteVirtualFolder: (TeleDriveVirtualFolderEntity) -> Unit,
    onCreateStarterStructure: () -> Unit,
    onStartUploadQueue: () -> Unit,
    onLogOut: () -> Unit,
    onStageFiles: () -> Unit,
    onCleanupStaging: () -> Unit,
    onRetryJob: (TeleDriveUploadJobEntity) -> Unit,
    onRetryAllFailed: () -> Unit,
    onClearCompleted: () -> Unit,
    onDeleteJob: (TeleDriveUploadJobEntity) -> Unit,
) {
    val extra = LocalChatColors.current

    val pendingCount = remember(jobs) {
        jobs.count { it.status == TeleDriveUploadStatus.PENDING.name || it.status == TeleDriveUploadStatus.UPLOADING.name }
    }
    val completedCount = remember(jobs) {
        jobs.count { it.status == TeleDriveUploadStatus.COMPLETED.name }
    }
    val failedCount = remember(jobs) {
        jobs.count {
            it.status == TeleDriveUploadStatus.FAILED.name ||
                it.status == TeleDriveUploadStatus.PAUSED_FLOOD_WAIT.name ||
                it.status == TeleDriveUploadStatus.PAUSED_TIMEOUT.name
        }
    }

    TeleDriveAuthCard(
        tdStatus = tdStatus,
        folders = folders,
        hasCredentials = hasCredentials,
        dbKeyFingerprint = dbKeyFingerprint,
        actionFeedback = tdFeedback,
        onStartTdLib = onStartTdLib,
        onSubmitPhone = onSubmitPhone,
        onSubmitCode = onSubmitCode,
        onSubmitPassword = onSubmitPassword,
        onRefreshFolders = onRefreshFolders,
        onSelectFolder = onSelectFolder,
        onStartUploadQueue = onStartUploadQueue,
        onLogOut = onLogOut,
    )

    if (tdStatus.authState == TdAuthState.READY) {
        TeleDriveStructureSection(
            tdStatus = tdStatus,
            virtualFolders = virtualFolders,
            isProvisioning = isProvisioning,
            structureFeedback = structureFeedback,
            onSelectVirtualPath = onSelectVirtualPath,
            onCreateChannel = onCreateChannel,
            onCreateVirtualFolder = onCreateVirtualFolder,
            onDeleteVirtualFolder = onDeleteVirtualFolder,
            onCreateStarterStructure = onCreateStarterStructure,
        )
    }

    // Upload mode card for lossless video & universal format reliability
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extra.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Subir videos como Documento",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Sin compresión y 100% compatible con .mp4/.mkv/.mov. Además hay respaldo automático a Documento si Telegram rechaza un video.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = uploadVideosAsDocument,
                onCheckedChange = onToggleVideosAsDocument,
                modifier = Modifier.testTag("teledrive_video_as_doc_switch"),
            )
        }
    }

    // Anti-FLOOD_WAIT monitor
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extra.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Monitor anti-FLOOD_WAIT", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Permitidas: $rateAllowed · Espaciadas/frenadas: $rateThrottled · FLOOD_WAIT: $floodHits" +
                    if (globalPauseSec > 0L) " · Pausa global: ${globalPauseSec}s" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (globalPauseSec > 0L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // Primary staging & queue controls
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = onStageFiles,
            modifier = Modifier.weight(1f).testTag("teledrive_stage_file_button"),
        ) {
            Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Elegir archivos", maxLines = 1)
        }
        OutlinedButton(
            onClick = onCleanupStaging,
            modifier = Modifier.testTag("teledrive_clean_cache_button"),
        ) {
            Icon(Icons.Outlined.CleaningServices, contentDescription = "Limpiar temporales", modifier = Modifier.size(18.dp))
        }
    }

    if (!stagingStatus.isNullOrBlank()) {
        Text(stagingStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }

    // Queue summary metrics
    if (jobs.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            QueueStatPill(label = "Pendientes", value = pendingCount, modifier = Modifier.weight(1f))
            QueueStatPill(label = "Subidos", value = completedCount, modifier = Modifier.weight(1f))
            QueueStatPill(
                label = "Con error",
                value = failedCount,
                highlightError = failedCount > 0,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (pendingCount > 0 && tdStatus.authState == TdAuthState.READY) {
                Button(
                    onClick = onStartUploadQueue,
                    modifier = Modifier.weight(1f).testTag("teledrive_start_queue_button"),
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Subir cola", maxLines = 1)
                }
            }
            if (failedCount > 0) {
                OutlinedButton(
                    onClick = onRetryAllFailed,
                    modifier = Modifier.testTag("teledrive_retry_all_button"),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reintentar", maxLines = 1)
                }
            }
            if (completedCount > 0) {
                TextButton(
                    onClick = onClearCompleted,
                    modifier = Modifier.testTag("teledrive_clear_completed_button"),
                ) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Limpiar", maxLines = 1)
                }
            }
        }
    }

    Text("Cola FIFO segura (${jobs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    if (jobs.isEmpty()) {
        Text(
            "Todavía no hay archivos preparados. Puedes seleccionar varios a la vez (.mp4, .mp3, imágenes, .zip, .rar, .docx, .pdf, .txt, .kt, etc.). Se copian por bloques de 8 KB sin llenar la RAM y se calcula su huella SHA-256.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        jobs.forEach { job ->
            QueueJobCard(
                job = job,
                borderColor = extra.border,
                onRetry = { onRetryJob(job) },
                onDelete = { onDeleteJob(job) },
            )
        }
    }
}
