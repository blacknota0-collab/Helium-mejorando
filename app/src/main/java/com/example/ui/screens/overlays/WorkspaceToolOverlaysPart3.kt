package com.example.ui.screens.overlays

import com.example.ui.viewmodel.*
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.model.TextProcessing
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.ToolOverlay

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PromptStudioView(overlay: ToolOverlay.PromptStudio, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    var idea by remember { mutableStateOf("") }
    var positive by remember(overlay.positive) { mutableStateOf(overlay.positive) }
    var negative by remember(overlay.negative) { mutableStateOf(overlay.negative) }
    val selectedStyles = remember { mutableStateListOf<String>() }

    val posTokens by remember { derivedStateOf { TextProcessing.estimateTokens(positive) } }
    val negTokens by remember { derivedStateOf { TextProcessing.estimateTokens(negative) } }

    OverlayScaffold(title = "Prompt Studio · Local Dream", onBack = { viewModel.dismissOverlay() }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = idea,
                onValueChange = { idea = it },
                label = { Text("Describe tu imagen en español") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                promptStudioStyles.keys.forEach { label ->
                    key(label) {
                        val active = label in selectedStyles
                        FilterChip(
                            selected = active,
                            onClick = { if (active) selectedStyles.remove(label) else selectedStyles.add(label) },
                            label = { Text(label) },
                        )
                    }
                }
            }
            Button(
                onClick = {
                    val styleStr = selectedStyles.joinToString(", ") { promptStudioStyles.getValue(it) }
                    viewModel.generateImagePrompt(idea, styleStr)
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
            ) { Text("Generar prompt optimizado") }

            if (positive.isNotBlank()) {
                OutlinedTextField(
                    value = positive,
                    onValueChange = { positive = it },
                    label = { Text("Positivo · aprox. $posTokens/77 tokens") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = negative,
                    onValueChange = { negative = it },
                    label = { Text("Negativo · aprox. $negTokens/77 tokens") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("positivo", positive))
                            Toast.makeText(context, "Positivo copiado", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Copiar pos.") }
                    OutlinedButton(
                        onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("negativo", negative))
                            Toast.makeText(context, "Negativo copiado", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Copiar neg.") }
                }
                Button(
                    onClick = { viewModel.openImageStudio(initialPrompt = positive, initialNegative = negative) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text("Generar en Estudio Local") }
                OutlinedButton(
                    onClick = { viewModel.launchLocalDream() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Abrir Local Dream") }
            }
        }
    }
}
