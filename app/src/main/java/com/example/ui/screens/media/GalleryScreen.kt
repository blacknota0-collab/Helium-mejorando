package com.example.ui.screens.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.net.Uri
import android.util.LruCache
import android.util.Size
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.files.GallerySettings
import com.example.data.files.GalleryStore
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.ExplorerFileItem
import com.example.data.teledrive.LocalAppFilesScanner
import com.example.data.teledrive.TeleDriveFileOpener
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val spanish = Locale.forLanguageTag("es")

private fun dateLabel(ms: Long, byDay: Boolean): String {
    val date = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    if (byDay && date == today) return "Hoy"
    if (byDay && date == today.minusDays(1)) return "Ayer"
    val pattern = if (byDay) "EEE d 'de' MMMM yyyy" else "MMMM yyyy"
    return date.format(DateTimeFormatter.ofPattern(pattern, spanish)).replaceFirstChar { it.uppercase() }
}

/** Galería tipo Google Fotos sobre los archivos privados de la app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppGalleryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { GalleryStore(context) }

    var version by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    var view by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var open by remember { mutableStateOf<ExplorerFileItem?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showAlbumPicker by remember { mutableStateOf(false) }
    var confirmTrash by remember { mutableStateOf(false) }
    var confirmForever by remember { mutableStateOf<Set<String>?>(null) }

    val all by produceState<List<ExplorerFileItem>?>(null, version, open == null) {
        value = withContext(Dispatchers.IO) {
            store.purgeExpired()
            LocalAppFilesScanner.scan(context).filter {
                it.category == ExplorerFileCategory.PHOTO ||
                    it.category == ExplorerFileCategory.VIDEO ||
                    it.category == ExplorerFileCategory.AUDIO
            }
        }
    }
    val settings = remember(version) { store.settings() }
    val favorites = remember(version) { store.favorites() }
    val trash = remember(version) { store.trash() }
    val albums = remember(version) { store.albums() }

    val files = all.orEmpty()
    val alive = files.filter { it.localPath !in trash }
    val visual = alive.filter { it.category != ExplorerFileCategory.AUDIO }

    val current = view
    val shown: List<ExplorerFileItem> = when {
        current == "fav" -> alive.filter { it.localPath in favorites }
        current == "trash" -> files.filter { it.localPath in trash }
        current == "audio" -> alive.filter { it.category == ExplorerFileCategory.AUDIO }
        current?.startsWith("album:") == true -> {
            val paths = albums[current.removePrefix("album:")].orEmpty()
            alive.filter { it.localPath in paths }
        }
        current?.startsWith("origin:") == true -> alive.filter { it.originLabel == current.removePrefix("origin:") }
        tab == 1 -> visual.filter {
            val text = "${it.fileName} ${it.originLabel} ${it.category.label} ${dateLabel(it.dateMs, false)}"
            query.isBlank() || text.contains(query.trim(), ignoreCase = true)
        }
        else -> visual
    }

    fun refresh() {
        selected = emptySet()
        version++
    }

    fun toggle(path: String) {
        selected = if (path in selected) selected - path else selected + path
    }

    fun trashSelected() {
        store.moveToTrash(selected)
        refresh()
    }

    fun back() {
        when {
            selected.isNotEmpty() -> selected = emptySet()
            view != null -> view = null
            tab != 0 -> tab = 0
            else -> onDismiss()
        }
    }

    Dialog(onDismissRequest = { back() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.systemBarsPadding()) {
                val title = when {
                    selected.isNotEmpty() -> "${selected.size}"
                    current == "fav" -> "Favoritos"
                    current == "trash" -> "Papelera"
                    current == "audio" -> "Música"
                    current != null -> current.substringAfter(':')
                    else -> listOf("Fotos", "Buscar", "Álbumes", "Biblioteca")[tab]
                }
                TopAppBar(
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton({ back() }) {
                            if (selected.isEmpty() && view != null) Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Volver")
                            else Icon(Icons.Outlined.Close, "Cerrar")
                        }
                    },
                    actions = {
                        if (selected.isEmpty()) {
                            if (current == "trash" && shown.isNotEmpty()) {
                                TextButton({ confirmForever = shown.map { it.localPath }.toSet() }) { Text("Vaciar") }
                            }
                            if (current?.startsWith("album:") == true) {
                                TextButton({
                                    store.deleteAlbum(current.removePrefix("album:"))
                                    view = null
                                    refresh()
                                }) { Text("Quitar álbum") }
                            }
                            IconButton({ showSettings = true }) { Icon(Icons.Outlined.Settings, "Ajustes") }
                        } else if (current == "trash") {
                            IconButton({ store.restore(selected); refresh() }) { Icon(Icons.Outlined.Restore, "Restaurar") }
                            IconButton({ confirmForever = selected }) { Icon(Icons.Outlined.DeleteForever, "Eliminar") }
                        } else {
                            IconButton({
                                val items = files.filter { it.localPath in selected }
                                scope.launch { shareMany(context, items) }
                            }) { Icon(Icons.Outlined.Share, "Compartir") }
                            IconButton({ store.toggleFavorites(selected); refresh() }) {
                                Icon(Icons.Outlined.StarBorder, "Favorito")
                            }
                            IconButton({ showAlbumPicker = true }) { Icon(Icons.Outlined.LibraryAdd, "Añadir a álbum") }
                            if (current?.startsWith("album:") == true) {
                                IconButton({
                                    store.removeFromAlbum(current.removePrefix("album:"), selected)
                                    refresh()
                                }) { Icon(Icons.Outlined.RemoveCircleOutline, "Quitar del álbum") }
                            }
                            IconButton({ if (settings.confirmDelete) confirmTrash = true else trashSelected() }) {
                                Icon(Icons.Outlined.Delete, "Papelera")
                            }
                        }
                    },
                )

                if (tab == 1 && view == null) {
                    OutlinedTextField(
                        query, { query = it },
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        placeholder = { Text("Nombre, mes, origen o tipo") },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        singleLine = true,
                    )
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        all == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        view == null && tab == 2 -> AlbumList(
                            albums.map { (name, paths) -> Triple("album:$name", name, alive.count { it.localPath in paths }) } +
                                alive.groupBy { it.originLabel }.map { Triple("origin:${it.key}", it.key, it.value.size) },
                        ) { view = it }
                        view == null && tab == 3 -> AlbumList(
                            listOf(
                                Triple("fav", "Favoritos", alive.count { it.localPath in favorites }),
                                Triple("audio", "Música", alive.count { it.category == ExplorerFileCategory.AUDIO }),
                                Triple("trash", "Papelera", files.count { it.localPath in trash }),
                            ),
                        ) { view = it }
                        shown.isEmpty() -> Text("No hay elementos", Modifier.align(Alignment.Center))
                        else -> MediaGrid(
                            items = shown,
                            settings = settings,
                            favorites = favorites,
                            selected = selected,
                            onClick = { item ->
                                if (selected.isNotEmpty() || view == "trash") toggle(item.localPath) else open = item
                            },
                            onLongClick = { toggle(it.localPath) },
                            onGroup = { paths ->
                                selected = if (selected.containsAll(paths)) selected - paths else selected + paths
                            },
                            onColumns = { delta ->
                                store.saveSettings(settings.copy(columns = (settings.columns + delta).coerceIn(2, 6)))
                                version++
                            },
                        )
                    }
                }

                NavigationBar(windowInsets = WindowInsets(0, 0, 0, 0)) {
                    listOf(
                        "Fotos" to Icons.Outlined.Photo,
                        "Buscar" to Icons.Outlined.Search,
                        "Álbumes" to Icons.Outlined.PhotoAlbum,
                        "Biblioteca" to Icons.Outlined.Inventory2,
                    ).forEachIndexed { index, (label, icon) ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { tab = index; view = null; selected = emptySet() },
                            icon = { Icon(icon, null) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }
    }

    open?.let { item ->
        MediaViewerDialog(
            item = item,
            onDismiss = { open = null },
            playlist = shown.filter { it.category == item.category },
            isFavorite = { it in favorites },
            onFavorite = { store.toggleFavorites(setOf(it)); version++ },
            onTrash = { store.moveToTrash(setOf(it)); version++ },
        )
    }

    if (confirmTrash) {
        AlertDialog(
            onDismissRequest = { confirmTrash = false },
            title = { Text("¿Enviar ${selected.size} a la papelera?") },
            confirmButton = { TextButton({ confirmTrash = false; trashSelected() }) { Text("Enviar") } },
            dismissButton = { TextButton({ confirmTrash = false }) { Text("Cancelar") } },
        )
    }

    confirmForever?.let { paths ->
        AlertDialog(
            onDismissRequest = { confirmForever = null },
            title = { Text("¿Eliminar ${paths.size} para siempre?") },
            text = { Text("También desaparecerán de los chats o documentos que las usen.") },
            confirmButton = {
                TextButton({
                    confirmForever = null
                    store.deleteForever(paths)
                    refresh()
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton({ confirmForever = null }) { Text("Cancelar") } },
        )
    }

    if (showAlbumPicker) {
        var name by remember { mutableStateOf("") }
        fun add(album: String) {
            store.addToAlbum(album, selected)
            showAlbumPicker = false
            refresh()
        }
        AlertDialog(
            onDismissRequest = { showAlbumPicker = false },
            title = { Text("Añadir a álbum") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    albums.keys.forEach { album -> TextButton({ add(album) }) { Text(album) } }
                    OutlinedTextField(name, { name = it }, label = { Text("Álbum nuevo") }, singleLine = true)
                }
            },
            confirmButton = { TextButton({ add(name) }, enabled = name.isNotBlank()) { Text("Crear") } },
            dismissButton = { TextButton({ showAlbumPicker = false }) { Text("Cancelar") } },
        )
    }

    if (showSettings) {
        GallerySettingsDialog(
            settings = settings,
            onChange = { store.saveSettings(it); version++ },
            onDismiss = { showSettings = false },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaGrid(
    items: List<ExplorerFileItem>,
    settings: GallerySettings,
    favorites: Set<String>,
    selected: Set<String>,
    onClick: (ExplorerFileItem) -> Unit,
    onLongClick: (ExplorerFileItem) -> Unit,
    onGroup: (Set<String>) -> Unit,
    onColumns: (Int) -> Unit,
) {
    val columnsChange by rememberUpdatedState(onColumns)
    val groups = items.groupBy { dateLabel(it.dateMs, settings.groupByDay) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(settings.columns),
        modifier = Modifier.fillMaxSize().pointerInput(Unit) {
            // Pellizco: cambia el número de columnas. Un solo dedo sigue haciendo scroll.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var zoom = 1f
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } >= 2) {
                        zoom *= event.calculateZoom()
                        event.changes.forEach { it.consume() }
                        if (zoom > 1.25f) {
                            columnsChange(-1)
                            zoom = 1f
                        } else if (zoom < 0.8f) {
                            columnsChange(1)
                            zoom = 1f
                        }
                    }
                } while (event.changes.any { it.pressed })
            }
        },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        groups.forEach { (label, group) ->
            item(key = "header:$label", span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    IconButton({ onGroup(group.map { it.localPath }.toSet()) }) {
                        Icon(Icons.Outlined.CheckCircle, "Seleccionar grupo")
                    }
                }
            }
            items(group, key = { it.localPath }) { item ->
                val isSelected = item.localPath in selected
                Column(
                    Modifier.combinedClickable(
                        onClick = { onClick(item) },
                        onLongClick = { onLongClick(item) },
                    ),
                ) {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1f)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Thumbnail(item, Modifier.fillMaxSize().padding(if (isSelected) 10.dp else 0.dp))
                        if (item.localPath in favorites) {
                            Icon(Icons.Outlined.Star, null, Modifier.align(Alignment.BottomStart).padding(4.dp), Color.White)
                        }
                        if (isSelected) {
                            Icon(
                                Icons.Outlined.CheckCircle, "Seleccionado",
                                Modifier.align(Alignment.TopStart).padding(2.dp)
                                    .background(MaterialTheme.colorScheme.surface),
                                MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (settings.showNames) {
                        Text(
                            item.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }
}

private val videoThumbs = LruCache<String, Bitmap>(60)

@Composable
private fun Thumbnail(item: ExplorerFileItem, modifier: Modifier) {
    when (item.category) {
        ExplorerFileCategory.PHOTO ->
            AsyncImage(File(item.localPath), item.fileName, modifier, contentScale = ContentScale.Crop)
        ExplorerFileCategory.VIDEO -> {
            val bitmap by produceState<Bitmap?>(videoThumbs.get(item.localPath), item.localPath) {
                if (value == null) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            ThumbnailUtils.createVideoThumbnail(File(item.localPath), Size(320, 320), null)
                        }.getOrNull()
                    }?.also { videoThumbs.put(item.localPath, it) }
                }
            }
            Box(modifier, Alignment.Center) {
                bitmap?.let {
                    Image(it.asImageBitmap(), item.fileName, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Icon(Icons.Outlined.PlayCircle, null, tint = Color.White)
            }
        }
        else -> Box(modifier, Alignment.Center) { Icon(Icons.Outlined.MusicNote, item.fileName) }
    }
}

@Composable
private fun AlbumList(entries: List<Triple<String, String, Int>>, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        entries.forEach { (key, name, count) ->
            ListItem(
                headlineContent = { Text(name) },
                supportingContent = { Text("$count elementos") },
                leadingContent = { Icon(Icons.Outlined.PhotoAlbum, null) },
                modifier = Modifier.clickable { onOpen(key) },
            )
        }
    }
}

@Composable
private fun GallerySettingsDialog(
    settings: GallerySettings,
    onChange: (GallerySettings) -> Unit,
    onDismiss: () -> Unit,
) {
    @Composable
    fun option(label: String, checked: Boolean, change: (Boolean) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Switch(checked, change)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajustes de la galería") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                option("Agrupar por día (si no, por mes)", settings.groupByDay) { onChange(settings.copy(groupByDay = it)) }
                option("Mostrar nombres", settings.showNames) { onChange(settings.copy(showNames = it)) }
                option("Confirmar antes de borrar", settings.confirmDelete) { onChange(settings.copy(confirmDelete = it)) }
                option("Vaciar papelera tras 30 días", settings.autoPurge) { onChange(settings.copy(autoPurge = it)) }
                Text("Columnas: ${settings.columns}")
                Slider(
                    value = settings.columns.toFloat(),
                    onValueChange = { onChange(settings.copy(columns = it.toInt())) },
                    valueRange = 2f..6f,
                    steps = 3,
                )
                Text("Diapositivas: ${settings.slideshowSeconds} s")
                Slider(
                    value = settings.slideshowSeconds.toFloat(),
                    onValueChange = { onChange(settings.copy(slideshowSeconds = it.toInt())) },
                    valueRange = 2f..10f,
                    steps = 7,
                )
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Listo") } },
    )
}

private suspend fun shareMany(context: Context, items: List<ExplorerFileItem>) {
    runCatching {
        val uris = withContext(Dispatchers.IO) {
            ArrayList<Uri>(
                items.map {
                    val file = TeleDriveFileOpener.ensureShareableFile(context, it).getOrThrow()
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                },
            )
        }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = if (items.all { it.mimeType.startsWith("image/") }) "image/*" else "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartir"))
    }.onFailure {
        Toast.makeText(context, "No se pudo compartir", Toast.LENGTH_SHORT).show()
    }
}
