package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.util.AppUtils
import com.example.ui.theme.LocalChatColors
import java.io.File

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
