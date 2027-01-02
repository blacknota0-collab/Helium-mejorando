package com.example.ui.screens.overlays


import com.example.ui.viewmodel.*
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.ToolOverlay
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
