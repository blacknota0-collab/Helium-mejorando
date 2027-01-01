#!/usr/bin/env python3
"""Apply the Material ecosystem enhancement to the matching Android project."""
from pathlib import Path
import shutil
import sys

ROOT = Path(__file__).resolve().parent
PROJECT = Path.cwd()


def replace_once(path: str, old: str, new: str, description: str) -> None:
    target = PROJECT / path
    if not target.exists():
        raise SystemExit(f"No se encontró {path}; ejecuta el script desde la raíz del repositorio.")
    source = target.read_text(encoding="utf-8")
    if new in source:
        print(f"[ya aplicado] {description}")
        return
    count = source.count(old)
    if count != 1:
        raise SystemExit(f"No se pudo aplicar {description}: se esperaba un punto de inserción, encontrados {count} en {path}.")
    target.write_text(source.replace(old, new, 1), encoding="utf-8")
    print(f"[aplicado] {description}")


# 1) Estudio visual: copia la pantalla nueva al paquete UI existente.
studio_src = ROOT / "app/src/main/java/com/example/ui/screens/MaterialDesignStudioDialog.kt"
studio_dst = PROJECT / "app/src/main/java/com/example/ui/screens/MaterialDesignStudioDialog.kt"
studio_dst.parent.mkdir(parents=True, exist_ok=True)
if studio_dst.exists():
    existing = studio_dst.read_text(encoding="utf-8")
    if existing != studio_src.read_text(encoding="utf-8"):
        raise SystemExit(f"{studio_dst} ya existe con contenido distinto; no se sobrescribe.")
else:
    shutil.copy2(studio_src, studio_dst)
    print("[aplicado] nuevo Estudio visual global")

# 2) Profile: abre el mismo estudio desde Apariencia y pantalla.
profile = "app/src/main/java/com/example/ui/screens/ProfileScreen.kt"
replace_once(
    profile,
    '    var newFactText by remember { mutableStateOf("") }\n',
    '    var newFactText by remember { mutableStateOf("") }\n'
    '    var showDesignStudio by remember { mutableStateOf(false) }\n'
    '    if (showDesignStudio) MaterialDesignStudioDialog(\n'
    '        settings = state.settings,\n'
    '        onUpdate = { updated -> viewModel.updateSettings { current -> current.copy(\n'
    '            themeMode = updated.themeMode, accentIndex = updated.accentIndex,\n'
    '            fontScale = updated.fontScale, compactMode = updated.compactMode,\n'
    '        ) } },\n'
    '        onDismiss = { showDesignStudio = false },\n'
    '    )\n',
    "abrir Estudio visual desde Perfil",
)
replace_once(
    profile,
    '                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {\n                    Text("Tema", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))\n',
    '                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {\n'
    '                    Button(\n'
    '                        onClick = { showDesignStudio = true },\n'
    '                        modifier = Modifier.fillMaxWidth(),\n'
    '                        colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),\n'
    '                    ) {\n'
    '                        Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(18.dp))\n'
    '                        Spacer(Modifier.width(8.dp))\n'
    '                        Text("Abrir Estudio visual")\n'
    '                    }\n'
    '                    Text("Tema", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))\n',
    "añadir acceso al Estudio visual en Apariencia",
)

# 3) Tools: acceso como herramienta independiente.
tools = "app/src/main/java/com/example/ui/screens/ToolsScreen.kt"
replace_once(
    tools,
    'import androidx.compose.material.icons.outlined.TravelExplore\n',
    'import androidx.compose.material.icons.outlined.TravelExplore\nimport androidx.compose.material.icons.outlined.Tune\n',
    "importar icono del Estudio visual",
)
replace_once(
    tools,
    '    if (showAiGroup) com.example.ui.screens.aigroup.AiGroupChatDialog(viewModel::runLocalAiForRouter) { showAiGroup = false }\n',
    '    if (showAiGroup) com.example.ui.screens.aigroup.AiGroupChatDialog(viewModel::runLocalAiForRouter) { showAiGroup = false }\n'
    '    var showDesignStudio by remember { androidx.compose.runtime.mutableStateOf(false) }\n'
    '    if (showDesignStudio) MaterialDesignStudioDialog(\n'
    '        settings = state.settings,\n'
    '        onUpdate = { updated -> viewModel.updateSettings { current -> current.copy(\n'
    '            themeMode = updated.themeMode, accentIndex = updated.accentIndex,\n'
    '            fontScale = updated.fontScale, compactMode = updated.compactMode,\n'
    '        ) } },\n'
    '        onDismiss = { showDesignStudio = false },\n'
    '    )\n',
    "conectar el Estudio visual a Herramientas",
)
replace_once(
    tools,
    '            add(\n                BentoTool("Galería", "Fotos, videos y música", Icons.Outlined.FolderOpen) {\n',
    '            add(\n                BentoTool("Estudio visual", "Tema global y legibilidad", Icons.Outlined.Tune) {\n'
    '                    showDesignStudio = true\n'
    '                },\n'
    '            )\n'
    '            add(\n                BentoTool("Galería", "Fotos, videos y música", Icons.Outlined.FolderOpen) {\n',
    "añadir Estudio visual al catálogo de herramientas",
)

# 4) Gallery: divide fotos/vídeos, mantiene búsqueda, álbumes y biblioteca; añade orden.
gallery = "app/src/main/java/com/example/ui/screens/media/GalleryScreen.kt"
replace_once(
    gallery,
    '    var tab by remember { mutableIntStateOf(0) }\n',
    '    var tab by remember { mutableIntStateOf(0) }\n'
    '    var newestFirst by remember { mutableStateOf(true) }\n'
    '    var showSortMenu by remember { mutableStateOf(false) }\n',
    "estado de orden de la galería",
)
replace_once(
    gallery,
    '    val visual = alive.filter { it.category != ExplorerFileCategory.AUDIO }\n\n'
    '    val current = view\n',
    '    val visualAll = alive.filter { it.category != ExplorerFileCategory.AUDIO }\n'
    '    val visual = if (newestFirst) visualAll.sortedByDescending { it.dateMs } else visualAll.sortedBy { it.dateMs }\n\n'
    '    val current = view\n',
    "ordenar los medios por fecha",
)
replace_once(
    gallery,
    '        tab == 1 -> visual.filter {\n'
    '            val text = "${it.fileName} ${it.originLabel} ${it.category.label} ${dateLabel(it.dateMs, false)}"\n'
    '            query.isBlank() || text.contains(query.trim(), ignoreCase = true)\n'
    '        }\n'
    '        else -> visual\n',
    '        tab == 0 -> visual.filter { it.category == ExplorerFileCategory.PHOTO }\n'
    '        tab == 1 -> visual.filter { it.category == ExplorerFileCategory.VIDEO }\n'
    '        tab == 2 -> visual.filter {\n'
    '            val text = "${it.fileName} ${it.originLabel} ${it.category.label} ${dateLabel(it.dateMs, false)}"\n'
    '            query.isBlank() || text.contains(query.trim(), ignoreCase = true)\n'
    '        }\n'
    '        else -> visual\n',
    "separar fotos, vídeos y búsqueda",
)
replace_once(
    gallery,
    '                    else -> listOf("Fotos", "Buscar", "Álbumes", "Biblioteca")[tab]\n',
    '                    else -> listOf("Fotos", "Vídeos", "Buscar", "Álbumes", "Biblioteca")[tab]\n',
    "actualizar títulos de pestañas de galería",
)
replace_once(
    gallery,
    '                            IconButton({ showSettings = true }) { Icon(Icons.Outlined.Settings, "Ajustes") }\n',
    '                            if (view == null && tab in 0..2) {\n'
    '                                Box {\n'
    '                                    IconButton({ showSortMenu = true }) { Icon(Icons.Outlined.Sort, "Ordenar") }\n'
    '                                    DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {\n'
    '                                        DropdownMenuItem(text = { Text("Más recientes") }, onClick = { newestFirst = true; showSortMenu = false })\n'
    '                                        DropdownMenuItem(text = { Text("Más antiguas") }, onClick = { newestFirst = false; showSortMenu = false })\n'
    '                                    }\n'
    '                                }\n'
    '                            }\n'
    '                            IconButton({ showSettings = true }) { Icon(Icons.Outlined.Settings, "Ajustes") }\n',
    "añadir orden cronológico a la galería",
)
replace_once(
    gallery,
    '                if (tab == 1 && view == null) {\n',
    '                if (tab == 2 && view == null) {\n',
    "mover la búsqueda a su pestaña nueva",
)
replace_once(
    gallery,
    '                        view == null && tab == 2 -> AlbumList(\n',
    '                        view == null && tab == 3 -> AlbumList(\n',
    "mover álbumes a la cuarta pestaña",
)
replace_once(
    gallery,
    '                        view == null && tab == 3 -> AlbumList(\n'
    '                            listOf(\n'
    '                                Triple("fav", "Favoritos", alive.count { it.localPath in favorites }),\n',
    '                        view == null && tab == 4 -> AlbumList(\n'
    '                            listOf(\n'
    '                                Triple("fav", "Favoritos", alive.count { it.localPath in favorites }),\n',
    "mover biblioteca a la quinta pestaña",
)
replace_once(
    gallery,
    '                    listOf(\n'
    '                        "Fotos" to Icons.Outlined.Photo,\n'
    '                        "Buscar" to Icons.Outlined.Search,\n'
    '                        "Álbumes" to Icons.Outlined.PhotoAlbum,\n'
    '                        "Biblioteca" to Icons.Outlined.Inventory2,\n'
    '                    ).forEachIndexed { index, (label, icon) ->\n',
    '                    listOf(\n'
    '                        "Fotos" to Icons.Outlined.Photo,\n'
    '                        "Vídeos" to Icons.Outlined.PlayCircle,\n'
    '                        "Buscar" to Icons.Outlined.Search,\n'
    '                        "Álbumes" to Icons.Outlined.PhotoAlbum,\n'
    '                        "Biblioteca" to Icons.Outlined.Inventory2,\n'
    '                    ).forEachIndexed { index, (label, icon) ->\n',
    "añadir pestaña dedicada de vídeos",
)

# 5) Music: seek controls and clearer queue position.
now_playing = "app/src/main/java/com/example/ui/screens/media/NowPlaying.kt"
replace_once(
    now_playing,
    '            Text(tags.second, style = MaterialTheme.typography.bodySmall)\n',
    '            Text(tags.second, style = MaterialTheme.typography.bodySmall)\n'
    '            Text("Pista ${index + 1} de ${list.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)\n',
    "mostrar posición de la pista en la cola",
)
replace_once(
    now_playing,
    '                IconButton({ player.seekToPrevious() }) { Icon(Icons.Outlined.SkipPrevious, "Anterior") }\n'
    '                FilledIconButton({ if (playing) player.pause() else player.play() }, Modifier.size(64.dp)) {\n',
    '                IconButton({ player.seekToPrevious() }) { Icon(Icons.Outlined.SkipPrevious, "Anterior") }\n'
    '                IconButton({ player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L)) }) {\n'
    '                    Icon(Icons.Outlined.Replay10, "Retroceder 10 segundos")\n'
    '                }\n'
    '                FilledIconButton({ if (playing) player.pause() else player.play() }, Modifier.size(64.dp)) {\n',
    "añadir salto atrás de 10 segundos",
)
replace_once(
    now_playing,
    '                IconButton({ player.seekToNext() }) { Icon(Icons.Outlined.SkipNext, "Siguiente") }\n',
    '                IconButton({\n'
    '                    val limit = duration.takeIf { it > 0L } ?: (player.currentPosition + 30_000L)\n'
    '                    player.seekTo((player.currentPosition + 30_000L).coerceAtMost(limit))\n'
    '                }) { Icon(Icons.Outlined.Forward30, "Avanzar 30 segundos") }\n'
    '                IconButton({ player.seekToNext() }) { Icon(Icons.Outlined.SkipNext, "Siguiente") }\n',
    "añadir salto adelante de 30 segundos",
)

print("\nActualización aplicada. Revisa el diff y ejecuta ./gradlew testDebugUnitTest antes de publicar.")
