package com.example.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.docs.ImportedMarkdown
import com.example.data.model.ContactItem
import com.example.data.voice.ReminderParser
import com.example.ui.theme.LocalChatColors
import java.util.Calendar

@Composable
fun ContactOptionsDialog(
    contact: ContactItem,
    onTogglePin: () -> Unit,
    onTag: () -> Unit,
    onEditAgent: () -> Unit,
    onDuplicateAgent: (() -> Unit)? = null,
    onClearMessages: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(contact.name) },
        text = {
            Column {
                ListItem(
                    headlineContent = { Text(if (contact.isPinned) "Quitar fijado" else "Fijar arriba") },
                    modifier = Modifier.clickable { onTogglePin(); onDismiss() },
                )
                ListItem(
                    headlineContent = { Text("Etiqueta") },
                    modifier = Modifier.clickable { onDismiss(); onTag() },
                )
                if (contact.isCustomAgent) {
                    ListItem(
                        headlineContent = { Text("Editar agente") },
                        modifier = Modifier.clickable { onDismiss(); onEditAgent() },
                    )
                }
                if (!contact.isGroup && contact.members.size == 1 && onDuplicateAgent != null) {
                    ListItem(
                        headlineContent = { Text("Duplicar agente") },
                        modifier = Modifier.clickable { onDismiss(); onDuplicateAgent() },
                    )
                }
                ListItem(
                    headlineContent = { Text("Borrar mensajes") },
                    modifier = Modifier.clickable { onClearMessages(); onDismiss() },
                )
                if (contact.isCustomAgent || contact.isGroup) {
                    ListItem(
                        headlineContent = { Text(if (contact.isGroup) "Eliminar grupo" else "Eliminar agente", color = MaterialTheme.colorScheme.error) },
                        modifier = Modifier.clickable { onDelete(); onDismiss() },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

@Composable
fun ReminderDialog(
    contact: ContactItem,
    initialText: String,
    onSendToChat: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initialText) }
    var calendar by remember { mutableStateOf(ReminderParser.parseDateTime(initialText)) }
    val fmt = remember { reminderDateFormatter }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recordatorio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(fmt.format(calendar.time), style = MaterialTheme.typography.titleSmall, color = LocalChatColors.current.accent)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                TimePickerDialog(
                                    context,
                                    { _, h, min ->
                                        calendar = (calendar.clone() as Calendar).apply {
                                            set(y, m, d, h, min)
                                        }
                                    },
                                    calendar.get(Calendar.HOUR_OF_DAY),
                                    calendar.get(Calendar.MINUTE),
                                    true,
                                ).show()
                            },
                            calendar.get(Calendar.YEAR),
                            calendar.get(Calendar.MONTH),
                            calendar.get(Calendar.DAY_OF_MONTH),
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Cambiar fecha y hora") }
                OutlinedButton(
                    onClick = {
                        runCatching { context.startActivity(ReminderParser.calendarIntent(title, calendar)) }
                            .onFailure { Toast.makeText(context, "No se pudo abrir Calendario", Toast.LENGTH_SHORT).show() }
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Crear en Calendario") }
                val diffMs = calendar.timeInMillis - System.currentTimeMillis()
                if (diffMs in 0..86_400_000L) {
                    OutlinedButton(
                        onClick = {
                            runCatching { context.startActivity(ReminderParser.alarmIntent(title, calendar)) }
                                .onFailure { Toast.makeText(context, "No se pudo crear alarma", Toast.LENGTH_SHORT).show() }
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Crear alarma") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSendToChat(title)
                onDismiss()
            }) { Text("Enviar al chat") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun MarkdownImportDialog(
    md: ImportedMarkdown,
    onImportAsAgent: () -> Unit,
    onImportAsSkill: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${md.title} · ${md.body.length} car.") },
        text = { Text("Como agente usa hasta 4000 caracteres; como skill compartida, hasta 600. No se ejecuta código.") },
        confirmButton = {
            TextButton(onClick = onImportAsAgent) { Text("Como agente") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onImportAsSkill) { Text("Como skill") }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
    )
}
