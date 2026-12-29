package com.example.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.docs.ImportedMarkdown
import com.example.data.model.Agent
import com.example.data.model.ContactItem
import com.example.data.model.ModelMode
import com.example.data.model.TextProcessing
import com.example.data.util.AppUtils
import com.example.data.voice.ReminderParser
import com.example.ui.theme.AvatarSwatches
import com.example.ui.theme.LocalChatColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val agentEmojis = listOf("", "🤖", "🔎", "💻", "✅", "🎨", "📚", "🩺", "⚖️", "🍳", "💡", "🧠", "✍️")

// Memoizado a nivel de archivo: evita crear un SimpleDateFormat por composición.
private val reminderDateFormatter: SimpleDateFormat
    get() = SimpleDateFormat("EEEE d 'de' MMMM, HH:mm", Locale.forLanguageTag("es"))

// Límite blando de instrucciones para evitar textos gigantes en RAM/estado.
private const val MAX_INSTRUCTIONS_CHARS = 8000
private const val MAX_NAME_CHARS = 80

@Composable
fun AgentEditorDialog(
    initialAgent: Agent?,
    onSave: (Agent, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val isEdit = initialAgent != null
    var name by remember { mutableStateOf(initialAgent?.name.orEmpty()) }
    var instructions by remember { mutableStateOf(initialAgent?.instructions.orEmpty()) }
    var temp by remember { mutableDoubleStateOf(initialAgent?.temperature ?: 0.7) }
    var colorIdx by remember { mutableIntStateOf(initialAgent?.colorIndex ?: 0) }
    var emoji by remember { mutableStateOf(initialAgent?.avatarEmoji.orEmpty()) }
    var modelMode by remember { mutableStateOf(initialAgent?.modelMode ?: ModelMode.AUTO) }

    val tempLabel = when {
        temp <= 0.25 -> "Rígido"
        temp <= 0.55 -> "Preciso"
        temp <= 0.95 -> "Equilibrado"
        else -> "Creativo"
    }

    // Solo estimamos tokens si el texto es razonable; textos gigantes se omiten para no bloquear UI.
    val tokenEstimate by remember {
        derivedStateOf {
            if (instructions.length > MAX_INSTRUCTIONS_CHARS) -1
            else TextProcessing.estimateTokens(instructions)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEdit) "Editar agente" else "Nuevo agente") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= MAX_NAME_CHARS) name = it },
                    label = { Text("Nombre") },
                    enabled = !isEdit,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { if (it.length <= MAX_INSTRUCTIONS_CHARS) instructions = it },
                    label = { Text("Instrucciones del sistema") },
                    supportingText = {
                        if (tokenEstimate >= 0) {
                            Text("≈ $tokenEstimate tokens de sistema${if (tokenEstimate > 350) " (alto: consume contexto)" else ""}")
                        } else {
                            Text("Texto muy largo (${instructions.length} car.) — reduce para estimar tokens")
                        }
                    },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Temperatura ${"%.1f".format(temp)} · $tempLabel", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = temp.toFloat(),
                    onValueChange = { temp = (it * 10).toInt() / 10.0 },
                    valueRange = 0f..1.5f,
                )
                Text("Avatar", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    agentEmojis.forEach { item ->
                        key(item) {
                            FilterChip(
                                selected = emoji == item,
                                onClick = { emoji = item },
                                label = { Text(if (item.isEmpty()) "A" else item, fontSize = 16.sp) },
                            )
                        }
                    }
                }
                Text("Color", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AvatarSwatches.forEachIndexed { idx, color ->
                        val active = colorIdx == idx
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(if (active) 2.5.dp else 0.dp, if (active) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                                .clickable { colorIdx = idx },
                        )
                    }
                }
                Text("Modelo preferido", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ModelMode.entries.forEach { mode ->
                        key(mode) {
                            FilterChip(
                                selected = modelMode == mode,
                                onClick = { modelMode = mode },
                                label = { Text(mode.shortLabel) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.trim().isNotEmpty()) {
                    onSave(
                        Agent(
                            name.trim().take(MAX_NAME_CHARS),
                            instructions.trim().take(MAX_INSTRUCTIONS_CHARS),
                            temp,
                            colorIdx,
                            emoji,
                            modelMode,
                        ),
                        isEdit,
                    )
                    onDismiss()
                }
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun NewGroupDialog(
    agents: List<Agent>,
    onCreate: (String, List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nuevo grupo de agentes") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= MAX_NAME_CHARS) name = it },
                    label = { Text("Nombre del grupo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Text("Marca al menos 2 agentes (actuarán en orden):", style = MaterialTheme.typography.bodySmall)
                agents.forEach { agent ->
                    key(agent.name) {
                        val checked = agent.name in selected
                        // Fix: solo el Row maneja el click; el Checkbox no debe duplicar el toggle.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selected.remove(agent.name) else selected.add(agent.name)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(agent.name)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onCreate(name.trim(), selected.toList())
                onDismiss()
            }) { Text("Crear") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhotoQuestionDialog(
    photoFile: File,
    onSend: (String) -> Unit,
    onCreateConceptMap: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val extra = LocalChatColors.current
    var question by remember { mutableStateOf("Describe esta imagen y copia el texto que veas") }

    // Memoizado por referencia de File: evita re-decodificar bounds si no cambia el archivo.
    val imageMeta by remember(photoFile) {
        derivedStateOf {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching { BitmapFactory.decodeFile(photoFile.absolutePath, opts) }
            val sizeText = AppUtils.formatBytes(photoFile.length())
            val fmtLabel = if (photoFile.extension.equals("webp", true)) "WebP optimizado" else "JPEG optimizado"
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                "${opts.outWidth}×${opts.outHeight} · $sizeText · $fmtLabel"
            } else {
                "$sizeText · $fmtLabel"
            }
        }
    }
    val previewReq = remember(photoFile) {
        ImageRequest.Builder(context)
            .data(photoFile)
            .size(720)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .crossfade(true)
            .build()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vista previa de imagen") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, extra.border, RoundedCornerShape(14.dp)),
                ) {
                    AsyncImage(
                        model = previewReq,
                        contentDescription = "Vista previa de la foto",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    Surface(
                        color = Color.Black.copy(alpha = 0.68f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp),
                    ) {
                        Text(
                            text = imageMeta,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                OutlinedButton(
                    onClick = onCreateConceptMap,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("photo_preview_concept_map_button"),
                ) {
                    Text("Crear Mapa Conceptual (temp 0.15)")
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val quickPrompts = remember {
                        listOf(
                            "Resumir" to "Resume los puntos clave del texto de esta imagen",
                            "OCR" to "Transcribe fielmente todo el texto visible en esta imagen",
                            "Describir" to "Describe esta imagen con claridad",
                        )
                    }
                    quickPrompts.forEach { (label, prompt) ->
                        key(label) {
                            FilterChip(
                                selected = question == prompt,
                                onClick = { question = prompt },
                                label = { Text(label, maxLines = 1) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("¿Qué quieres saber?") },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("photo_preview_question_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSend(question) },
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                modifier = Modifier.testTag("photo_preview_send_button"),
            ) {
                Text("Enviar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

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
