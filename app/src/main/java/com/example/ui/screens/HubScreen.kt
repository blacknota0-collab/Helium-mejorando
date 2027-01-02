package com.example.ui.screens

import com.example.ui.viewmodel.*
import com.example.ui.viewmodel.openNotes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.image.ThermalGuard
import com.example.ui.components.AliveStatusOrb
import com.example.ui.components.SectionHeader
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.DocPurpose
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.SourcePurpose
import com.example.ui.viewmodel.openCloudAiVault
import com.example.ui.viewmodel.openFileManager
import com.example.ui.viewmodel.openMediaGallery
import com.example.ui.viewmodel.openNeriPlayer
import com.example.ui.viewmodel.openSafeSearch
import com.example.ui.viewmodel.openTeleDrive
import com.example.ui.viewmodel.openUnifiedSpace
import com.example.ui.viewmodel.openVideoStudio
import com.example.ui.viewmodel.updateSettings

private data class HubTool(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badge: String? = null,
    val badgeIsWarning: Boolean = false,
    val onClick: () -> Unit,
)

private data class HubModule(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tools: List<HubTool>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HubScreen(
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    onScanOcrCamera: () -> Unit,
    onScanOcrGallery: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAgentGenerator: (() -> Unit)? = null,
) {
    val extra = LocalChatColors.current
    val haptics = LocalHapticFeedback.current
    var openModule by rememberSaveable { mutableStateOf<String?>(null) }

    // Las 3 listas de herramientas se construyen dentro de `remember(...)` con keys
    // precisas: antes se recreaban ~22 objetos HubTool + 22 lambdas en CADA
    // recomposición de la pantalla (ej: al cambiar cualquier campo de MainUiState).
    //
    // `studyTools` depende de `mistakesCount` y `usageStats.savedQuizzes`.
    val studyTools = remember(
        viewModel,
        state.mistakesCount,
        state.usageStats.savedQuizzes,
    ) {
        listOf(
            HubTool("Entrenador", "Práctica con casos reales", Icons.Outlined.FitnessCenter) {
                viewModel.openDocPicker("Entrenar con documento", DocPurpose.TRAINER)
            },
            HubTool("Hora pico", "20 s por decisión", Icons.Outlined.Timer) {
                viewModel.openDocPicker("Hora pico con", DocPurpose.RUSH_HOUR)
            },
            HubTool(
                "Cuestionario",
                "Repasa tus apuntes",
                Icons.Outlined.Quiz,
                badge = if (state.mistakesCount > 0) "${state.mistakesCount} err." else null,
                badgeIsWarning = true,
            ) {
                viewModel.openSourcePicker("Cuestionario de…", SourcePurpose.QUIZ)
            },
            HubTool(
                "Tarjetas 3D",
                "Repetición espaciada",
                Icons.Outlined.Style,
            ) {
                viewModel.startFlashcards()
            },
            HubTool(
                "Guardados",
                "${state.usageStats.savedQuizzes} cuestionarios",
                Icons.AutoMirrored.Outlined.FactCheck,
            ) {
                viewModel.openSavedQuizzes()
            },
            HubTool("Mis errores", "Repasar falladas", Icons.AutoMirrored.Outlined.HelpOutline) {
                viewModel.startMistakesReview()
            },
        )
    }

    // `docTools` no depende de ningún campo del estado: se construye una sola vez.
    val docTools = remember(viewModel, onScanOcrCamera, onScanOcrGallery) {
        listOf(
            HubTool("Preguntar", "Q&A con citas", Icons.Outlined.Description) {
                viewModel.openSourcePicker("¿A qué texto preguntas?", SourcePurpose.DOC_QA)
            },
            HubTool("Escanear OCR", "Foto a texto", Icons.Outlined.DocumentScanner) {
                onScanOcrCamera()
            },
            HubTool("OCR galería", "Leer una imagen", Icons.Outlined.ImageSearch) {
                onScanOcrGallery()
            },
            HubTool("Mapa conceptual", "Visual e interactivo", Icons.Outlined.Hub) {
                viewModel.openSourcePicker("Mapa conceptual de…", SourcePurpose.MIND_MAP)
            },
            HubTool("Resumir", "Puntos clave", Icons.Outlined.Summarize) {
                viewModel.openDocPicker("Resumir documento", DocPurpose.SUMMARY)
            },
            HubTool("Comparar dos", "Diferencias clave", Icons.AutoMirrored.Outlined.CompareArrows) {
                viewModel.openDocPicker("Primer documento", DocPurpose.COMPARE_FIRST)
            },
            HubTool("Procedimiento", "Pasos numerados", Icons.Outlined.FormatListNumbered) {
                viewModel.openDocPicker("Ficha de procedimiento", DocPurpose.PROCEDURE)
            },
            HubTool("Tareas", "Historial y progreso", Icons.Outlined.TaskAlt) {
                viewModel.openTasksList()
            },
        )
    }

    // `createAndSystemTools` depende de: totalNotes, imageStudio.models.size,
    // isModelLoaded, autoPowerSaver y la presencia del callback de generador.
    val createAndSystemTools = remember(
        viewModel,
        onOpenAgentGenerator,
        state.usageStats.totalNotes,
        state.imageStudio.models.size,
        state.isModelLoaded,
        state.settings.autoPowerSaver,
    ) {
        buildList {
            add(
                HubTool(
                    "Notas rápidas",
                    "${state.usageStats.totalNotes} con #etiquetas",
                    Icons.AutoMirrored.Outlined.StickyNote2,
                ) {
                    viewModel.openNotes()
                },
            )
            add(
                HubTool("Historias", "Juego interactivo", Icons.Outlined.AutoStories) {
                    viewModel.openStories()
                },
            )
            add(
                HubTool(
                    "Estudio Imagen",
                    if (state.imageStudio.models.isEmpty()) "QNN · Offline" else "${state.imageStudio.models.size} modelos",
                    Icons.Outlined.Brush,
                    badge = "Estudio",
                    badgeIsWarning = false,
                ) {
                    viewModel.openImageStudio()
                },
            )
            add(
                HubTool(
                    "Video Local",
                    "HTTPS · Sin anuncios",
                    Icons.Outlined.SmartDisplay,
                    badge = "Nuevo",
                    badgeIsWarning = false,
                ) {
                    viewModel.openVideoStudio()
                },
            )
            add(
                HubTool(
                    "Buscador Seguro",
                    "Web limpia · Sin JS",
                    Icons.Outlined.TravelExplore,
                    badge = "Escudo",
                    badgeIsWarning = false,
                ) {
                    viewModel.openSafeSearch()
                },
            )
            add(
                HubTool(
                    "NeriPlayer",
                    "Música local y TeleDrive",
                    Icons.Outlined.MusicNote,
                    badge = "Audio",
                    badgeIsWarning = false,
                ) {
                    viewModel.openNeriPlayer()
                },
            )
            add(
                HubTool(
                    "Galería",
                    "Fotos y videos · TeleDrive",
                    Icons.Outlined.PhotoLibrary,
                    badge = "Nuevo",
                    badgeIsWarning = false,
                ) {
                    viewModel.openMediaGallery()
                },
            )
            add(
                HubTool(
                    "Gestor de archivos",
                    "Local, nube y ZIP",
                    Icons.Outlined.FolderOpen,
                    badge = "Nuevo",
                    badgeIsWarning = false,
                ) {
                    viewModel.openFileManager()
                },
            )
            add(
                HubTool(
                    "TeleDrive",
                    "Nube cifrada sin duplicados",
                    Icons.Outlined.CloudDone,
                    badge = "Bóveda",
                    badgeIsWarning = false,
                ) {
                    viewModel.openTeleDrive()
                },
            )
            add(
                HubTool(
                    "Claves IA Nube",
                    "Agentes y Consejo IA",
                    Icons.Outlined.VpnKey,
                    badge = "Bóveda",
                    badgeIsWarning = false,
                ) {
                    viewModel.openCloudAiVault()
                },
            )
            add(
                HubTool("Prompt Studio", "Mejorar prompts", Icons.Outlined.AutoFixHigh) {
                    viewModel.openPromptStudio()
                },
            )
            if (onOpenAgentGenerator != null) {
                add(
                    HubTool(
                        "Crear agentes",
                        "10 aleatorios o por idea",
                        Icons.Outlined.AutoAwesome,
                        badge = "Nuevo",
                        badgeIsWarning = false,
                    ) { onOpenAgentGenerator() },
                )
            }
            add(
                HubTool(
                    "Velocidad y RAM",
                    if (state.isModelLoaded) "Cargado en RAM" else "Diagnóstico",
                    Icons.Outlined.Speed,
                ) {
                    viewModel.openModelStatus()
                },
            )
            add(
                HubTool("Limpiar espacio", "Temporales y caché", Icons.Outlined.CleaningServices) {
                    viewModel.openStorageCleaner()
                },
            )
            add(
                HubTool(
                    "Ahorro auto",
                    if (state.settings.autoPowerSaver) "Activado" else "Apagado",
                    Icons.Outlined.BatterySaver,
                ) {
                    viewModel.updateSettings { it.copy(autoPowerSaver = !it.autoPowerSaver) }
                },
            )
        }
    }

    val allSystem = createAndSystemTools.associateBy { it.title }
    fun pick(vararg titles: String) = titles.mapNotNull { allSystem[it] }

    val modules = listOf(
        HubModule(
            "Estudio y documentos", "Entrenador, cuestionarios, OCR y notas", Icons.Outlined.School,
            studyTools + docTools + pick("Notas rápidas", "Historias"),
        ),
        HubModule(
            "Multimedia", "Fotos, música, video e imagen", Icons.Outlined.PhotoLibrary,
            pick("Galería", "NeriPlayer", "Video Local", "Estudio Imagen"),
        ),
        HubModule(
            "Archivos y nube", "TeleDrive, archivos y limpieza", Icons.Outlined.FolderOpen,
            pick("TeleDrive", "Gestor de archivos", "Limpiar espacio"),
        ),
        HubModule(
            "IA y seguridad", "Claves, búsqueda, agentes y rendimiento", Icons.Outlined.Shield,
            pick("Claves IA Nube", "Buscador Seguro", "Crear agentes", "Prompt Studio", "Velocidad y RAM", "Ahorro auto"),
        ),
    )

    val snap = state.imageStudio.thermalSnapshot
    val severity = ThermalGuard.thermalSeverity(
        statusLevel = snap.statusLevel,
        batteryTempC = snap.batteryTempC,
        pauseTempC = state.settings.thermalPauseTempC,
    )
    val (statusText, statusColor) = when {
        severity >= 2 -> "Caliente" to MaterialTheme.colorScheme.error
        state.isModelLoaded -> "En RAM" to extra.accent
        state.isModelPresent -> "Modelo local · ${state.modelSizeMb} MB" to extra.accent
        else -> "Sin modelo" to extra.mutedText
    }

    fun tap(action: () -> Unit) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        action()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Hub", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onSurface)
        Surface(
            shape = RoundedCornerShape(50),
            color = extra.accentSoft,
            modifier = Modifier
                .pressScale()
                .clip(RoundedCornerShape(50))
                .clickable { tap { viewModel.openModelStatus() } }
                .animateContentSize(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AliveStatusOrb(active = state.isModelLoaded, color = statusColor)
                Text(statusText, style = MaterialTheme.typography.labelLarge)
            }
        }

        state.pendingSessions.forEach { session ->
            HubRow(HubTool(session.label, "Continuar donde lo dejaste", Icons.Outlined.PlayArrow) {
                viewModel.resumePendingSession(session.type)
            }, ::tap)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickAccess("OCR", "Cámara", Icons.Outlined.DocumentScanner, Modifier.weight(1f)) { tap(onScanOcrCamera) }
            QuickAccess("TeleDrive", "Nube", Icons.Outlined.CloudDone, Modifier.weight(1f)) { tap { viewModel.openTeleDrive() } }
            QuickAccess("Espacio", "Todo junto", Icons.Outlined.FolderOpen, Modifier.weight(1f)) { tap { viewModel.openUnifiedSpace() } }
        }

        modules.forEach { module ->
            val badge = if (module.title.startsWith("Estudio") && state.mistakesCount > 0) "${state.mistakesCount} err." else null
            HubRow(
                HubTool(module.title, module.subtitle, module.icon, badge, badge != null) { openModule = module.title },
                ::tap,
            )
        }
    }

    modules.firstOrNull { it.title == openModule }?.let { module ->
        ModalBottomSheet(onDismissRequest = { openModule = null }) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(module.title, style = MaterialTheme.typography.titleLarge)
                module.tools.forEach { tool ->
                    HubRow(tool.copy(onClick = { openModule = null; tool.onClick() }), ::tap)
                }
            }
        }
    }
}

@Composable
private fun HubRow(tool: HubTool, tap: (() -> Unit) -> Unit) {
    val extra = LocalChatColors.current
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale()
            .border(1.dp, extra.border, shape)
            .clip(shape)
            .clickable { tap(tool.onClick) },
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(tool.icon, null, tint = extra.accent, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(tool.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                Text(tool.subtitle, style = MaterialTheme.typography.bodySmall, color = extra.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (tool.badge != null) {
                Text(
                    tool.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (tool.badgeIsWarning) MaterialTheme.colorScheme.error else extra.accent,
                )
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = extra.mutedText)
        }
    }
}

@Composable
private fun QuickAccess(title: String, subtitle: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val extra = LocalChatColors.current
    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = extra.accentSoft,
        modifier = modifier.pressScale().clip(shape).clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = extra.accent)
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = extra.mutedText)
        }
    }
}
