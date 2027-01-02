package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.PermMedia
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Shield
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.image.ThermalGuard
import com.example.ui.components.AliveStatusOrb
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.DocPurpose
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.MediaCenterTab
import com.example.ui.viewmodel.SourcePurpose
import com.example.ui.viewmodel.openCloudAiVault
import com.example.ui.viewmodel.openDocPicker
import com.example.ui.viewmodel.openFileManager
import com.example.ui.viewmodel.openImageStudio
import com.example.ui.viewmodel.openLibrary
import com.example.ui.viewmodel.openMediaCenter
import com.example.ui.viewmodel.openModelStatus
import com.example.ui.viewmodel.openNotes
import com.example.ui.viewmodel.openSafeSearch
import com.example.ui.viewmodel.openSavedQuizzes
import com.example.ui.viewmodel.openSourcePicker
import com.example.ui.viewmodel.openStorageCleaner
import com.example.ui.viewmodel.openStories
import com.example.ui.viewmodel.openTasksList
import com.example.ui.viewmodel.resumePendingSession
import com.example.ui.viewmodel.startFlashcards
import com.example.ui.viewmodel.startMistakesReview
import com.example.ui.viewmodel.updateSettings

private data class HubTool(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badge: String? = null,
    val badgeIsWarning: Boolean = false,
    val testTag: String? = null,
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

    val studyAndNotesTools = remember(
        viewModel,
        onScanOcrCamera,
        onScanOcrGallery,
        state.mistakesCount,
        state.usageStats.savedQuizzes,
        state.usageStats.totalNotes,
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
            HubTool("Tarjetas 3D", "Repetición espaciada", Icons.Outlined.Style) {
                viewModel.startFlashcards()
            },
            HubTool("Guardados", "${state.usageStats.savedQuizzes} cuestionarios", Icons.AutoMirrored.Outlined.FactCheck) {
                viewModel.openSavedQuizzes()
            },
            HubTool("Mis errores", "Repasar falladas", Icons.AutoMirrored.Outlined.HelpOutline) {
                viewModel.startMistakesReview()
            },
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
            HubTool("Notas rápidas", "${state.usageStats.totalNotes} con #etiquetas", Icons.AutoMirrored.Outlined.StickyNote2) {
                viewModel.openNotes()
            },
            HubTool("Historias", "Juego interactivo", Icons.Outlined.AutoStories) {
                viewModel.openStories()
            },
        )
    }

    val systemTools = remember(
        viewModel,
        onOpenAgentGenerator,
        state.isModelLoaded,
        state.settings.autoPowerSaver,
    ) {
        buildList {
            add(
                HubTool("Claves IA Nube", "Agentes y Consejo IA", Icons.Outlined.VpnKey) {
                    viewModel.openCloudAiVault()
                },
            )
            add(
                HubTool("Buscador Seguro", "Web limpia · Sin JS", Icons.Outlined.TravelExplore) {
                    viewModel.openSafeSearch()
                },
            )
            if (onOpenAgentGenerator != null) {
                add(
                    HubTool("Crear agentes", "10 aleatorios o por idea", Icons.Outlined.AutoAwesome) {
                        onOpenAgentGenerator()
                    },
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

    val modules = remember(studyAndNotesTools, systemTools) {
        listOf(
            HubModule(
                title = "Estudio y notas",
                subtitle = "Entrenador, cuestionarios, OCR y notas",
                icon = Icons.Outlined.School,
                tools = studyAndNotesTools,
            ),
            HubModule(
                title = "Sistema e IA",
                subtitle = "Claves, búsqueda segura, agentes y RAM",
                icon = Icons.Outlined.Shield,
                tools = systemTools,
            ),
        )
    }

    val snap = state.imageStudio.thermalSnapshot
    val severity = ThermalGuard.thermalSeverity(
        statusLevel = snap.statusLevel,
        batteryTempC = snap.batteryTempC,
        pauseTempC = state.settings.thermalPauseTempC,
    )
    val (statusText, statusColor) = when {
        severity >= 2 -> "Caliente" to MaterialTheme.colorScheme.error
        state.isModelLoaded -> "En RAM" to extra.accent
        state.isModelPresent -> "Local · ${state.modelSizeMb} MB" to extra.accent
        else -> "Sin modelo" to extra.mutedText
    }

    fun tap(action: () -> Unit) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        action()
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Hub",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = extra.accentSoft,
                    modifier = Modifier
                        .pressScale()
                        .clip(RoundedCornerShape(50))
                        .clickable { tap { viewModel.openModelStatus() } }
                        .animateContentSize()
                        .testTag("hub_status_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AliveStatusOrb(active = state.isModelLoaded, color = statusColor)
                        Text(statusText, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            state.pendingSessions.forEach { session ->
                HubRow(
                    tool = HubTool(
                        title = session.label,
                        subtitle = "Continuar donde lo dejaste",
                        icon = Icons.Outlined.PlayArrow,
                    ) {
                        viewModel.resumePendingSession(session.type)
                    },
                    tap = ::tap,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickAccessTile(
                    title = "Archivos",
                    subtitle = "Local + Nube",
                    icon = Icons.Outlined.FolderOpen,
                    testTag = "hub_quick_files",
                    modifier = Modifier.weight(1f),
                ) { tap { viewModel.openFileManager() } }
                QuickAccessTile(
                    title = "Media",
                    subtitle = "Foto·Vid·Mús",
                    icon = Icons.Outlined.PermMedia,
                    testTag = "hub_quick_media",
                    modifier = Modifier.weight(1f),
                ) { tap { viewModel.openMediaCenter(MediaCenterTab.ALL) } }
                QuickAccessTile(
                    title = "Estudio IA",
                    subtitle = "Imagen+Prompt",
                    icon = Icons.Outlined.Brush,
                    testTag = "hub_quick_studio",
                    modifier = Modifier.weight(1f),
                ) { tap { viewModel.openImageStudio() } }
            }

            HubRow(
                tool = HubTool(
                    title = "Documentos y skills",
                    subtitle = "${state.documents.size} documentos · ${state.skills.size} skills",
                    icon = Icons.Outlined.LibraryBooks,
                    testTag = "hub_library_row",
                ) {
                    viewModel.openLibrary()
                },
                tap = ::tap,
            )

            modules.forEach { module ->
                val badge = if (module.title == "Estudio y notas" && state.mistakesCount > 0) {
                    "${state.mistakesCount} err."
                } else {
                    null
                }
                HubRow(
                    tool = HubTool(
                        title = module.title,
                        subtitle = module.subtitle,
                        icon = module.icon,
                        badge = badge,
                        badgeIsWarning = badge != null,
                        testTag = if (module.title == "Estudio y notas") "hub_study_row" else "hub_system_row",
                    ) { openModule = module.title },
                    tap = ::tap,
                )
            }
        }
    }

    modules.firstOrNull { it.title == openModule }?.let { module ->
        ModalBottomSheet(onDismissRequest = { openModule = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .align(Alignment.CenterHorizontally)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = module.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(bottom = 4.dp),
                )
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
            .then(if (tool.testTag != null) Modifier.testTag(tool.testTag) else Modifier)
            .pressScale()
            .border(1.dp, extra.border, shape)
            .clip(shape)
            .clickable { tap(tool.onClick) },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(tool.icon, contentDescription = null, tint = extra.accent, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    tool.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    tool.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (tool.badge != null) {
                Text(
                    tool.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (tool.badgeIsWarning) MaterialTheme.colorScheme.error else extra.accent,
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = extra.mutedText)
        }
    }
}

@Composable
private fun QuickAccessTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val extra = LocalChatColors.current
    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = extra.accentSoft,
        modifier = modifier
            .testTag(testTag)
            .pressScale()
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = title, tint = extra.accent, modifier = Modifier.size(26.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = extra.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
