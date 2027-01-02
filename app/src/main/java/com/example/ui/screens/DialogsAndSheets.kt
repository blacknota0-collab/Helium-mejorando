package com.example.ui.screens


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Agent
import com.example.data.model.ModelMode
import com.example.data.model.TextProcessing
import com.example.ui.theme.AvatarSwatches
import java.text.SimpleDateFormat
import java.util.Locale

internal val agentEmojis = listOf("", "🤖", "🔎", "💻", "✅", "🎨", "📚", "🩺", "⚖️", "🍳", "💡", "🧠", "✍️")

// Memoizado a nivel de archivo: evita crear un SimpleDateFormat por composición.
internal val reminderDateFormatter: SimpleDateFormat
    get() = SimpleDateFormat("EEEE d 'de' MMMM, HH:mm", Locale.forLanguageTag("es"))

// Límite blando de instrucciones para evitar textos gigantes en RAM/estado.
internal const val MAX_INSTRUCTIONS_CHARS = 8000

internal const val MAX_NAME_CHARS = 80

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
