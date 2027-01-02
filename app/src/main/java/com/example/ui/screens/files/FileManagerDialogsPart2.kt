package com.example.ui.screens.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.files.FileManagerEngine
import com.example.data.files.FmSortField
import com.example.data.files.ManagedEntry
import com.example.data.teledrive.TeleDriveValidators
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FmSortMenu(
    expanded: Boolean,
    sortField: FmSortField,
    sortAscending: Boolean,
    isGrid: Boolean,
    onDismiss: () -> Unit,
    onPickSort: (FmSortField) -> Unit,
    onToggleAscending: () -> Unit,
    onToggleGrid: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        FmSortField.entries.forEach { field ->
            DropdownMenuItem(
                text = { Text(field.label) },
                leadingIcon = {
                    RadioButton(selected = field == sortField, onClick = null)
                },
                onClick = {
                    if (field == sortField) onToggleAscending() else onPickSort(field)
                    onDismiss()
                },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(if (sortAscending) "Orden: Ascendente ↑" else "Orden: Descendente ↓") },
            onClick = { onToggleAscending(); onDismiss() },
        )
        DropdownMenuItem(
            text = { Text(if (isGrid) "Vista de lista" else "Vista de cuadrícula") },
            leadingIcon = {
                Icon(
                    imageVector = if (isGrid) Icons.Outlined.ViewList else Icons.Outlined.GridView,
                    contentDescription = null,
                )
            },
            onClick = { onToggleGrid(); onDismiss() },
        )
    }
}

@Composable
fun FmTextInputDialog(
    title: String,
    label: String,
    initialValue: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                enabled = text.trim().isNotEmpty(),
                onClick = { onConfirm(text.trim()) },
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
fun FmDeleteConfirmDialog(
    count: Int,
    sampleName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "¿Eliminar «$sampleName»?" else "¿Eliminar $count elementos?") },
        text = {
            Text(
                text = "Esta acción elimina los elementos seleccionados de forma permanente.",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                onClick = onConfirm,
            ) {
                Text("Eliminar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
fun FmPropertiesDialog(
    entry: ManagedEntry,
    onDismiss: () -> Unit,
) {
    var sha256 by remember(entry.path) { mutableStateOf<String?>(null) }
    LaunchedEffect(entry.path) {
        if (!entry.isDirectory && !entry.isCloud && entry.safUri == null && entry.path.isNotBlank()) {
            sha256 = FileManagerEngine.computeSha256(File(entry.path))
        }
    }
    val fmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Propiedades") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PropRow("Nombre", entry.name)
                PropRow("Tipo", if (entry.isDirectory) "Carpeta" else entry.mimeType)
                PropRow(
                    "Tamaño",
                    if (entry.isDirectory) "${entry.childCount} elemento(s)" else TeleDriveValidators.formatBytes(entry.sizeBytes),
                )
                if (entry.dateMs > 0L) {
                    PropRow("Modificado", fmt.format(Date(entry.dateMs)))
                }
                if (entry.originLabel.isNotBlank()) {
                    PropRow("Origen", entry.originLabel)
                }
                if (entry.isEncrypted) {
                    PropRow("Seguridad", "Cifrado AES-256-GCM (Keystore)")
                }
                if (!entry.isDirectory && entry.isCloud) {
                    PropRow("Estado", if (entry.isDownloaded) "Descargado localmente" else "Solo en la nube")
                }
                PropRow("Ruta", entry.path.ifBlank { "TeleDrive" })
                if (sha256 != null) {
                    PropRow("SHA-256", sha256.orEmpty())
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        },
    )
}

@Composable
internal fun PropRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
        )
    }
}
