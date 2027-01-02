package com.example.ui.screens

import com.example.ui.viewmodel.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ModelSlot
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentAmethyst
import com.example.ui.theme.AccentCobalt
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.addMemoryFact
import com.example.ui.viewmodel.removeMemoryFact
import com.example.ui.viewmodel.setThermalPauseTemp
import com.example.ui.viewmodel.setTtsSpeed
import com.example.ui.viewmodel.triggerBackup
import com.example.ui.viewmodel.updateSettings

// Listas constantes a nivel de archivo: evitan recrearlas en cada recomposición.
private val fastContextOptions = listOf(4096 to "4k (mín. RAM)", 8192 to "8k")
private val proContextOptions = listOf(8192 to "8k", 16384 to "16k (ideal)", 32768 to "32k")
private val minRamOptions = listOf(1500 to "1.5 GB", 2200 to "2.2 GB", 3000 to "3.0 GB")
private val thermalOptions = listOf(38f, 40f, 42f, 44f, 45f)
private val ttsSpeedOptions = listOf(0.8f to "0.8×", 1.0f to "1.0×", 1.25f to "1.25×", 1.5f to "1.5×")
private val themeModeOptions = listOf(0 to "Sistema", 1 to "Claro", 2 to "Oscuro")
private val fontScaleOptions = listOf(0.88f to "Pequeña", 1f to "Normal", 1.14f to "Grande", 1.28f to "XL")
private val splitPaneOptions = listOf(0 to "No", 1 to "Tableta", 2 to "Siempre")
private val accentOptions = listOf(
    AccentEmerald to "Esmeralda",
    AccentCobalt to "Azul",
    AccentAmethyst to "Morado",
    AccentAmber to "Ámbar",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    onPickModel: (ModelSlot) -> Unit,
    onPickBackupFolder: () -> Unit,
    onExportBackupZip: () -> Unit,
    onPickRestoreZip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalChatColors.current
    // remember sin key: solo se inicializa una vez. Evita perder lo que escribe el usuario
    // si el estado se re-emite por cambios en otros campos.
    var aboutText by remember { mutableStateOf(state.settings.aboutUser) }
    var newFactText by remember { mutableStateOf("") }
    var showAdvanced by remember { mutableStateOf(false) }
    var open0 by rememberSaveable { mutableStateOf(false) }
    var open1 by rememberSaveable { mutableStateOf(false) }
    var open2 by rememberSaveable { mutableStateOf(false) }
    var open3 by rememberSaveable { mutableStateOf(false) }
    val mem = state.deviceMemoryInfo

    // Logs de backup: memoizados para no re-join en cada recomposición.
    val backupLogsText by remember(state.backupLogs) {
        derivedStateOf { state.backupLogs.takeLast(4).joinToString("\n") }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 760.dp),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(
                    text = "Tú",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Perfil, apariencia, modelo local y copias de seguridad",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )
            }
        }

        // Dual Model Card
        item {
            CollapsibleHeader("Modelos IA (E2B / E4B)", open0) { open0 = !open0 }
            if (open0) Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .border(1.dp, extra.border, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ModelSlotRow(
                        slot = ModelSlot.FAST,
                        subtitle = "Chat diario, voz, resúmenes y ahorro de batería",
                        installed = state.isFastModelPresent,
                        sizeMb = state.fastModelSizeMb,
                        displayName = state.settings.fastModelDisplayName,
                        isActiveInRam = state.loadedSlot == ModelSlot.FAST,
                        buttonTestTag = "pick_model_button",
                        onPick = { onPickModel(ModelSlot.FAST) },
                    )
                    ModelSlotRow(
                        slot = ModelSlot.PRO,
                        subtitle = "Visión (fotos), código, análisis y contexto 64k",
                        installed = state.isProModelPresent,
                        sizeMb = state.proModelSizeMb,
                        displayName = state.settings.proModelDisplayName,
                        isActiveInRam = state.loadedSlot == ModelSlot.PRO,
                        buttonTestTag = "pick_pro_model_button",
                        onPick = { onPickModel(ModelSlot.PRO) },
                    )

                    if (mem != null && mem.totalMb > 0) {
                        val usedRatio by remember(mem) {
                            derivedStateOf {
                                ((mem.totalMb - mem.availableMb).toFloat() / mem.totalMb).coerceIn(0f, 1f)
                            }
                        }
                        val statusText by remember(mem, state.loadedSlot) {
                            derivedStateOf {
                                if (state.loadedSlot != null) {
                                    "${state.loadedSlot.shortLabel} · ${mem.activeContextTokens / 1024}k · App ${mem.appUsedMb} MB"
                                } else {
                                    "App: ${mem.appUsedMb} MB"
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("RAM libre: ${mem.availableMb} MB", style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extra.accent,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { usedRatio },
                                color = if (mem.availableMb < state.settings.proMinFreeRamMb) AccentAmber else extra.accent,
                                trackColor = extra.accentSoft,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.releaseMemoryNow() },
                            modifier = Modifier.weight(1f).testTag("release_ram_button"),
                        ) {
                            Icon(Icons.Outlined.CleaningServices, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Liberar RAM")
                        }
                        OutlinedButton(
                            onClick = { viewModel.openModelStatus() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.Tune, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Estado")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showAdvanced = !showAdvanced }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Ajustes avanzados (RAM, térmica y OCR)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                "Enrutamiento, contexto, pausa térmica ${state.settings.thermalPauseTempC.toInt()} °C",
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.mutedText,
                            )
                        }
                        Icon(
                            if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (showAdvanced) "Ocultar ajustes avanzados" else "Mostrar ajustes avanzados",
                            tint = extra.mutedText,
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SettingsToggleRow(
                                title = "Enrutamiento inteligente",
                                subtitle = "Elige E2B o E4B según tarea, visión, RAM y batería (con histéresis)",
                                checked = state.settings.smartRouting,
                                onCheckedChange = { v -> viewModel.updateSettings { it.copy(smartRouting = v) } },
                            )

                            Text("Contexto máximo E2B", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                fastContextOptions.forEach { (tokens, label) ->
                                    key(tokens) {
                                        FilterChip(
                                            selected = state.settings.fastContextTokens == tokens,
                                            onClick = { viewModel.updateSettings { it.copy(fastContextTokens = tokens) } },
                                            label = { Text(label) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = extra.accentSoft,
                                                selectedLabelColor = extra.accent,
                                            ),
                                        )
                                    }
                                }
                            }

                            Text("Contexto máximo E4B", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                proContextOptions.forEach { (tokens, label) ->
                                    key(tokens) {
                                        FilterChip(
                                            selected = state.settings.proContextTokens == tokens,
                                            onClick = { viewModel.updateSettings { it.copy(proContextTokens = tokens) } },
                                            label = { Text(label) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = extra.accentSoft,
                                                selectedLabelColor = extra.accent,
                                            ),
                                        )
                                    }
                                }
                            }

                            Text("RAM libre mínima para usar E4B", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                minRamOptions.forEach { (mb, label) ->
                                    key(mb) {
                                        FilterChip(
                                            selected = state.settings.proMinFreeRamMb == mb,
                                            onClick = { viewModel.updateSettings { it.copy(proMinFreeRamMb = mb) } },
                                            label = { Text(label) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = extra.accentSoft,
                                                selectedLabelColor = extra.accent,
                                            ),
                                        )
                                    }
                                }
                            }

                            Text(
                                "Pausa térmica automática (Estudio de Imagen)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                thermalOptions.forEach { temp ->
                                    key(temp) {
                                        FilterChip(
                                            selected = kotlin.math.abs(state.settings.thermalPauseTempC - temp) < 0.6f,
                                            onClick = { viewModel.setThermalPauseTemp(temp) },
                                            label = { Text("${temp.toInt()} °C") },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = extra.accentSoft,
                                                selectedLabelColor = extra.accent,
                                            ),
                                        )
                                    }
                                }
                            }

                            SettingsToggleRow(
                                title = "OCR completo en PDFs",
                                subtitle = "Fuerza ML Kit en todas las páginas (más lento, útil para PDFs con texto en imagen)",
                                checked = state.settings.ocrFullPdf,
                                onCheckedChange = { v -> viewModel.updateSettings { it.copy(ocrFullPdf = v) } },
                            )
                        }
                    }
                }
            }
        }

        // Personal Context
        item {
            Spacer(Modifier.height(10.dp))
            CollapsibleHeader("Contexto y voz", open1) { open1 = !open1 }
            if (open1) Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .border(1.dp, extra.border, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Lo que todos los agentes deben saber de ti:",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.mutedText,
                    )
                    OutlinedTextField(
                        value = aboutText,
                        onValueChange = { aboutText = it.take(500) },
                        placeholder = { Text("Ej.: Me llamo Ana, estudio enfermería y prefiero ejemplos cortos") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            viewModel.updateSettings { it.copy(aboutUser = aboutText.take(500)) }
                            viewModel.emitToast("Perfil guardado")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                    ) {
                        Icon(Icons.Outlined.Save, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Guardar perfil")
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("Memoria persistente (hechos breves)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = newFactText,
                            onValueChange = { newFactText = it.take(180) },
                            placeholder = { Text("Ej.: Prefiero respuestas en español") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = {
                                if (newFactText.isNotBlank()) {
                                    viewModel.addMemoryFact(newFactText)
                                    newFactText = ""
                                }
                            },
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Añadir dato", modifier = Modifier.size(18.dp))
                        }
                    }
                    if (state.settings.memoryFacts.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            state.settings.memoryFacts.forEachIndexed { idx, fact ->
                                key(idx, fact) {
                                    FilterChip(
                                        selected = true,
                                        onClick = { viewModel.removeMemoryFact(idx) },
                                        label = { Text(fact) },
                                        trailingIcon = { Icon(Icons.Outlined.Close, contentDescription = "Quitar", modifier = Modifier.size(14.dp)) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = extra.accentSoft,
                                            selectedLabelColor = extra.accent,
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("Velocidad de lectura en voz (TTS)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ttsSpeedOptions.forEach { (rate, label) ->
                            key(rate) {
                                FilterChip(
                                    selected = kotlin.math.abs(state.settings.ttsSpeed - rate) < 0.08f,
                                    onClick = { viewModel.setTtsSpeed(rate) },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = extra.accentSoft,
                                        selectedLabelColor = extra.accent,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Appearance
        item {
            Spacer(Modifier.height(10.dp))
            CollapsibleHeader("Apariencia y memoria", open2) { open2 = !open2 }
            if (open2) Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .border(1.dp, extra.border, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Tema", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        themeModeOptions.forEach { (mode, label) ->
                            key(mode) {
                                FilterChip(
                                    selected = state.settings.themeMode == mode,
                                    onClick = { viewModel.updateSettings { it.copy(themeMode = mode) } },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = extra.accentSoft,
                                        selectedLabelColor = extra.accent,
                                    ),
                                )
                            }
                        }
                    }

                    Text("Color principal", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        accentOptions.forEachIndexed { idx, (swatch, desc) ->
                            key(idx) {
                                val selected = state.settings.accentIndex == idx
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(
                                            width = if (selected) 3.dp else 0.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            shape = CircleShape,
                                        )
                                        .clickable { viewModel.updateSettings { it.copy(accentIndex = idx) } }
                                        .testTag("accent_swatch_$idx"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) Icon(Icons.Outlined.Check, contentDescription = desc, tint = Color.White)
                                }
                            }
                        }
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            FilterChip(
                                selected = state.settings.accentIndex == 4,
                                onClick = { viewModel.updateSettings { it.copy(accentIndex = 4) } },
                                label = { Text("Dinámico (One UI)") },
                                modifier = Modifier.testTag("accent_dynamic_chip"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = extra.accentSoft,
                                    selectedLabelColor = extra.accent,
                                ),
                            )
                        }
                    }

                    Text("Tamaño de letra", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fontScaleOptions.forEach { (scale, label) ->
                            key(scale) {
                                FilterChip(
                                    selected = kotlin.math.abs(state.settings.fontScale - scale) < 0.04f,
                                    onClick = { viewModel.updateSettings { it.copy(fontScale = scale) } },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = extra.accentSoft,
                                        selectedLabelColor = extra.accent,
                                    ),
                                )
                            }
                        }
                    }

                    Text("Lista junto al chat", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        splitPaneOptions.forEach { (mode, label) ->
                            key(mode) {
                                FilterChip(
                                    selected = state.settings.splitPaneMode == mode,
                                    onClick = { viewModel.updateSettings { it.copy(splitPaneMode = mode) } },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = extra.accentSoft,
                                        selectedLabelColor = extra.accent,
                                    ),
                                )
                            }
                        }
                    }

                    SettingsToggleRow(
                        title = "Respuestas breves",
                        subtitle = "Menos calor y batería por respuesta",
                        checked = state.settings.briefReplies,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(briefReplies = v) } },
                    )
                    SettingsToggleRow(
                        title = "Liberar memoria automáticamente",
                        subtitle = "Libera el modelo al salir o tras ${state.settings.idleReleaseMinutes} min",
                        checked = state.settings.autoFreeMemory,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoFreeMemory = v) } },
                    )
                    AnimatedVisibility(visible = state.settings.autoFreeMemory) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Tiempo de inactividad para liberar RAM",
                                style = MaterialTheme.typography.labelMedium,
                                color = extra.mutedText,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(2, 5, 10, 15).forEach { mins ->
                                    key(mins) {
                                        FilterChip(
                                            selected = state.settings.idleReleaseMinutes == mins,
                                            onClick = { viewModel.updateSettings { it.copy(idleReleaseMinutes = mins) } },
                                            label = { Text("$mins min") },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = extra.accentSoft,
                                                selectedLabelColor = extra.accent,
                                            ),
                                            modifier = Modifier.testTag("idle_release_${mins}_chip"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    SettingsToggleRow(
                        title = "Modo compacto en chats",
                        subtitle = "Muestra más mensajes en pantalla",
                        checked = state.settings.compactMode,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(compactMode = v) } },
                    )
                }
            }
        }

        // Backups
        item {
            Spacer(Modifier.height(10.dp))
            CollapsibleHeader("Respaldo (.zip)", open3) { open3 = !open3 }
            if (open3) Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .border(1.dp, extra.border, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (state.settings.backupFolderUri == null) {
                            "Sin carpeta elegida: aún no se crean copias automáticas."
                        } else {
                            "Copia automática activada al salir (conserva las últimas 10)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.mutedText,
                    )
                    OutlinedButton(onClick = onPickBackupFolder, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Elegir carpeta de copias")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onExportBackupZip,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                        ) {
                            Icon(Icons.Outlined.Backup, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Exportar .zip")
                        }
                        OutlinedButton(onClick = onPickRestoreZip, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Restore, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restaurar")
                        }
                    }
                    if (state.settings.backupFolderUri != null) {
                        OutlinedButton(
                            onClick = { viewModel.triggerBackup(force = true) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Copiar ahora en carpeta")
                        }
                    }
                    if (backupLogsText.isNotEmpty()) {
                        Text(
                            text = backupLogsText,
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.mutedText,
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = LocalChatColors.current.mutedText)
        }
        Spacer(Modifier.width(12.dp))
        // Fix: Switch sin onCheckedChange para evitar doble toggle al tocar el switch.
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ModelSlotRow(
    slot: ModelSlot,
    subtitle: String,
    installed: Boolean,
    sizeMb: Long,
    displayName: String,
    isActiveInRam: Boolean,
    buttonTestTag: String,
    onPick: () -> Unit,
) {
    val extra = LocalChatColors.current
    val shownText = remember(installed, displayName, slot, sizeMb, subtitle) {
        if (installed) {
            val name = displayName.ifBlank { slot.fileName }
            "$name · $sizeMb MB"
        } else subtitle
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActiveInRam) extra.accentSoft.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isActiveInRam) extra.accent.copy(alpha = 0.45f) else extra.border,
                shape = RoundedCornerShape(14.dp),
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (installed) extra.accentSoft else MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Memory, contentDescription = slot.label, tint = if (installed) extra.accent else extra.mutedText)
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(slot.label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    if (isActiveInRam) {
                        Surface(color = extra.accent, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                "RAM",
                                style = MaterialTheme.typography.labelSmall,
                                color = extra.onAccent,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Text(
                    text = shownText,
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                    maxLines = 2,
                )
            }
            Button(
                onClick = onPick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (installed) MaterialTheme.colorScheme.surface else extra.accent,
                    contentColor = if (installed) extra.accent else extra.onAccent,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag(buttonTestTag),
            ) {
                Text(if (installed) "Cambiar" else "Elegir")
            }
        }
    }
}
@Composable
private fun CollapsibleHeader(title: String, open: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(
            if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = if (open) "Contraer" else "Expandir",
        )
    }
}
