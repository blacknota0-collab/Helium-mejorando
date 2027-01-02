package com.example.ui.screens.overlays


import com.example.ui.viewmodel.*
import com.example.ui.viewmodel.saveTextAsNote
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.ToolOverlay

@Composable
internal fun BusyOverlayView(overlay: ToolOverlay.Busy, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val progress = overlay.progress
        if (progress != null) {
            val clamped = progress.coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { clamped },
                color = extra.accent,
                trackColor = extra.accentSoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "${(clamped * 100).toInt()}%",
                style = MaterialTheme.typography.labelLarge,
                color = extra.accent,
            )
        } else {
            CircularProgressIndicator(color = extra.accent, strokeWidth = 3.dp)
        }
        Spacer(Modifier.height(24.dp))
        Text(overlay.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            overlay.message,
            style = MaterialTheme.typography.bodyMedium,
            color = extra.mutedText,
            textAlign = TextAlign.Center,
        )
        if (overlay.cancellable) {
            Spacer(Modifier.height(24.dp))
            OutlinedButton(onClick = { viewModel.cancelBusyTool() }) {
                Text("Cancelar")
            }
        }
    }
}

@Composable
internal fun TextViewerOverlayView(overlay: ToolOverlay.TextViewer, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    OverlayScaffold(title = overlay.title, onBack = { viewModel.dismissOverlay() }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MarkdownMessageContent(rawText = overlay.content, collapsible = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText(overlay.title, overlay.content))
                        Toast.makeText(context, "Copiado", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Copiar") }
                if (overlay.saveableAsNote) {
                    Button(
                        onClick = { viewModel.saveTextAsNote("${overlay.title}\n${overlay.content}") },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                    ) { Text("Guardar nota") }
                }
            }
        }
    }
}

@Composable
internal fun ProcedureStepperOverlayView(overlay: ToolOverlay.ProcedureStepper, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    OverlayScaffold(
        title = "Paso ${overlay.index + 1} de ${overlay.steps.size}",
        subtitle = overlay.title,
        onBack = { viewModel.dismissOverlay() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                LinearProgressIndicator(
                    progress = { (overlay.index + 1).toFloat() / overlay.steps.size },
                    color = extra.accent,
                    trackColor = extra.accentSoft,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().border(1.dp, extra.border, RoundedCornerShape(24.dp)),
                ) {
                    Text(
                        text = overlay.steps[overlay.index],
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { viewModel.stepProcedure(-1) },
                    enabled = overlay.index > 0,
                    modifier = Modifier.weight(1f),
                ) { Text("Anterior") }
                Button(
                    onClick = {
                        if (overlay.index >= overlay.steps.lastIndex) viewModel.dismissOverlay()
                        else viewModel.stepProcedure(1)
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                ) { Text(if (overlay.index >= overlay.steps.lastIndex) "Terminar" else "Siguiente") }
            }
        }
    }
}
