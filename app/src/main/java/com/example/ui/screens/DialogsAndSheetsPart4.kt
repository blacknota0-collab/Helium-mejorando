package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.util.AppUtils
import com.example.ui.theme.LocalChatColors

@Composable
fun PdfImportModeDialog(
    displayName: String,
    sizeBytes: Long,
    totalPages: Int,
    onSelectMode: (com.example.data.model.PdfImportMode, Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val extra = LocalChatColors.current
    val safeTotal = totalPages.coerceAtLeast(1)
    val sizeLabel = if (sizeBytes > 0L) " · ${AppUtils.formatBytes(sizeBytes)}" else ""
    // Keys baratos: length del nombre en vez del string completo.
    var startText by remember(displayName.length, safeTotal) { mutableStateOf("1") }
    var endText by remember(displayName.length, safeTotal) { mutableStateOf(safeTotal.toString()) }

    val parsedStart = if (startText.isBlank()) 1 else startText.toIntOrNull()
    val parsedEnd = if (endText.isBlank()) safeTotal else endText.toIntOrNull()
    val rangeError = when {
        parsedStart == null || parsedEnd == null -> "Ingresa números de página válidos."
        parsedStart < 1 || parsedEnd > safeTotal -> "El rango debe estar entre 1 y $safeTotal."
        parsedStart > parsedEnd -> "La página inicial no puede ser mayor que la final."
        else -> null
    }
    val rangeValid = rangeError == null && parsedStart != null && parsedEnd != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Importar PDF a Markdown") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "$displayName · $safeTotal ${if (safeTotal == 1) "pág." else "págs."}$sizeLabel",
                    style = MaterialTheme.typography.labelLarge,
                    color = extra.accent,
                )
                Text(
                    text = "Escritura directa a disco: soporta libros largos (+1,000 págs.) con mínimo uso de RAM.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )
                if (safeTotal > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = startText,
                            onValueChange = { startText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Página inicial") },
                            singleLine = true,
                            isError = rangeError != null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_import_start_page_input"),
                        )
                        OutlinedTextField(
                            value = endText,
                            onValueChange = { endText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Página final") },
                            singleLine = true,
                            isError = rangeError != null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_import_end_page_input"),
                        )
                    }
                    if (rangeError != null) {
                        Text(
                            text = rangeError,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else if (parsedStart != null && parsedEnd != null && (parsedStart > 1 || parsedEnd < safeTotal)) {
                        Text(
                            text = "Se importarán ${parsedEnd - parsedStart + 1} páginas ($parsedStart–$parsedEnd).",
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.accent,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (rangeValid) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, extra.border, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = rangeValid) {
                            onSelectMode(
                                com.example.data.model.PdfImportMode.TEXT_ONLY,
                                parsedStart ?: 1,
                                parsedEnd ?: safeTotal,
                            )
                        }
                        .testTag("pdf_import_text_only_option"),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Solo texto (Mínimo peso)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Extrae únicamente el texto con ML Kit OCR al archivo .md.",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.mutedText,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (rangeValid) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, extra.border, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = rangeValid) {
                            onSelectMode(
                                com.example.data.model.PdfImportMode.TEXT_AND_FIGURES,
                                parsedStart ?: 1,
                                parsedEnd ?: safeTotal,
                            )
                        }
                        .testTag("pdf_import_text_and_figures_option"),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Texto + dibujos ultra livianos",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Detecta zonas visuales (>20%), nombra figuras por su pie de foto y guarda WebP 70%.",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.mutedText,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
