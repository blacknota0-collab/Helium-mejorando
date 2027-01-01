package com.example.ui.screens.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.files.FileSection
import com.example.data.files.FmSafMount
import com.example.data.files.FmStorageSummary
import com.example.data.teledrive.TeleDriveValidators

@Composable
fun FileManagerDrawerContent(
    activeSection: FileSection,
    activeSafUri: String?,
    storageSummary: FmStorageSummary,
    cloudFileCount: Int,
    bookmarkCount: Int,
    safMounts: List<FmSafMount>,
    showHidden: Boolean,
    onSelectSection: (FileSection) -> Unit,
    onSelectSafMount: (FmSafMount) -> Unit,
    onAddStorage: () -> Unit,
    onToggleShowHidden: () -> Unit,
    onOpenTeleDrive: () -> Unit,
) {
    val freeText = TeleDriveValidators.formatBytes(storageSummary.freeBytes)
    val totalText = TeleDriveValidators.formatBytes(storageSummary.totalBytes)
    val appUsedText = TeleDriveValidators.formatBytes(storageSummary.appUsedBytes)
    val usedFraction = if (storageSummary.totalBytes > 0L) {
        ((storageSummary.totalBytes - storageSummary.freeBytes).toFloat() / storageSummary.totalBytes.toFloat())
            .coerceIn(0f, 1f)
    } else {
        0f
    }

    ModalDrawerSheet(
        modifier = Modifier
            .width(304.dp)
            .testTag("fm_drawer_sheet"),
        drawerContainerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp),
        ) {
            Text(
                text = "Almacenamiento",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )

            // App storage (minimalist Material Files style with free / total)
            NavigationDrawerItem(
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.PhoneAndroid,
                        contentDescription = null,
                    )
                },
                label = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Memoria de la app",
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "$freeText libre de $totalText · App: $appUsedText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        LinearProgressIndicator(
                            progress = { usedFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp),
                            strokeCap = StrokeCap.Round,
                        )
                    }
                },
                selected = activeSection == FileSection.APP_STORAGE,
                onClick = { onSelectSection(FileSection.APP_STORAGE) },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .testTag("fm_drawer_app_storage"),
            )

            // TeleDrive Cloud bridge
            NavigationDrawerItem(
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.CloudDone,
                        contentDescription = null,
                    )
                },
                label = {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "TeleDrive (Nube)",
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (cloudFileCount == 1) "1 archivo indexado" else "$cloudFileCount archivos indexados",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                selected = activeSection == FileSection.TELEDRIVE_CLOUD,
                onClick = { onSelectSection(FileSection.TELEDRIVE_CLOUD) },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .testTag("fm_drawer_teledrive"),
            )

            // Mounted SAF folders (zero broad permissions)
            safMounts.forEach { mount ->
                NavigationDrawerItem(
                    icon = { Icon(Icons.Outlined.SdStorage, contentDescription = null) },
                    label = {
                        Text(
                            text = mount.displayName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    selected = activeSection == FileSection.EXTERNAL_SAF && activeSafUri == mount.uriString,
                    onClick = { onSelectSafMount(mount) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
            }

            // + Agregar almacenamiento...
            NavigationDrawerItem(
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                label = { Text("Agregar almacenamiento…") },
                selected = false,
                onClick = onAddStorage,
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .testTag("fm_drawer_add_storage"),
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp))

            DrawerShortcutItem(
                label = "Recientes",
                icon = Icons.Outlined.Schedule,
                selected = activeSection == FileSection.RECENT,
                tag = "fm_drawer_recent",
                onClick = { onSelectSection(FileSection.RECENT) },
            )
            DrawerShortcutItem(
                label = "Imágenes",
                icon = Icons.Outlined.Image,
                selected = activeSection == FileSection.IMAGES,
                tag = "fm_drawer_images",
                onClick = { onSelectSection(FileSection.IMAGES) },
            )
            DrawerShortcutItem(
                label = "Videos",
                icon = Icons.Outlined.VideoLibrary,
                selected = activeSection == FileSection.VIDEOS,
                tag = "fm_drawer_videos",
                onClick = { onSelectSection(FileSection.VIDEOS) },
            )
            DrawerShortcutItem(
                label = "Música",
                icon = Icons.Outlined.AudioFile,
                selected = activeSection == FileSection.AUDIO,
                tag = "fm_drawer_audio",
                onClick = { onSelectSection(FileSection.AUDIO) },
            )
            DrawerShortcutItem(
                label = "Documentos",
                icon = Icons.Outlined.Description,
                selected = activeSection == FileSection.DOCUMENTS,
                tag = "fm_drawer_docs",
                onClick = { onSelectSection(FileSection.DOCUMENTS) },
            )
            DrawerShortcutItem(
                label = "Comprimidos",
                icon = Icons.Outlined.FolderZip,
                selected = activeSection == FileSection.ARCHIVES,
                tag = "fm_drawer_archives",
                onClick = { onSelectSection(FileSection.ARCHIVES) },
            )
            DrawerShortcutItem(
                label = "Descargas",
                icon = Icons.Outlined.Download,
                selected = activeSection == FileSection.DOWNLOADS,
                tag = "fm_drawer_downloads",
                onClick = { onSelectSection(FileSection.DOWNLOADS) },
            )
            NavigationDrawerItem(
                icon = { Icon(Icons.Outlined.BookmarkBorder, contentDescription = null) },
                label = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Favoritos")
                        if (bookmarkCount > 0) {
                            Text(
                                text = bookmarkCount.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                selected = activeSection == FileSection.BOOKMARKS,
                onClick = { onSelectSection(FileSection.BOOKMARKS) },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .testTag("fm_drawer_bookmarks"),
            )
            DrawerShortcutItem(
                label = "Papelera",
                icon = Icons.Outlined.DeleteOutline,
                selected = activeSection == FileSection.TRASH,
                tag = "fm_drawer_trash",
                onClick = { onSelectSection(FileSection.TRASH) },
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp))

            NavigationDrawerItem(
                icon = {
                    Icon(
                        imageVector = if (showHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                        contentDescription = null,
                    )
                },
                label = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Archivos ocultos")
                        Checkbox(
                            checked = showHidden,
                            onCheckedChange = null,
                        )
                    }
                },
                selected = false,
                onClick = onToggleShowHidden,
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .testTag("fm_drawer_hidden_toggle"),
            )

            NavigationDrawerItem(
                icon = { Icon(Icons.Outlined.CloudDone, contentDescription = null) },
                label = { Text("Abrir TeleDrive completo") },
                selected = false,
                onClick = onOpenTeleDrive,
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .testTag("fm_drawer_open_teledrive"),
            )
        }
    }
}

@Composable
private fun DrawerShortcutItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        icon = { Icon(imageVector = icon, contentDescription = null) },
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        selected = selected,
        onClick = onClick,
        modifier = Modifier
            .padding(NavigationDrawerItemDefaults.ItemPadding)
            .testTag(tag),
    )
}
