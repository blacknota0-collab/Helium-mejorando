package com.example.ui.screens.imagestudio


import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageBatchTools
import com.example.data.image.ImageStudioState
import com.example.data.image.MatrixAxisType
import com.example.ui.theme.LocalChatColors

// Tamaño de decodificación de los thumbs del torneo. 440px cubre xxhdpi con margen
// para la card de media pantalla.
internal const val TOURNAMENT_THUMB_SIZE_PX = 440

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun XYMatrixDialog(
    studio: ImageStudioState,
    onDismiss: () -> Unit,
    onLaunch: (
        xAxis: MatrixAxisType,
        yAxis: MatrixAxisType,
        cfgValues: List<Float>,
        stepValues: List<Int>,
        selectedModelIds: List<String>,
    ) -> Unit,
) {
    val extra = LocalChatColors.current
    var xAxis by remember { mutableStateOf(MatrixAxisType.CFG) }
    var yAxis by remember { mutableStateOf(MatrixAxisType.STEPS) }
    var cfgText by remember { mutableStateOf("5, 7.5, 10") }
    var stepsText by remember { mutableStateOf("14, 20") }
    var chosenModelIds by remember {
        mutableStateOf(
            studio.models.take(2).mapTo(mutableSetOf()) { it.id }
                .ifEmpty { setOfNotNull(studio.selectedModelId) },
        )
    }

    val cfgList = remember(cfgText, studio.cfg) { ImageBatchTools.parseFloatList(cfgText, studio.cfg) }
    val stepsList = remember(stepsText, studio.steps) { ImageBatchTools.parseIntList(stepsText, studio.steps) }
    val xCount = when (xAxis) {
        MatrixAxisType.NONE -> 1
        MatrixAxisType.CFG -> cfgList.size
        MatrixAxisType.STEPS -> stepsList.size
        MatrixAxisType.MODEL -> chosenModelIds.size.coerceIn(1, 3)
        MatrixAxisType.WILDCARD -> ImageBatchTools.countCombinations(studio.prompt).coerceIn(2, 4)
    }
    val yCount = when (yAxis) {
        MatrixAxisType.NONE -> 1
        MatrixAxisType.CFG -> cfgList.size
        MatrixAxisType.STEPS -> stepsList.size
        MatrixAxisType.MODEL -> chosenModelIds.size.coerceIn(1, 3)
        MatrixAxisType.WILDCARD -> ImageBatchTools.countCombinations(studio.prompt).coerceIn(2, 4)
    }
    val totalPlanned = (xCount * yCount).coerceAtMost(12)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.GridView, contentDescription = null, tint = extra.accent)
                Text("Matriz comparativa X-Y")
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Fija la misma semilla para comparar valores y genera automáticamente una hoja de contactos etiquetada.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )

                Text("Eje X (columnas)", style = MaterialTheme.typography.labelLarge)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MatrixAxisType.entries.filter { it != MatrixAxisType.NONE }.forEach { axis ->
                        FilterChip(
                            selected = xAxis == axis,
                            onClick = { xAxis = axis },
                            label = { Text(axis.label) },
                        )
                    }
                }

                Text("Eje Y (filas)", style = MaterialTheme.typography.labelLarge)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MatrixAxisType.entries.forEach { axis ->
                        FilterChip(
                            selected = yAxis == axis,
                            onClick = { yAxis = axis },
                            label = { Text(axis.label) },
                        )
                    }
                }

                if (xAxis == MatrixAxisType.CFG || yAxis == MatrixAxisType.CFG) {
                    OutlinedTextField(
                        value = cfgText,
                        onValueChange = { cfgText = it },
                        label = { Text("Valores de CFG (coma)") },
                        placeholder = { Text("5, 7.5, 10") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (xAxis == MatrixAxisType.STEPS || yAxis == MatrixAxisType.STEPS) {
                    OutlinedTextField(
                        value = stepsText,
                        onValueChange = { stepsText = it },
                        label = { Text("Valores de Pasos (coma)") },
                        placeholder = { Text("14, 20, 28") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (xAxis == MatrixAxisType.MODEL || yAxis == MatrixAxisType.MODEL) {
                    Text("Modelos (máx. 3)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        studio.models.forEach { model ->
                            val selected = model.id in chosenModelIds
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    chosenModelIds = if (selected) {
                                        if (chosenModelIds.size > 1) chosenModelIds - model.id else chosenModelIds
                                    } else if (chosenModelIds.size < 3) {
                                        chosenModelIds + model.id
                                    } else {
                                        chosenModelIds
                                    }
                                },
                                label = { Text(model.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extra.accentSoft,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Total a generar: $totalPlanned imágenes (${xCount}×${yCount}) · semilla " +
                            (studio.seedText.toLongOrNull()?.toString() ?: "nueva fijada automáticamente"),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = extra.accent,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = studio.prompt.isNotBlank() && studio.models.isNotEmpty(),
                onClick = {
                    onLaunch(xAxis, yAxis, cfgList, stepsList, chosenModelIds.toList())
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = Color.White),
                modifier = Modifier.testTag("xy_matrix_launch_button"),
            ) { Text("Lanzar ($totalPlanned)") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

internal data class TournamentStep(
    val left: GeneratedImageRecord,
    val right: GeneratedImageRecord,
    val winner: GeneratedImageRecord,
)
