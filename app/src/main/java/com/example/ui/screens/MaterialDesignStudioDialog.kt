package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AppSettings
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentAmethyst
import com.example.ui.theme.AccentCobalt
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.LocalChatColors
import kotlin.math.roundToInt

private val designModes = listOf(0 to "Sistema", 1 to "Claro", 2 to "Oscuro")
private val designPalettes = listOf(
    AccentEmerald to "Esmeralda",
    AccentCobalt to "Azul",
    AccentAmethyst to "Morado",
    AccentAmber to "Ámbar",
)

/**
 * Editor visual único. Actualiza AppSettings, que alimenta ChatLocalTheme en la raíz
 * de MainActivity; por eso el cambio se refleja también en chats, galería, archivos,
 * herramientas y reproductores sin mantener temas paralelos por pantalla.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaterialDesignStudioDialog(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val extra = LocalChatColors.current
    var draftFontScale by remember(settings.fontScale) { mutableFloatStateOf(settings.fontScale.coerceIn(0.85f, 1.35f)) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Palette, contentDescription = null, tint = extra.accent)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Estudio visual", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("Un solo estilo para toda la aplicación", style = MaterialTheme.typography.bodySmall, color = extra.mutedText)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cerrar")
                    }
                }

                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().border(1.dp, extra.border, RoundedCornerShape(24.dp)),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Vista previa", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("La paleta y la tipografía se actualizan en el resto de la app.", style = MaterialTheme.typography.bodySmall, color = extra.mutedText)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = extra.accent,
                                    contentColor = extra.onAccent,
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text("Acción principal", Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge)
                                }
                                Surface(
                                    color = extra.accentSoft,
                                    contentColor = extra.accent,
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text("Elemento activo", Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Modo de pantalla", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            designModes.forEach { (mode, label) ->
                                FilterChip(
                                    selected = settings.themeMode == mode,
                                    onClick = { onUpdate(settings.copy(themeMode = mode)) },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = extra.accentSoft,
                                        selectedLabelColor = extra.accent,
                                    ),
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Color de acento", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            designPalettes.forEachIndexed { index, (swatch, label) ->
                                val selected = settings.accentIndex == index
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Surface(
                                        modifier = Modifier.size(46.dp).clip(CircleShape)
                                            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            .clickable { onUpdate(settings.copy(accentIndex = index)) },
                                        color = swatch,
                                        shape = CircleShape,
                                    ) {
                                        if (selected) Icon(Icons.Outlined.Check, contentDescription = "Seleccionado: $label", tint = Color.White, modifier = Modifier.padding(12.dp))
                                    }
                                    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) extra.accent else extra.mutedText)
                                }
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                FilterChip(
                                    selected = settings.accentIndex == 4,
                                    onClick = { onUpdate(settings.copy(accentIndex = 4)) },
                                    label = { Text("Dinámico · sistema") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = extra.accentSoft,
                                        selectedLabelColor = extra.accent,
                                    ),
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Escala de texto", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("${(draftFontScale * 100).roundToInt()}%", color = extra.accent, style = MaterialTheme.typography.labelLarge)
                        }
                        Slider(
                            value = draftFontScale,
                            onValueChange = { draftFontScale = it },
                            onValueChangeFinished = { onUpdate(settings.copy(fontScale = draftFontScale)) },
                            valueRange = 0.85f..1.35f,
                            steps = 9,
                        )
                        Text("Ajusta títulos, textos, etiquetas y controles tipográficos de toda la interfaz.", style = MaterialTheme.typography.bodySmall, color = extra.mutedText)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Modo compacto en chats", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("Reduce el espacio entre mensajes para mostrar más contenido.", style = MaterialTheme.typography.bodySmall, color = extra.mutedText)
                        }
                        Switch(
                            checked = settings.compactMode,
                            onCheckedChange = { onUpdate(settings.copy(compactMode = it)) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            draftFontScale = 1f
                            onUpdate(settings.copy(themeMode = 0, accentIndex = 0, fontScale = 1f))
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Text("Restablecer")
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                    ) {
                        Text("Listo")
                    }
                }
            }
        }
    }
}
