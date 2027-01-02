package com.example.ui.screens.overlays

import com.example.ui.viewmodel.*
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.QuizQuestion
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.ToolOverlay
import kotlinx.coroutines.delay

@Composable
internal fun QuizRunView(overlay: ToolOverlay.QuizRun, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    val q = overlay.questions[overlay.index]
    var secondsLeft by remember(overlay.index, overlay.reviewSelectedOption) { mutableIntStateOf(20) }
    var showEditDialog by remember { mutableStateOf(false) }

    LaunchedEffect(overlay.index, overlay.reviewSelectedOption, overlay.isRushHour) {
        if (overlay.isRushHour && overlay.reviewSelectedOption == null) {
            secondsLeft = 20
            while (secondsLeft > 0) {
                delay(1000)
                secondsLeft--
            }
            viewModel.answerQuizQuestion(-1)
        }
    }

    OverlayScaffold(
        title = "Pregunta ${overlay.index + 1} de ${overlay.questions.size}",
        onBack = { viewModel.dismissOverlay() },
        actions = {
            if (overlay.isRushHour && overlay.reviewSelectedOption == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 12.dp),
                ) {
                    Icon(Icons.Outlined.Timer, null, tint = if (secondsLeft <= 5) StatusError else extra.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("${secondsLeft}s", color = if (secondsLeft <= 5) StatusError else extra.accent, fontWeight = FontWeight.Bold)
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LinearProgressIndicator(
                progress = { (overlay.index + 1).toFloat() / overlay.questions.size },
                color = extra.accent,
                trackColor = extra.accentSoft,
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
            )
            Text(q.text, style = MaterialTheme.typography.titleLarge)

            if (overlay.reviewSelectedOption == null) {
                overlay.optionOrder.forEach { optIdx ->
                    key(optIdx) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, extra.border, RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { viewModel.answerQuizQuestion(optIdx) },
                        ) {
                            Text(
                                text = q.options[optIdx],
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
            } else {
                val correct = overlay.reviewSelectedOption == q.correctIndex
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = (if (correct) StatusSuccess else StatusError).copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (correct) "✅ ¡Correcto!" else if (overlay.reviewSelectedOption < 0) "⏱ Se acabó el tiempo" else "❌ Incorrecto",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (correct) StatusSuccess else StatusError,
                        )
                        Text("Respuesta correcta: ${q.options.getOrElse(q.correctIndex) { "" }}")
                        if (q.evidence.isNotBlank()) {
                            Text("«${q.evidence}»", style = MaterialTheme.typography.bodySmall, color = extra.mutedText)
                        }
                    }
                }
                if (overlay.whyExplanation != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().border(1.dp, extra.border, RoundedCornerShape(16.dp)),
                    ) {
                        Box(Modifier.padding(14.dp)) {
                            MarkdownMessageContent(rawText = overlay.whyExplanation, collapsible = false)
                        }
                    }
                }
                Button(
                    onClick = { viewModel.nextQuizQuestion() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text("Siguiente") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.explainCurrentQuizQuestion() }, modifier = Modifier.weight(1f)) {
                        Text("¿Por qué?")
                    }
                    OutlinedButton(onClick = { showEditDialog = true }, modifier = Modifier.weight(1f)) {
                        Text("Corregir")
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        var qText by remember(q) { mutableStateOf(q.text) }
        val opts = remember(q) { mutableStateListOf(*q.options.toTypedArray()) }
        var correctIdx by remember(q) { mutableIntStateOf(q.correctIndex) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Corregir pregunta") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(value = qText, onValueChange = { qText = it }, label = { Text("Pregunta") })
                    opts.forEachIndexed { idx, value ->
                        key(idx) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(
                                    selected = correctIdx == idx,
                                    onClick = { correctIdx = idx },
                                    label = { Text(if (correctIdx == idx) "✓" else "${idx + 1}") },
                                )
                                Spacer(Modifier.width(6.dp))
                                OutlinedTextField(
                                    value = value,
                                    onValueChange = { opts[idx] = it },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.correctQuizQuestion(QuizQuestion(qText.trim(), opts.toList(), correctIdx, if (correctIdx == q.correctIndex) q.evidence else ""))
                    showEditDialog = false
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.deleteQuizQuestion()
                    showEditDialog = false
                }) { Text("Eliminar", color = StatusError) }
            },
        )
    }
}
