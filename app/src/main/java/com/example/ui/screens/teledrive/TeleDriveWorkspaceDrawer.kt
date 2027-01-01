package com.example.ui.screens.teledrive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.teledrive.TdAuthState
import com.example.data.teledrive.TeleDriveFolderEntity
import com.example.data.teledrive.TeleDriveSection

@Composable
internal fun TeleDriveWorkspaceDrawerContent(
    activeSection: TeleDriveSection,
    authState: TdAuthState,
    selectedChatId: Long,
    channels: List<TeleDriveFolderEntity>,
    cloudCount: Int,
    starredCount: Int,
    trashCount: Int,
    activeTransfersCount: Int,
    onSelectSection: (TeleDriveSection) -> Unit,
    onSelectChannel: (TeleDriveFolderEntity) -> Unit,
    onQuickUpload: () -> Unit,
    onNewChannel: () -> Unit,
    onOpenLocalFileManager: () -> Unit,
) {
    val isConnected = authState == TdAuthState.READY
    ModalDrawerSheet(
        modifier = Modifier
            .width(304.dp)
            .testTag("teledrive_drawer_sheet"),
        drawerContainerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
        ) {
            // Brand header inspired by senapati484/teledrive
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TeleDrive",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isConnected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                ),
                        )
                        Text(
                            text = if (isConnected) "MTProto conectado" else "Sin conexión",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Prominent Drive "+ Nuevo / Subir" button
            Button(
                onClick = onQuickUpload,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("teledrive_drawer_new_button"),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Subir archivo", fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(12.dp))

            DrawerNavRow(
                label = "Mi Unidad",
                icon = Icons.Outlined.CloudQueue,
                selected = activeSection == TeleDriveSection.DRIVE,
                badge = if (cloudCount > 0) cloudCount.toString() else null,
                tag = "td_drawer_drive",
                onClick = { onSelectSection(TeleDriveSection.DRIVE) },
            )
            DrawerNavRow(
                label = "Recientes",
                icon = Icons.Outlined.History,
                selected = activeSection == TeleDriveSection.RECENT,
                badge = null,
                tag = "td_drawer_recent",
                onClick = { onSelectSection(TeleDriveSection.RECENT) },
            )
            DrawerNavRow(
                label = "Destacados",
                icon = Icons.Outlined.StarOutline,
                selected = activeSection == TeleDriveSection.STARRED,
                badge = if (starredCount > 0) starredCount.toString() else null,
                tag = "td_drawer_starred",
                onClick = { onSelectSection(TeleDriveSection.STARRED) },
            )
            DrawerNavRow(
                label = "Papelera",
                icon = Icons.Outlined.DeleteOutline,
                selected = activeSection == TeleDriveSection.TRASH,
                badge = if (trashCount > 0) trashCount.toString() else null,
                tag = "td_drawer_trash",
                onClick = { onSelectSection(TeleDriveSection.TRASH) },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))

            DrawerNavRow(
                label = "Transferencias",
                icon = Icons.Outlined.SwapVert,
                selected = activeSection == TeleDriveSection.TRANSFERS,
                badge = if (activeTransfersCount > 0) activeTransfersCount.toString() else null,
                tag = "td_drawer_transfers",
                onClick = { onSelectSection(TeleDriveSection.TRANSFERS) },
            )
            DrawerNavRow(
                label = "IA Híbrida",
                icon = Icons.Outlined.AutoAwesome,
                selected = activeSection == TeleDriveSection.AI,
                badge = null,
                tag = "td_drawer_ai",
                onClick = { onSelectSection(TeleDriveSection.AI) },
            )
            DrawerNavRow(
                label = "Ajustes y bóveda",
                icon = Icons.Outlined.Settings,
                selected = activeSection == TeleDriveSection.SETTINGS,
                badge = null,
                tag = "td_drawer_settings",
                onClick = { onSelectSection(TeleDriveSection.SETTINGS) },
            )

            // Private channels section
            if (isConnected) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                Text(
                    text = "CANALES DE NUBE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                )
                channels.take(8).forEach { folder ->
                    DrawerNavRow(
                        label = folder.title,
                        icon = Icons.Outlined.Tag,
                        selected = activeSection == TeleDriveSection.DRIVE && selectedChatId == folder.chatId,
                        badge = null,
                        tag = "td_drawer_channel_${folder.chatId}",
                        onClick = { onSelectChannel(folder) },
                    )
                }
                DrawerNavRow(
                    label = "Crear canal privado",
                    icon = Icons.Outlined.CreateNewFolder,
                    selected = false,
                    badge = null,
                    tag = "td_drawer_new_channel",
                    onClick = onNewChannel,
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))

            // Storage & local file manager bridge card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isConnected) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isConnected) "Almacenamiento ilimitado" else "Modo local / caché",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "$cloudCount archivo(s) indexados · AES-256 local",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            DrawerNavRow(
                label = "Abrir Gestor de archivos",
                icon = Icons.Outlined.FolderOpen,
                selected = false,
                badge = null,
                tag = "td_drawer_open_fm",
                onClick = onOpenLocalFileManager,
            )
        }
    }
}

@Composable
private fun DrawerNavRow(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badge: String?,
    tag: String,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        icon = { Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
        label = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!badge.isNullOrBlank()) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        },
        selected = selected,
        onClick = onClick,
        modifier = Modifier
            .padding(NavigationDrawerItemDefaults.ItemPadding)
            .testTag(tag),
    )
}
