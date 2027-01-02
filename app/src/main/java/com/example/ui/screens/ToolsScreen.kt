package com.example.ui.screens

import com.example.ui.viewmodel.openNotes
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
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
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.components.SectionHeader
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
import com.example.ui.viewmodel.openVideoStudio
import com.example.ui.viewmodel.updateSettings

private data class BentoTool(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badge: String? = null,
    val badgeIsWarning: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
fun ToolsScreen(
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    onScanOcrCamera: () -> Unit,
    onScanOcrGallery: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAgentGenerator: (() -> Unit)? = null,
) {
    val extra = LocalChatColors.current
    val previewHero = if (LocalInspectionMode.current) painterResource(R.drawable.img_hero_local_ai) else null

    // Las 3 listas de herramientas se construyen dentro de `remember(...)` con keys
    // precisas: antes se recreaban ~22 objetos BentoTool + 22 lambdas en CADA
    // recomposición de la pantalla (ej: al cambiar cualquier campo de MainUiState).
    //
    // `studyTools` depende de `mistakesCount` y `usageStats.savedQuizzes`.
    val studyTools = remember(
        viewModel,
        state.mistakesCount,
        state.usageStats.savedQuizzes,
    ) {
        listOf(
            BentoTool("Entrenador", "Práctica con casos reales", Icons.Outlined.FitnessCenter) {
                viewModel.openDocPicker("Entrenar con documento", DocPurpose.TRAINER)
            },
            BentoTool("Hora pico", "20 s por decisión", Icons.Outlined.Timer) {
                viewModel.openDocPicker("Hora pico con", DocPurpose.RUSH_HOUR)
            },
            BentoTool(
                "Cuestionario",
                "Repasa tus apuntes",
                Icons.Outlined.Quiz,
                badge = if (state.mistakesCount > 0) "${state.mistakesCount} err." else null,
                badgeIsWarning = true,
            ) {
                viewModel.openSourcePicker("Cuestionario de…", SourcePurpose.QUIZ)
            },
            BentoTool(
                "Tarjetas 3D",
                "Repetición espaciada",
                Icons.Outlined.Style,
            ) {
                viewModel.startFlashcards()
            },
            BentoTool(
                "Guardados",
                "${state.usageStats.savedQuizzes} cuestionarios",
                Icons.AutoMirrored.Outlined.FactCheck,
            ) {
                viewModel.openSavedQuizzes()
            },
            BentoTool("Mis errores", "Repasar falladas", Icons.AutoMirrored.Outlined.HelpOutline) {
                viewModel.startMistakesReview()
            },
        )
    }

    // `docTools` no depende de ningún campo del estado: se construye una sola vez.
    val docTools = remember(viewModel, onScanOcrCamera, onScanOcrGallery) {
        listOf(
            BentoTool("Preguntar", "Q&A con citas", Icons.Outlined.Description) {
                viewModel.openSourcePicker("¿A qué texto preguntas?", SourcePurpose.DOC_QA)
            },
            BentoTool("Escanear OCR", "Foto a texto", Icons.Outlined.DocumentScanner) {
                onScanOcrCamera()
            },
            BentoTool("OCR galería", "Leer una imagen", Icons.Outlined.ImageSearch) {
                onScanOcrGallery()
            },
            BentoTool("Mapa conceptual", "Visual e interactivo", Icons.Outlined.Hub) {
                viewModel.openSourcePicker("Mapa conceptual de…", SourcePurpose.MIND_MAP)
            },
            BentoTool("Resumir", "Puntos clave", Icons.Outlined.Summarize) {
                viewModel.openDocPicker("Resumir documento", DocPurpose.SUMMARY)
            },
            BentoTool("Comparar dos", "Diferencias clave", Icons.AutoMirrored.Outlined.CompareArrows) {
                viewModel.openDocPicker("Primer documento", DocPurpose.COMPARE_FIRST)
            },
            BentoTool("Procedimiento", "Pasos numerados", Icons.Outlined.FormatListNumbered) {
                viewModel.openDocPicker("Ficha de procedimiento", DocPurpose.PROCEDURE)
            },
            BentoTool("Tareas", "Historial y progreso", Icons.Outlined.TaskAlt) {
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
                BentoTool(
                    "Notas rápidas",
                    "${state.usageStats.totalNotes} con #etiquetas",
                    Icons.AutoMirrored.Outlined.StickyNote2,
                ) {
                    viewModel.openNotes()
                },
            )
            add(
                BentoTool("Historias", "Juego interactivo", Icons.Outlined.AutoStories) {
                    viewModel.openStories()
                },
            )
            add(
                BentoTool(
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
                BentoTool(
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
                BentoTool(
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
                BentoTool(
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
                BentoTool(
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
                BentoTool(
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
                BentoTool(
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
                BentoTool(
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
                BentoTool("Prompt Studio", "Mejorar prompts", Icons.Outlined.AutoFixHigh) {
                    viewModel.openPromptStudio()
                },
            )
            if (onOpenAgentGenerator != null) {
                add(
                    BentoTool(
                        "Crear agentes",
                        "10 aleatorios o por idea",
                        Icons.Outlined.AutoAwesome,
                        badge = "Nuevo",
                        badgeIsWarning = false,
                    ) { onOpenAgentGenerator() },
                )
            }
            add(
                BentoTool(
                    "Velocidad y RAM",
                    if (state.isModelLoaded) "Cargado en RAM" else "Diagnóstico",
                    Icons.Outlined.Speed,
                ) {
                    viewModel.openModelStatus()
                },
            )
            add(
                BentoTool("Limpiar espacio", "Temporales y caché", Icons.Outlined.CleaningServices) {
                    viewModel.openStorageCleaner()
                },
            )
            add(
                BentoTool(
                    "Ahorro auto",
                    if (state.settings.autoPowerSaver) "Activado" else "Apagado",
                    Icons.Outlined.BatterySaver,
                ) {
                    viewModel.updateSettings { it.copy(autoPowerSaver = !it.autoPowerSaver) }
                },
            )
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(
                    text = "Herramientas",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Estudio, OCR, creación y diagnóstico 100% local",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                )
            }
        }

        // Hero Stats Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .height(148.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable { viewModel.openModelStatus() },
            ) {
                AsyncImage(
                    model = R.drawable.img_hero_local_ai,
                    contentDescription = "Resumen de uso local",
                    placeholder = previewHero,
                    error = previewHero,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFF0A1014).copy(alpha = 0.55f),
                                    Color(0xFF0A1014).copy(alpha = 0.88f),
                                ),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Resumen local",
                            style = MaterialTheme.typography.titleMedium.copy(color = Color.White, fontWeight = FontWeight.Bold),
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color(0xFF00B894).copy(alpha = 0.25f),
                        ) {
                            Text(
                                text = if (state.isModelPresent) "${state.modelSizeMb} MB" else "Sin modelo",
                                style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFF6EE7B7)),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        HeroStat("Mensajes", state.usageStats.totalMessages.toString())
                        HeroStat("Docs", state.usageStats.totalDocs.toString())
                        HeroStat("Skills", state.usageStats.totalSkills.toString())
                        HeroStat("Quizzes", state.usageStats.savedQuizzes.toString())
                    }
                }
            }
        }

        // Pending Resume Sessions
        if (state.pendingSessions.isNotEmpty()) {
            item {
                Spacer(Modifier.height(10.dp))
                SectionHeader("Continuar donde lo dejaste")
            }
            state.pendingSessions.forEach { session ->
                item(key = "pending_${session.type}") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = extra.accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { viewModel.resumePendingSession(session.type) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.PlayArrow, null, tint = extra.onAccent)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = session.label,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = extra.onAccent),
                            )
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(10.dp))
            SectionHeader("Estudio y práctica")
            BentoGrid(tools = studyTools)
        }

        item {
            Spacer(Modifier.height(8.dp))
            SectionHeader("Documentos y OCR")
            BentoGrid(tools = docTools)
        }

        item {
            Spacer(Modifier.height(8.dp))
            SectionHeader("Creación y sistema")
            BentoGrid(tools = createAndSystemTools)
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String) {
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium.copy(
                color = Color.White,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(color = Color.White.copy(alpha = 0.72f)),
        )
    }
}

@Composable
private fun BentoGrid(tools: List<BentoTool>) {
    val extra = LocalChatColors.current
    // `chunked(2)` crea una List<List<>> nueva en cada recomposición. Memoizamos
    // por la lista de entrada.
    val chunks = remember(tools) { tools.chunked(2) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        chunks.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { tool ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, extra.border, RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = tool.onClick),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(extra.accentSoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(tool.icon, null, tint = extra.accent, modifier = Modifier.size(20.dp))
                                }
                                if (tool.badge != null) {
                                    val badgeBg = if (tool.badgeIsWarning) MaterialTheme.colorScheme.error.copy(alpha = 0.14f) else extra.accentSoft
                                    val badgeFg = if (tool.badgeIsWarning) MaterialTheme.colorScheme.error else extra.accent
                                    Surface(color = badgeBg, shape = RoundedCornerShape(8.dp)) {
                                        Text(
                                            text = tool.badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = badgeFg,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Column {
                                Text(
                                    text = tool.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = tool.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extra.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
