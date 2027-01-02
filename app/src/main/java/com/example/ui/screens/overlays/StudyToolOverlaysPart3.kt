package com.example.ui.screens.overlays

import com.example.ui.viewmodel.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.ToolOverlay

@Composable
internal fun FlashcardsView(overlay: ToolOverlay.FlashcardsRun, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    val current = overlay.queue.firstOrNull() ?: return
    val rotation by animateFloatAsState(
        targetValue = if (overlay.revealed) 180f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "cardFlip",
    )

    OverlayScaffold(
        title = "Tarjetas 3D",
        subtitle = "Quedan ${overlay.queue.size} por repasar",
        onBack = { viewModel.dismissOverlay() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
                    .graphicsLayer {
                        rotationY = rotation
                        cameraDistance = 12f * density
                    }
                    .clip(RoundedCornerShape(28.dp))
                    .background(if (rotation <= 90f) MaterialTheme.colorScheme.surface else extra.accentSoft)
                    .border(
                        width = 1.5.dp,
                        color = if (rotation <= 90f) extra.border else extra.accent,
                        shape = RoundedCornerShape(28.dp),
                    )
                    .clickable { viewModel.flipFlashcard() }
                    .padding(28.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (rotation <= 90f) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("PREGUNTA", style = MaterialTheme.typography.labelSmall, color = extra.accent)
                        Spacer(Modifier.height(12.dp))
                        Text(current.text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(18.dp))
                        Text("Toca para girar", style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.graphicsLayer { rotationY = 180f },
                    ) {
                        Text("RESPUESTA", style = MaterialTheme.typography.labelSmall, color = extra.accent)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            current.options.getOrElse(current.correctIndex) { "" },
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            if (!overlay.revealed) {
                Button(
                    onClick = { viewModel.flipFlashcard() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text("Ver respuesta") }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { viewModel.answerFlashcard(knewIt = false) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Repetir") }
                    Button(
                        onClick = { viewModel.answerFlashcard(knewIt = true) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess, contentColor = Color.White),
                    ) { Text("La sabía") }
                }
            }
        }
    }
}

@Composable
internal fun TrainerView(overlay: ToolOverlay.TrainerRun, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    var answer by remember(overlay.scenario) { mutableStateOf("") }
    OverlayScaffold(
        title = "Entrenador · ${overlay.completed.size + 1}/4",
        onBack = { viewModel.dismissOverlay() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().border(1.dp, extra.border, RoundedCornerShape(20.dp)),
            ) {
                Box(Modifier.padding(18.dp)) {
                    MarkdownMessageContent(rawText = overlay.scenario, collapsible = false)
                }
            }

            if (overlay.feedback == null) {
                OutlinedTextField(
                    value = answer,
                    onValueChange = { answer = it },
                    label = { Text("¿Qué harías?") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { viewModel.submitTrainerAnswer(answer) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text("Evaluar respuesta") }
                OutlinedButton(
                    onClick = { viewModel.replaceTrainerScenario() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Cambiar situación") }
            } else {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = extra.accentSoft,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Evaluación del entrenador", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = extra.accent)
                        MarkdownMessageContent(rawText = overlay.feedback, collapsible = false)
                    }
                }
                Button(
                    onClick = { viewModel.nextTrainerScenario() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text(if (overlay.completed.size >= 3) "Finalizar sesión" else "Siguiente situación") }
            }
        }
    }
}
