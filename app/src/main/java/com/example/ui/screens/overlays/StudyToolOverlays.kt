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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.QuizQuestion
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.ToolOverlay
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun QuizResultView(overlay: ToolOverlay.QuizResult, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    OverlayScaffold(title = "Resultado", onBack = { viewModel.dismissOverlay() }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val ratio = if (overlay.total > 0) overlay.score.toFloat() / overlay.total else 0f
            Text(
                text = "${overlay.score} / ${overlay.total}",
                style = MaterialTheme.typography.displayLarge,
                color = if (ratio >= 0.7f) StatusSuccess else extra.accent,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = when {
                    ratio >= 0.9f -> "¡Excelente dominio del tema!"
                    ratio >= 0.6f -> "¡Buen trabajo! Repasa los errores para afianzar."
                    else -> "Sigue practicando con las tarjetas y el entrenador."
                },
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = extra.mutedText,
            )
            if (overlay.elapsedSec != null) {
                Spacer(Modifier.height(8.dp))
                Text("Tiempo total: ${overlay.elapsedSec} s", style = MaterialTheme.typography.labelLarge, color = extra.accent)
            }
            Spacer(Modifier.height(28.dp))
            if (overlay.saveable && overlay.questions.isNotEmpty()) {
                Button(
                    onClick = { viewModel.saveCompletedQuiz(overlay.questions) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text("Guardar cuestionario y crear tarjetas") }
                Spacer(Modifier.height(8.dp))
            }
            OutlinedButton(
                onClick = { viewModel.dismissOverlay() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Cerrar") }
        }
    }
}

@Composable
internal fun SavedQuizzesListView(overlay: ToolOverlay.SavedQuizzesList, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    val fmt = remember { SimpleDateFormat("d MMM, HH:mm", Locale.forLanguageTag("es")) }
    OverlayScaffold(title = "Cuestionarios guardados", onBack = { viewModel.dismissOverlay() }) {
        if (overlay.quizzes.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Aún no has guardado cuestionarios.", color = extra.mutedText)
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(
                    items = overlay.quizzes,
                    key = { idx, saved -> "${saved.timestamp}_$idx" },
                ) { idx, saved ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().border(1.dp, extra.border, RoundedCornerShape(18.dp)),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val dateLabel = remember(saved.timestamp) { fmt.format(Date(saved.timestamp)) }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "$dateLabel · ${saved.questions.size} preg.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extra.accent,
                                )
                                Text(
                                    saved.questions.firstOrNull()?.text.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(onClick = { viewModel.startQuiz(saved.questions, false, false) }) {
                                Text("Jugar")
                            }
                            IconButton(onClick = { viewModel.deleteSavedQuiz(idx) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Borrar", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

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

@Composable
internal fun StoriesListView(overlay: ToolOverlay.StoriesList, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    var showNewDialog by remember { mutableStateOf(false) }

    OverlayScaffold(
        title = "Juego de historias",
        onBack = { viewModel.dismissOverlay() },
        actions = {
            TextButton(onClick = { showNewDialog = true }) { Text("＋ Nueva") }
        },
    ) {
        if (overlay.stories.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Sin historias aún", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text("Crea una aventura interactiva guardada localmente.", color = extra.mutedText, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { showNewDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text("Empezar historia") }
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(overlay.stories, key = { it.file.path }) { story ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, extra.border, RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { viewModel.openStory(story) },
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(story.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text(
                                    remember(story.content) {
                                        story.content.takeLast(90).replace('\n', ' ')
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extra.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { viewModel.deleteStory(story) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Borrar", tint = StatusError)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewDialog) {
        var customTheme by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text("Elige un género") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    STORY_GENRES.forEach { genre ->
                        key(genre) {
                            ListItem(
                                headlineContent = { Text(genre) },
                                modifier = Modifier.clickable {
                                    showNewDialog = false
                                    viewModel.startNewStory(genre)
                                },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customTheme,
                        onValueChange = { customTheme = it },
                        label = { Text("Otro tema o protagonista") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showNewDialog = false
                    viewModel.startNewStory(customTheme)
                }) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showNewDialog = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
internal fun StoryPlayView(overlay: ToolOverlay.StoryPlay, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    var decision by remember(overlay.story.content) { mutableStateOf("") }
    var readAll by remember { mutableStateOf(false) }
    val latestScene = remember(overlay.story.content) {
        overlay.story.content.substringAfterLast("\n\n» ").substringAfter("\n")
    }

    OverlayScaffold(
        title = overlay.story.title,
        onBack = { viewModel.openStories() },
        actions = {
            IconButton(onClick = { viewModel.emitShare(overlay.story.content) }) {
                Icon(Icons.Outlined.Share, contentDescription = "Compartir historia")
            }
            TextButton(onClick = { readAll = !readAll }) {
                Text(if (readAll) "Escena" else "Todo")
            }
        },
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
                    MarkdownMessageContent(rawText = if (readAll) overlay.story.content else latestScene, collapsible = false)
                }
            }
            if (!readAll) {
                OutlinedTextField(
                    value = decision,
                    onValueChange = { decision = it },
                    label = { Text("1, 2, 3 o escribe lo que haces") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        viewModel.continueStory(
                            overlay.story.file,
                            overlay.story.title.substringBefore(" ·"),
                            decision.ifBlank { "seguir adelante" },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text("Continuar historia") }
            }
        }
    }
}
