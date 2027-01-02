package com.example.ui.screens.imagestudio

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.image.QueuedImageJob
import com.example.ui.theme.LocalChatColors

@Composable
internal fun PendingQueueCard(
    queue: List<QueuedImageJob>,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    val extra = LocalChatColors.current
    // Memoizamos el take(5): antes se creaba una lista nueva en cada recomposición.
    val previewJobs = remember(queue) { queue.take(5) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extra.border, RoundedCornerShape(16.dp)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Cola pendiente (${queue.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
                AssistChip(onClick = onClear, label = { Text("Vaciar") })
            }
            previewJobs.forEach { job ->
                key(job.id) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                job.label.ifBlank { job.modelName },
                                style = MaterialTheme.typography.labelMedium,
                                color = extra.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                job.prompt,
                                style = MaterialTheme.typography.labelSmall,
                                color = extra.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onRemove(job.id) }) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = "Quitar de la cola",
                                modifier = Modifier.size(18.dp),
                                tint = extra.mutedText,
                            )
                        }
                    }
                }
            }
            if (queue.size > 5) {
                Text("… y ${queue.size - 5} tareas más", style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
            }
        }
    }
}
