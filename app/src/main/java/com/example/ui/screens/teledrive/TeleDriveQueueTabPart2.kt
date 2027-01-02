package com.example.ui.screens.teledrive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.teledrive.TeleDriveMimeCatalog
import com.example.data.teledrive.TeleDriveUploadJobEntity
import com.example.data.teledrive.TeleDriveUploadStatus
import com.example.data.teledrive.TeleDriveValidators

@Composable
internal fun QueueStatPill(
    label: String,
    value: Int,
    highlightError: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (highlightError) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (highlightError) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlightError) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun QueueJobCard(
    job: TeleDriveUploadJobEntity,
    borderColor: androidx.compose.ui.graphics.Color,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    val badge = remember(job.displayName, job.mimeType) {
        TeleDriveMimeCatalog.badgeLabel(job.displayName, job.mimeType)
    }
    val statusLabel = when (job.status) {
        TeleDriveUploadStatus.PENDING.name -> "En espera"
        TeleDriveUploadStatus.UPLOADING.name -> "Subiendo (${job.progressPercent}%)"
        TeleDriveUploadStatus.COMPLETED.name -> "Subido"
        TeleDriveUploadStatus.FAILED.name -> "Error"
        TeleDriveUploadStatus.PAUSED_FLOOD_WAIT.name -> "Pausa anti-baneo"
        TeleDriveUploadStatus.PAUSED_TIMEOUT.name -> "Pausa (límite 6h)"
        TeleDriveUploadStatus.CANCELLED.name -> "Cancelado"
        else -> job.status
    }
    val isRetryable = job.status == TeleDriveUploadStatus.FAILED.name ||
        job.status == TeleDriveUploadStatus.PAUSED_FLOOD_WAIT.name ||
        job.status == TeleDriveUploadStatus.PAUSED_TIMEOUT.name

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth().testTag("teledrive_job_${job.id}"),
    ) {
        Column {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (job.isDangerousExtension) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (job.isDangerousExtension) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (job.isDangerousExtension) {
                            Icon(
                                Icons.Outlined.WarningAmber,
                                contentDescription = "Archivo de riesgo",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            job.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        "${TeleDriveValidators.formatBytes(job.sizeBytes)} · SHA-256 ${job.sha256.take(8)}… · $statusLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (job.status == TeleDriveUploadStatus.COMPLETED.name) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (job.targetFolderPath.isNotBlank()) {
                        Text(
                            "Destino: ${job.targetFolderPath}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (job.errorMessage.isNotBlank()) {
                        Text(
                            job.errorMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (isRetryable) {
                    IconButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("teledrive_retry_job_${job.id}"),
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Reintentar subida")
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Quitar de la cola")
                }
            }
            if (job.status == TeleDriveUploadStatus.UPLOADING.name) {
                LinearProgressIndicator(
                    progress = { job.progressPercent / 100f },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                )
            }
        }
    }
}
