package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.docs.StudyPrompts
import com.example.data.model.DocumentInfo

@Composable
fun StudyDocsDialog(
    documents: List<DocumentInfo>,
    initialSelection: Set<String>,
    initialMix: Boolean,
    initialFrom: Int,
    initialTo: Int,
    onDismiss: () -> Unit,
    onSave: (Set<String>, Boolean, Int, Int, String?) -> Unit,
) {
    // Set de nombres válidos memoizado: evita recrearlo en "Todos" y en el filtro inicial.
    val validNames = remember(documents) { documents.map { it.name }.toSet() }
    var selected by remember {
        mutableStateOf(initialSelection.filter { it in validNames }.toSet())
    }
    var mix by remember { mutableStateOf(initialMix) }
    var from by remember { mutableStateOf(if (initialFrom > 0) initialFrom.toString() else "") }
    var to by remember { mutableStateOf(if (initialTo > 0) initialTo.toString() else "") }

    fun save(prompt: String?) =
        onSave(selected, mix, from.toIntOrNull() ?: 0, to.toIntOrNull() ?: 0, prompt)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Documentos de estudio") },
        text = {
            if (documents.isEmpty()) {
                Text("Primero añade documentos en Biblioteca.")
            } else {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        if (selected.isEmpty()) "Sin marcar: se usan todos" else "${selected.size} seleccionado(s)",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Row {
                        TextButton(onClick = { selected = validNames }) { Text("Todos") }
                        TextButton(onClick = { selected = emptySet() }) { Text("Ninguno") }
                    }
                    // LazyColumn dentro del diálogo: virtualiza la lista para no crear
                    // cientos de Checkbox de golpe. Altura máxima limitada.
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                    ) {
                        items(
                            items = documents,
                            key = { it.name },
                        ) { doc ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .toggleable(value = doc.name in selected) { checked ->
                                        selected = if (checked) selected + doc.name else selected - doc.name
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Checkbox(checked = doc.name in selected, onCheckedChange = null)
                                Text(doc.name)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = mix) { mix = it },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Switch(checked = mix, onCheckedChange = null)
                        Text(if (mix) "Combinar documentos" else "Un documento por respuesta (no mezclar)")
                    }
                    if (selected.size == 1) {
                        Text("Páginas (solo PDF importados; vacío = todas)", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = from,
                                onValueChange = { from = it.filter(Char::isDigit).take(5) },
                                label = { Text("Desde") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = to,
                                onValueChange = { to = it.filter(Char::isDigit).take(5) },
                                label = { Text("Hasta") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    TextButton(onClick = { save(StudyPrompts.SUMMARY) }) { Text("Resumir") }
                    TextButton(onClick = { save(StudyPrompts.QUESTIONS) }) { Text("Preguntas de repaso") }
                    if (selected.size >= 2) {
                        TextButton(onClick = { save(StudyPrompts.COMPARE) }) { Text("Comparar") }
                    }
                }
            }
        },
        confirmButton = {
            if (documents.isNotEmpty()) {
                TextButton(onClick = { save(null) }) { Text("Guardar") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}