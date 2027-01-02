package com.example.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ContactItem
import com.example.data.model.GlobalSearchResult
import com.example.data.model.TextProcessing
import com.example.ui.components.AgentAvatar
import com.example.ui.components.AliveStatusOrb
import com.example.ui.components.EmptyStateArt
import com.example.ui.components.pressScale
import com.example.ui.components.SectionHeader
import com.example.ui.theme.HighlightAll
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusWarning
import com.example.ui.viewmodel.MainUiState
import java.util.Date

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContactsListScreen(
    state: MainUiState,
    isGroupTab: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectTag: (String) -> Unit,
    onOpenContact: (ContactItem) -> Unit,
    onLongPressContact: (ContactItem) -> Unit,
    onOpenSearchResult: (GlobalSearchResult) -> Unit,
    onOpenTools: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenArchived: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAgentGenerator: (() -> Unit)? = null,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    val timeFormatter = remember { DateFormat.getTimeFormat(context) }

    val baseContacts = remember(state.contacts, isGroupTab) {
        state.contacts.filter { it.isGroup == isGroupTab && !it.isArchived }
    }
    val usedTags = remember(baseContacts) {
        baseContacts.map { it.tag }.filter { it.isNotBlank() }.distinct()
    }
    val normalizedQuery = remember(state.homeSearchQuery) {
        TextProcessing.normalizeForSearch(state.homeSearchQuery.trim())
    }
    val filteredContacts = remember(baseContacts, state.activeTagFilter, normalizedQuery) {
        baseContacts.filter { c ->
            val tagOk = state.activeTagFilter.isEmpty() || c.tag == state.activeTagFilter
            val queryOk = normalizedQuery.isEmpty() ||
                TextProcessing.normalizeForSearch("${c.name} ${c.lastMessage} ${c.tag}").contains(normalizedQuery)
            tagOk && queryOk
        }
    }
    val archivedCount = remember(state.archivedChats, isGroupTab) {
        state.archivedChats.count { it.isGroup == isGroupTab }
    }

    val pinned = remember(filteredContacts, state.homeSearchQuery, state.activeTagFilter) {
        if (state.homeSearchQuery.isNotBlank() || state.activeTagFilter.isNotBlank()) emptyList()
        else filteredContacts.filter { it.isPinned }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        // Header
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (isGroupTab) "Grupos" else "Chat Local",
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // Status indicator dot (includes thermal state hint when warm/hot)
                    val thermalSeverity = remember(state.imageStudio.thermalSnapshot, state.settings.thermalPauseTempC) {
                        val snap = state.imageStudio.thermalSnapshot
                        com.example.data.image.ThermalGuard.thermalSeverity(
                            statusLevel = snap.statusLevel,
                            batteryTempC = snap.batteryTempC,
                            pauseTempC = state.settings.thermalPauseTempC,
                        )
                    }
                    val dotColor = when {
                        thermalSeverity >= 2 -> MaterialTheme.colorScheme.error
                        thermalSeverity == 1 -> StatusWarning
                        state.isModelLoaded -> extra.accent
                        state.isModelPresent -> extra.accent.copy(alpha = 0.6f)
                        else -> extra.mutedText
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (state.isModelPresent) extra.accentSoft else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.testTag("home_status_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AliveStatusOrb(
                                active = state.isModelLoaded || thermalSeverity >= 1,
                                color = dotColor,
                                size = 8.dp,
                            )
                            Text(
                                text = when {
                                    thermalSeverity >= 2 -> "Caliente"
                                    state.isModelLoaded -> "En RAM"
                                    state.isModelPresent -> "Local"
                                    else -> "Sin modelo"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (thermalSeverity >= 2) MaterialTheme.colorScheme.error else if (state.isModelPresent) extra.accent else extra.mutedText,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = state.modelStatusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Global Search Bar
        item {
            OutlinedTextField(
                value = state.homeSearchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Buscar chats o mensajes…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = extra.mutedText)
                },
                trailingIcon = {
                    if (state.homeSearchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = extra.accent,
                    unfocusedBorderColor = extra.border.copy(alpha = 0.55f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("home_search_input"),
            )
        }

        // Quick action pills (Auto-Agents, Tools, Favorites, Archived)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!isGroupTab && onOpenAgentGenerator != null) {
                    QuickPill(
                        label = "Generar agentes",
                        icon = { Icon(Icons.Outlined.Groups, null, tint = extra.accent, modifier = Modifier.size(16.dp)) },
                        onClick = onOpenAgentGenerator,
                        highlighted = true,
                    )
                }
                if (!isGroupTab) {
                    QuickPill(
                        label = "Herramientas",
                        icon = { Icon(Icons.Outlined.Build, null, modifier = Modifier.size(16.dp)) },
                        onClick = onOpenTools,
                    )
                }
                if (!isGroupTab && state.favoritesCount > 0) {
                    QuickPill(
                        label = "Favoritos (${state.favoritesCount})",
                        icon = { Icon(Icons.Outlined.StarOutline, null, modifier = Modifier.size(16.dp)) },
                        onClick = onOpenFavorites,
                    )
                }
                if (archivedCount > 0) {
                    QuickPill(
                        label = "Archivados ($archivedCount)",
                        icon = { Icon(Icons.Outlined.Archive, null, modifier = Modifier.size(16.dp)) },
                        onClick = onOpenArchived,
                    )
                }
            }
        }

        // Tag filter chips
        if (usedTags.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.activeTagFilter.isEmpty(),
                        onClick = { onSelectTag("") },
                        label = { Text("Todas") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = extra.accentSoft,
                            selectedLabelColor = extra.accent,
                        ),
                    )
                    usedTags.forEach { tag ->
                        key(tag) {
                            FilterChip(
                                selected = state.activeTagFilter == tag,
                                onClick = { onSelectTag(if (state.activeTagFilter == tag) "" else tag) },
                                label = { Text(tag) },
                                leadingIcon = { Icon(Icons.Rounded.Tag, null, modifier = Modifier.size(14.dp)) },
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

        // Contacts + carrusel fijados
        if (pinned.isNotEmpty()) {
            item {
                Text(
                    text = "Fijados",
                    style = MaterialTheme.typography.titleSmall,
                    color = extra.mutedText,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(pinned, key = { "pin_" + it.file.path }) { contact ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = extra.accentSoft,
                            modifier = Modifier
                                .pressScale()
                                .clip(RoundedCornerShape(18.dp))
                                .combinedClickable(
                                    onClick = { onOpenContact(contact) },
                                    onLongClick = { onLongPressContact(contact) },
                                ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AgentAvatar(
                                    name = contact.name,
                                    agent = contact.members.firstOrNull(),
                                    isGroup = contact.isGroup,
                                    size = 28.dp,
                                )
                                Text(
                                    text = contact.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(96.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (filteredContacts.isEmpty() && state.globalSearchResults.isEmpty()) {
            item {
                EmptyStateArt(
                    title = if (isGroupTab) "Sin grupos todavía" else "Empieza una conversación",
                    subtitle = if (isGroupTab) {
                        "Pulsa + para crear un equipo de agentes que colaboren paso a paso."
                    } else {
                        "Tus agentes funcionan 100% privados en tu teléfono. Pulsa + para crear uno."
                    },
                )
            }
        } else {
            items(filteredContacts, key = { it.file.path }) { contact ->
                ContactRow(
                    contact = contact,
                    isSelected = state.openContact?.file?.path == contact.file.path,
                    compactMode = state.settings.compactMode,
                    timeFormatter = timeFormatter,
                    onOpen = { onOpenContact(contact) },
                    onLongPress = { onLongPressContact(contact) },
                )
            }
        }

        // Global message search results
        if (state.globalSearchResults.isNotEmpty()) {
            item {
                Spacer(Modifier.height(10.dp))
                SectionHeader("Mensajes encontrados (${state.globalSearchResults.size})")
            }
            items(
                items = state.globalSearchResults,
                key = { result -> "${result.contact.file.path}_${result.snippet.hashCode()}" },
            ) { result ->
                GlobalSearchResultRow(result, onOpenSearchResult)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContactRow(
    contact: ContactItem,
    isSelected: Boolean,
    compactMode: Boolean,
    timeFormatter: java.text.DateFormat,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
) {
    val extra = LocalChatColors.current
    val agent = remember(contact.members) { contact.members.firstOrNull()?.takeIf { !contact.isGroup } }
    val timeLabel = remember(contact.lastModified) {
        if (contact.lastModified > 0L) timeFormatter.format(Date(contact.lastModified)) else ""
    }
    val vPad = if (compactMode) 10.dp else 14.dp

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isSelected) extra.accentSoft else MaterialTheme.colorScheme.surface,
        tonalElevation = if (isSelected) 2.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .border(
                width = if (isSelected) 1.dp else 0.5.dp,
                color = if (isSelected) extra.accent.copy(alpha = 0.5f) else extra.border.copy(alpha = 0.55f),
                shape = RoundedCornerShape(20.dp),
            )
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = onLongPress,
            )
            .testTag("contact_card_${contact.name}"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = vPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AgentAvatar(
                name = contact.name,
                agent = agent,
                isGroup = contact.isGroup,
                size = 48.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = contact.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (contact.isStudyMode) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = "Modo estudio",
                            tint = extra.accent,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    if (contact.isPinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Fijado",
                            tint = extra.accent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = contact.lastMessage.ifBlank { "Toca para chatear" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = extra.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                if (timeLabel.isNotEmpty()) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.mutedText,
                    )
                }
                if (contact.tag.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        color = extra.accentSoft,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = contact.tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.accent,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlobalSearchResultRow(
    result: GlobalSearchResult,
    onOpen: (GlobalSearchResult) -> Unit,
) {
    val extra = LocalChatColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 3.dp)
            .border(1.dp, extra.border, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable { onOpen(result) },
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = result.contact.name,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = extra.accent,
            )
            Spacer(Modifier.height(2.dp))
            val snippetText = remember(result.snippet, result.matchStart, result.matchEnd) {
                buildAnnotatedString {
                    append(result.snippet)
                    if (result.matchStart < result.matchEnd && result.matchEnd <= result.snippet.length) {
                        addStyle(
                            SpanStyle(background = HighlightAll, color = Color.Black),
                            result.matchStart,
                            result.matchEnd,
                        )
                    }
                }
            }
            Text(
                text = snippetText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickPill(
    label: String,
    icon: @Composable () -> Unit,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val extra = LocalChatColors.current
    val bgColor = if (highlighted) extra.accentSoft else MaterialTheme.colorScheme.surface
    val borderColor = if (highlighted) extra.accent.copy(alpha = 0.4f) else extra.border.copy(alpha = 0.65f)
    val contentColor = if (highlighted) extra.accent else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(50),
        color = bgColor,
        modifier = Modifier
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            icon()
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
