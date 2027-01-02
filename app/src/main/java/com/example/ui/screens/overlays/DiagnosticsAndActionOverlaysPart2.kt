package com.example.ui.screens.overlays

import com.example.ui.viewmodel.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.image.ThermalGuard
import com.example.data.util.AppUtils
import com.example.data.util.RuntimeDiagnostics
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.ToolOverlay
import com.example.ui.viewmodel.cleanStorage
import com.example.ui.viewmodel.refreshImageDiagnostics

@Composable
internal fun ModelStatusOverlayView(
    overlay: ToolOverlay.ModelStatus,
    state: MainUiState,
    viewModel: ChatLocalViewModel,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    val info = overlay.info
    LaunchedEffect(Unit) { viewModel.refreshImageDiagnostics() }
    OverlayScaffold(title = "Estado y diagnóstico", onBack = { viewModel.dismissOverlay() }) {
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
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusLine("Rápido (E2B)", if (info.isFastModelPresent) "${info.fastModelSizeMb} MB" else "No instalado")
                    StatusLine("Potente (E4B)", if (info.isProModelPresent) "${info.proModelSizeMb} MB" else "No instalado")
                    StatusLine(
                        "En RAM",
                        info.loadedSlot?.let { "${it.shortLabel} (${info.backendLabel} · ${info.activeContextTokens / 1024}k)" }
                            ?: "No (se carga al usar)",
                    )
                    StatusLine("RAM libre", "${info.availableMb} / ${info.totalMb} MB")
                    StatusLine("Heap nativo C++", "${info.nativeHeapUsedMb} MB")
                    if (info.javaHeapLimitMb > 0L) {
                        StatusLine("Heap JVM", "${info.javaHeapUsedMb} / ${info.javaHeapLimitMb} MB")
                    }
                    if (info.processStateLabel.isNotBlank()) {
                        StatusLine("Estado proceso", info.processStateLabel)
                    }
                    if (info.lastCpuTimeMs > 0L) {
                        StatusLine("CPU último turno", "${info.lastCpuTimeMs} ms")
                    }
                    if (info.socLabel.isNotBlank()) {
                        StatusLine("Procesador (SoC)", info.socLabel)
                    }
                    StatusLine("Proceso worker", ":ai_worker (aislado)")
                    val isBgRestricted = remember(context) { RuntimeDiagnostics.isBackgroundRestricted(context) }
                    if (isBgRestricted) {
                        StatusLine("Restricción en 2.º plano", "Activa (One UI puede pausar lotes)")
                    }
                    val procMem = remember { RuntimeDiagnostics.readProcSelfStatus() }
                    if (procMem != null) {
                        StatusLine("RSS / Swap (RAM Plus)", "${procMem.vmRssMb} MB / ${procMem.vmSwapMb} MB")
                        StatusLine("Hilos activos", procMem.threads.toString())
                    }
                    val vulkanLabel = remember(context) { RuntimeDiagnostics.detectVulkanCapability(context) }
                    StatusLine("Vulkan GPU", vulkanLabel)
                    val ignoringBattery = remember(context) { RuntimeDiagnostics.isIgnoringBatteryOptimizations(context) }
                    val standbyBucket = remember(context) { RuntimeDiagnostics.getAppStandbyBucketLabel(context) }
                    StatusLine(
                        "Batería One UI",
                        buildString {
                            append(if (ignoringBattery) "Sin restricción" else "Optimizada")
                            if (standbyBucket.isNotBlank()) append(" · $standbyBucket")
                        },
                    )
                    val startupMs = remember(context) { RuntimeDiagnostics.getLastStartupDurationMs(context) }
                    if (startupMs != null) {
                        StatusLine("Último arranque", "$startupMs ms")
                    }
                    state.imageStudio.thermalSnapshot.thermalHeadroom?.let { hr ->
                        StatusLine("Margen térmico (10 s)", ThermalGuard.formatHeadroom(hr))
                    }
                    if (info.appUsedMb > 0L) {
                        StatusLine("Usada por la app (PSS)", "${info.appUsedMb} MB")
                    }
                    if (overlay.speedResult != null) {
                        StatusLine("Velocidad", overlay.speedResult)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { viewModel.runSpeedBenchmark() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                ) { Text("Probar velocidad") }
                if (info.isLoadedInRam) {
                    OutlinedButton(
                        onClick = {
                            viewModel.releaseMemoryNow()
                            viewModel.openModelStatus()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Liberar RAM") }
                }
            }

            if (state.generationMetrics.isNotEmpty()) {
                val recentMetrics = remember(state.generationMetrics) {
                    state.generationMetrics.takeLast(8).reversed()
                }
                Text("Historial reciente de respuestas", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().border(1.dp, extra.border, RoundedCornerShape(20.dp)),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        recentMetrics.forEach { m ->
                            key(m.timestamp) {
                                val tokS = if (m.approxTokensPerSec > 0f) {
                                    "%.1f tok/s".format(m.approxTokensPerSec)
                                } else "—"
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            "${m.slotLabel} · ${m.chars} car.",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(tokS, style = MaterialTheme.typography.labelSmall, color = extra.accent)
                                    }
                                    Text(
                                        "TTFT ${m.ttftMs} ms · ${"%.1f".format(m.durationMs / 1000f)}s${if (m.routingReason.isNotBlank()) " · ${m.routingReason}" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extra.mutedText,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text("Diagnóstico motor de imagen (local-dream)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().border(1.dp, extra.border, RoundedCornerShape(20.dp)),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusLine(
                        "Puerto local",
                        if (state.imageEnginePort > 0) "127.0.0.1:${state.imageEnginePort}" else "Inactivo",
                    )
                    StatusLine("Librerías QNN", AppUtils.formatBytes(state.imageEngineQnnBytes))
                    if (state.imageEngineLogs.isNotEmpty()) {
                        val logsText = remember(state.imageEngineLogs) {
                            state.imageEngineLogs.takeLast(12).joinToString("\n")
                        }
                        Text(
                            text = logsText,
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.mutedText,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                .padding(10.dp),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.refreshImageDiagnostics() },
                            modifier = Modifier.weight(1f),
                        ) { Text("Actualizar") }
                        OutlinedButton(
                            onClick = {
                                val text = state.imageEngineLogs.joinToString("\n").ifBlank { "Sin registros aún." }
                                AppUtils.copyToClipboard(context, "log_imagen", text, "Log copiado")
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Copiar log") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StorageCleanerOverlayView(overlay: ToolOverlay.StorageCleaner, viewModel: ChatLocalViewModel) {
    val extra = LocalChatColors.current
    val st = overlay.stats
    OverlayScaffold(title = "Espacio usado", onBack = { viewModel.dismissOverlay() }) {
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
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusLine("Modelo rápido (E2B)", AppUtils.formatBytes(st.fastModelBytes))
                    StatusLine("Modelo potente (E4B)", AppUtils.formatBytes(st.proModelBytes))
                    StatusLine("Galería generada", AppUtils.formatBytes(st.imageGalleryBytes))
                    StatusLine("Bóveda", AppUtils.formatBytes(st.vaultBytes))
                    StatusLine("Papelera", AppUtils.formatBytes(st.trashBytes))
                    StatusLine("Librerías QNN", AppUtils.formatBytes(st.qnnCacheBytes))
                    StatusLine("Fotos de chat", AppUtils.formatBytes(st.photosBytes))
                    StatusLine("Documentos", AppUtils.formatBytes(st.docsBytes))
                    StatusLine("Temporales (.tmp)", AppUtils.formatBytes(st.tmpBytes))
                    StatusLine("Caché general", AppUtils.formatBytes(st.cacheBytes))
                    StatusLine("Fotos sin usar", "${st.unusedPhotosCount}")
                }
            }
            Text(
                "Limpiar borra archivos temporales (.tmp huérfanos), caché y fotos sin usar. La siguiente carga del modelo podría tardar un poco más.",
                style = MaterialTheme.typography.bodySmall,
                color = extra.mutedText,
            )
            Button(
                onClick = { viewModel.cleanStorage() },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
            ) { Text("Limpiar temporales") }
        }
    }
}
