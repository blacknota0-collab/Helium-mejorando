package com.example.ui.screens

import android.content.ClipData
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.AgentCatalog
import com.example.data.model.Agent
import com.example.data.model.TextProcessing
import com.example.ui.components.AgentAvatar
import com.example.ui.theme.LocalChatColors
import kotlinx.coroutines.launch
import org.json.JSONObject

private const val CATEGORY_ALL = "Todas"
private const val CATEGORY_SAVED = "Guardados"

/**
 * Automatic offline Agent Generator & System Template Library.
 * Supports saving random or described agents permanently into the user catalog (`custom_agents.json`),
 * browsing them under "Guardados", editing, duplicating, exporting/importing JSON, and deleting.
 */
@Composable
fun AgentGeneratorDialog(
    existingAgents: List<Agent>,
    customCatalogAgents: List<Agent> = emptyList(),
    onSaveSelected: (List<Agent>) -> Unit,
    onSaveToCatalog: (Agent, Boolean) -> Unit = { _, _ -> },
    onUpdateCustomAgent: (Agent) -> Unit = {},
    onDuplicateCustomAgent: (String) -> Unit = {},
    onDeleteCustomAgent: (String) -> Unit = {},
    onImportCustomJson: (String) -> Unit = {},
    onExportCustomJson: () -> String = { "[]" },
    onShowToast: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val extra = LocalChatColors.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    val existingNames = remember(existingAgents) {
        HashSet<String>(existingAgents.size * 2).apply {
            for (a in existingAgents) add(a.name)
        }
    }
    val savedCatalogKeys = remember(customCatalogAgents) {
        HashSet<String>(customCatalogAgents.size * 2).apply {
            for (a in customCatalogAgents) {
                add(a.name.trim().lowercase())
                if (a.id.isNotBlank()) add(a.id)
            }
        }
    }

    var mode by remember { mutableIntStateOf(0) }
    var description by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(CATEGORY_ALL) }
    var randomCandidates by remember {
        mutableStateOf(AgentCatalog.generateRandomAgents(count = 10, existingNames = existingNames))
    }
    var describedCandidates by remember {
        mutableStateOf(emptyList<Agent>())
    }
    var agentToEdit by remember { mutableStateOf<Agent?>(null) }
    var agentToDelete by remember { mutableStateOf<Agent?>(null) }
    var showImportJsonDialog by remember { mutableStateOf(false) }

    val builtInTemplatesAsAgents: List<Agent> = remember {
        AgentCatalog.allTemplates.map { tpl ->
            Agent(
                name = tpl.name,
                instructions = tpl.instructions,
                temperature = tpl.temperature,
                colorIndex = tpl.colorIndex,
                avatarEmoji = tpl.emoji,
                modelMode = tpl.modelMode,
            )
        }
    }
    val templateCategoryByName: Map<String, String> = remember {
        AgentCatalog.allTemplates.associate { it.name to it.category }
    }

    val categoryChips = remember(customCatalogAgents.size) {
        buildList {
            add(CATEGORY_ALL)
            add(CATEGORY_SAVED)
            addAll(AgentCatalog.categories.filter { it != CATEGORY_ALL })
        }
    }

    val candidates: List<Agent> = remember(
        mode,
        randomCandidates,
        describedCandidates,
        selectedCategory,
        customCatalogAgents,
        builtInTemplatesAsAgents,
        templateCategoryByName,
    ) {
        when (mode) {
            0 -> randomCandidates
            1 -> describedCandidates
            else -> when (selectedCategory) {
                CATEGORY_ALL -> customCatalogAgents + builtInTemplatesAsAgents
                CATEGORY_SAVED -> customCatalogAgents
                else -> builtInTemplatesAsAgents.filter {
                    templateCategoryByName[it.name] == selectedCategory
                }
            }
        }
    }

    var checkedIndices by remember(mode, selectedCategory, randomCandidates, describedCandidates) {
        mutableStateOf(emptySet<Int>())
    }

    val candidateTokens: List<Int> = remember(candidates) {
        candidates.map { TextProcessing.estimateTokens(it.instructions) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = extra.accent)
                Text("Generador de agentes")
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf("10 aleatorios", "Describir", "Catálogo").forEachIndexed { idx, label ->
                        SegmentedButton(
                            selected = mode == idx,
                            onClick = {
                                mode = idx
                                if (idx == 1 && describedCandidates.isEmpty()) {
                                    describedCandidates = AgentCatalog.generateFromDescription(
                                        description = description,
                                        count = 6,
                                        existingNames = existingNames,
                                    )
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(idx, 3),
                            modifier = Modifier.testTag("agent_gen_tab_$idx"),
                        ) {
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                when (mode) {
                    0 -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Toca el marcador para guardarlos en tu catálogo",
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.mutedText,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    randomCandidates = AgentCatalog.generateRandomAgents(10, existingNames)
                                },
                                modifier = Modifier.testTag("agent_gen_reroll_button"),
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Otros 10")
                            }
                        }
                    }

                    1 -> {
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text("¿Para qué lo necesitas?") },
                            placeholder = { Text("Ej.: estudiar anatomía, finanzas o código Kotlin") },
                            maxLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("agent_gen_description_input"),
                        )
                        Button(
                            onClick = {
                                describedCandidates = AgentCatalog.generateFromDescription(
                                    description = description,
                                    count = 6,
                                    existingNames = existingNames,
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = extra.accent,
                                contentColor = extra.onAccent,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("agent_gen_create_from_desc_button"),
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sugerir agentes")
                        }
                    }

                    else -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            categoryChips.forEach { cat ->
                                val label = if (cat == CATEGORY_SAVED) {
                                    "$CATEGORY_SAVED (${customCatalogAgents.size})"
                                } else {
                                    cat
                                }
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(label, maxLines = 1) },
                                    modifier = Modifier.testTag(
                                        if (cat == CATEGORY_SAVED) "agent_cat_saved_chip"
                                        else "agent_cat_${cat.lowercase().replace(' ', '_')}",
                                    ),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val subtitle = if (selectedCategory == CATEGORY_SAVED) {
                                "${customCatalogAgents.size} guardados en tu dispositivo"
                            } else {
                                "${builtInTemplatesAsAgents.size} base + ${customCatalogAgents.size} guardados · ${candidates.size}"
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = extra.mutedText,
                                modifier = Modifier.weight(1f),
                            )
                            if (selectedCategory == CATEGORY_SAVED) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { showImportJsonDialog = true },
                                        modifier = Modifier.testTag("agent_catalog_import_json_button"),
                                    ) {
                                        Icon(
                                            Icons.Outlined.FileUpload,
                                            contentDescription = "Importar JSON",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val json = onExportCustomJson()
                                            scope.launch {
                                                clipboard.setClipEntry(
                                                    ClipEntry(ClipData.newPlainText("Catálogo de agentes JSON", json)),
                                                )
                                                onShowToast("Catálogo copiado en JSON")
                                            }
                                        },
                                        enabled = customCatalogAgents.isNotEmpty(),
                                        modifier = Modifier.testTag("agent_catalog_export_json_button"),
                                    ) {
                                        Icon(
                                            Icons.Outlined.FileDownload,
                                            contentDescription = "Exportar JSON",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (candidates.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${checkedIndices.size} de ${candidates.size} elegidos",
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.accent,
                        )
                        TextButton(
                            onClick = {
                                checkedIndices = if (checkedIndices.size == candidates.size) emptySet()
                                else candidates.indices.toSet()
                            },
                        ) {
                            Text(
                                if (checkedIndices.size == candidates.size) "Ninguno" else "Todos",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                if (candidates.isEmpty() && mode == 2 && selectedCategory == CATEGORY_SAVED) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Outlined.BookmarkAdd,
                                contentDescription = null,
                                tint = extra.mutedText,
                            )
                            Text(
                                "Aún no tienes agentes guardados",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "En \"10 aleatorios\" o \"Describir\", pulsa el marcador en cualquier tarjeta para guardarlo aquí.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.mutedText,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(
                            items = candidates,
                            key = { idx, agent ->
                                "${mode}_${selectedCategory}_${agent.id.ifBlank { idx.toString() }}_${agent.name}"
                            },
                        ) { idx, agent ->
                            val isChecked = idx in checkedIndices
                            val tokens = candidateTokens.getOrElse(idx) { 0 }
                            val isAlreadyInCatalog = agent.isCustom ||
                                agent.name.trim().lowercase() in savedCatalogKeys ||
                                (agent.id.isNotBlank() && agent.id in savedCatalogKeys)

                            AgentCandidateRow(
                                agent = agent,
                                tokens = tokens,
                                isChecked = isChecked,
                                showSaveBookmark = mode == 0 || mode == 1,
                                isSavedToCatalog = isAlreadyInCatalog,
                                onToggleCheck = {
                                    checkedIndices = if (isChecked) checkedIndices - idx else checkedIndices + idx
                                },
                                onSaveBookmark = {
                                    onSaveToCatalog(agent, mode == 0)
                                },
                                onEditCustom = { agentToEdit = agent },
                                onDuplicateCustom = {
                                    if (agent.id.isNotBlank()) onDuplicateCustomAgent(agent.id)
                                },
                                onCopyJson = {
                                    val json = agent.toSingleJsonString()
                                    scope.launch {
                                        clipboard.setClipEntry(
                                            ClipEntry(ClipData.newPlainText(agent.name, json)),
                                        )
                                        onShowToast("JSON de ${agent.name} copiado")
                                    }
                                },
                                onDeleteCustom = { agentToDelete = agent },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = checkedIndices.isNotEmpty(),
                onClick = {
                    val chosen = checkedIndices.sorted().mapNotNull { candidates.getOrNull(it) }
                    onSaveSelected(chosen)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = extra.accent,
                    contentColor = extra.onAccent,
                ),
                modifier = Modifier.testTag("agent_gen_save_selected_button"),
            ) {
                Text("Crear chat (${checkedIndices.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        },
    )

    agentToEdit?.let { target ->
        CustomCatalogAgentEditDialog(
            agent = target,
            onSave = { updated ->
                onUpdateCustomAgent(updated)
                agentToEdit = null
            },
            onDismiss = { agentToEdit = null },
        )
    }

    agentToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { agentToDelete = null },
            title = { Text("Eliminar del catálogo") },
            text = { Text("¿Quitar \"${target.name}\" de tus agentes guardados?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (target.id.isNotBlank()) onDeleteCustomAgent(target.id)
                        agentToDelete = null
                    },
                    modifier = Modifier.testTag("agent_catalog_confirm_delete_button"),
                ) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { agentToDelete = null }) { Text("Cancelar") }
            },
        )
    }

    if (showImportJsonDialog) {
        var jsonInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportJsonDialog = false },
            title = { Text("Importar agentes JSON") },
            text = {
                OutlinedTextField(
                    value = jsonInput,
                    onValueChange = { jsonInput = it },
                    label = { Text("Pega un objeto o arreglo JSON") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("agent_catalog_import_input"),
                )
            },
            confirmButton = {
                Button(
                    enabled = jsonInput.isNotBlank(),
                    onClick = {
                        onImportCustomJson(jsonInput)
                        showImportJsonDialog = false
                    },
                    modifier = Modifier.testTag("agent_catalog_import_confirm_button"),
                ) {
                    Text("Importar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportJsonDialog = false }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun AgentCandidateRow(
    agent: Agent,
    tokens: Int,
    isChecked: Boolean,
    showSaveBookmark: Boolean,
    isSavedToCatalog: Boolean,
    onToggleCheck: () -> Unit,
    onSaveBookmark: () -> Unit,
    onEditCustom: () -> Unit,
    onDuplicateCustom: () -> Unit,
    onCopyJson: () -> Unit,
    onDeleteCustom: () -> Unit,
) {
    val extra = LocalChatColors.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isChecked) extra.accentSoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isChecked) 1.dp else 0.dp,
                color = if (isChecked) extra.accent.copy(alpha = 0.5f) else Color.Transparent,
                shape = RoundedCornerShape(14.dp),
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggleCheck),
    ) {
        Row(
            modifier = Modifier.padding(start = 4.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = isChecked,
                onCheckedChange = { onToggleCheck() },
            )
            AgentAvatar(name = agent.name, agent = agent, size = 36.dp)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = agent.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (agent.isCustom) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = extra.accentSoft,
                        ) {
                            Text(
                                text = if (agent.isSavedFromRandom) "Aleatorio" else "Guardado",
                                style = MaterialTheme.typography.labelSmall,
                                color = extra.accent,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                maxLines = 1,
                            )
                        }
                    }
                }
                Text(
                    text = "${agent.modelMode.shortLabel} · ~${tokens}t · ${agent.instructions}",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (showSaveBookmark) {
                IconButton(
                    onClick = onSaveBookmark,
                    enabled = !isSavedToCatalog,
                    modifier = Modifier.testTag("agent_save_to_catalog_button"),
                ) {
                    Icon(
                        imageVector = if (isSavedToCatalog) Icons.Filled.BookmarkAdded else Icons.Outlined.BookmarkAdd,
                        contentDescription = if (isSavedToCatalog) "Ya guardado en catálogo" else "Guardar en catálogo",
                        tint = if (isSavedToCatalog) extra.accent else extra.mutedText,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else if (agent.isCustom && agent.id.isNotBlank()) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("agent_custom_menu_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Opciones del agente guardado",
                            tint = extra.mutedText,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Editar / Renombrar") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEditCustom()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicar") },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDuplicateCustom()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Copiar JSON") },
                            leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onCopyJson()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDeleteCustom()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomCatalogAgentEditDialog(
    agent: Agent,
    onSave: (Agent) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(agent.id) { mutableStateOf(agent.name) }
    var instructions by remember(agent.id) { mutableStateOf(agent.instructions) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar agente guardado") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("agent_custom_edit_name_input"),
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Instrucciones") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("agent_custom_edit_instructions_input"),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && instructions.isNotBlank(),
                onClick = {
                    onSave(agent.copy(name = name.trim(), instructions = instructions.trim()))
                },
                modifier = Modifier.testTag("agent_custom_edit_save_button"),
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

private fun Agent.toSingleJsonString(): String = JSONObject().apply {
    put("id", id)
    put("name", name)
    put("instructions", instructions)
    put("temperature", temperature)
    put("colorIndex", colorIndex)
    put("avatarEmoji", avatarEmoji)
    put("modelMode", modelMode.name)
    put("isCustom", isCustom)
    put("isSavedFromRandom", isSavedFromRandom)
    put("createdAt", createdAt)
}.toString(2)
