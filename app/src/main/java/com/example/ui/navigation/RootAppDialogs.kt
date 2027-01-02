package com.example.ui.navigation

import com.example.ui.viewmodel.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.data.model.Agent
import com.example.data.model.ContactItem
import com.example.ui.screens.AgentEditorDialog
import com.example.ui.screens.AgentGeneratorDialog
import com.example.ui.screens.ContactOptionsDialog
import com.example.ui.screens.MarkdownImportDialog
import com.example.ui.screens.NewGroupDialog
import com.example.ui.screens.PdfImportModeDialog
import com.example.ui.screens.PhotoQuestionDialog
import com.example.ui.screens.ReminderDialog
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.createGroup
import com.example.ui.viewmodel.deleteAgentOrGroup
import com.example.ui.viewmodel.deleteCustomCatalogAgent
import com.example.ui.viewmodel.duplicateAgent
import com.example.ui.viewmodel.duplicateCustomCatalogAgent
import com.example.ui.viewmodel.exportCustomCatalogAgentsJson
import com.example.ui.viewmodel.importCustomCatalogAgentsJson
import com.example.ui.viewmodel.saveAgent
import com.example.ui.viewmodel.saveGeneratedAgentToCatalog
import com.example.ui.viewmodel.saveGeneratedAgents
import com.example.ui.viewmodel.togglePinned
import com.example.ui.viewmodel.updateCustomCatalogAgent

/**
 * Hosts modal dialogs triggered from the root shell.
 * Each dialog is composed lazily only when its state flag or pending payload is active.
 */
@Composable
internal fun RootAppDialogsHost(
    state: MainUiState,
    viewModel: ChatLocalViewModel,
    showAgentEditor: Pair<Boolean, Agent?>,
    onUpdateAgentEditor: (Pair<Boolean, Agent?>) -> Unit,
    showAgentGenerator: Boolean,
    onDismissAgentGenerator: () -> Unit,
    showNewGroup: Boolean,
    onDismissNewGroup: () -> Unit,
    showLibraryAddSheet: Boolean,
    onDismissLibraryAddSheet: () -> Unit,
    showNewSkillDialog: Boolean,
    onOpenNewSkillDialog: () -> Unit,
    onDismissNewSkillDialog: () -> Unit,
    contactForOptions: ContactItem?,
    onSetContactForOptions: (ContactItem?) -> Unit,
    contactForTag: ContactItem?,
    onSetContactForTag: (ContactItem?) -> Unit,
    onPickDocument: () -> Unit,
    onPickMarkdown: () -> Unit,
    onExportTxt: (String) -> Unit,
    onExportPdf: (String) -> Unit,
    onExportMd: (String) -> Unit,
) {
    if (showAgentEditor.first) {
        AgentEditorDialog(
            initialAgent = showAgentEditor.second,
            onSave = { agent, isEdit -> viewModel.saveAgent(agent, isEdit) },
            onDismiss = { onUpdateAgentEditor(false to null) },
        )
    }

    if (showAgentGenerator) {
        AgentGeneratorDialog(
            existingAgents = state.agents,
            customCatalogAgents = state.customCatalogAgents,
            onSaveSelected = { generated -> viewModel.saveGeneratedAgents(generated) },
            onSaveToCatalog = { agent, isFromRandom ->
                viewModel.saveGeneratedAgentToCatalog(agent, isFromRandom)
            },
            onUpdateCustomAgent = { updated -> viewModel.updateCustomCatalogAgent(updated) },
            onDuplicateCustomAgent = { id -> viewModel.duplicateCustomCatalogAgent(id) },
            onDeleteCustomAgent = { id -> viewModel.deleteCustomCatalogAgent(id) },
            onImportCustomJson = { json -> viewModel.importCustomCatalogAgentsJson(json) },
            onExportCustomJson = { viewModel.exportCustomCatalogAgentsJson() },
            onShowToast = { msg -> viewModel.emitToast(msg) },
            onDismiss = onDismissAgentGenerator,
        )
    }

    if (showNewGroup) {
        NewGroupDialog(
            agents = state.agents,
            onCreate = { name, members -> viewModel.createGroup(name, members) },
            onDismiss = onDismissNewGroup,
        )
    }

    contactForOptions?.let { contact ->
        ContactOptionsDialog(
            contact = contact,
            onTogglePin = { viewModel.togglePinned(contact) },
            onTag = { onSetContactForTag(contact) },
            onEditAgent = { onUpdateAgentEditor(true to contact.members.firstOrNull()) },
            onDuplicateAgent = {
                contact.members.firstOrNull()?.let { viewModel.duplicateAgent(it) }
            },
            onClearMessages = { viewModel.clearChatMessages(contact) },
            onDelete = { viewModel.deleteAgentOrGroup(contact) },
            onDismiss = { onSetContactForOptions(null) },
        )
    }

    contactForTag?.let { contact ->
        var tag by remember(contact) { mutableStateOf(contact.tag) }
        AlertDialog(
            onDismissRequest = { onSetContactForTag(null) },
            title = { Text("Etiqueta para ${contact.name}") },
            text = {
                OutlinedTextField(
                    value = tag,
                    onValueChange = { tag = it },
                    placeholder = { Text("Trabajo, Estudio, Personal…") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setContactTag(contact, tag)
                    onSetContactForTag(null)
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.setContactTag(contact, "")
                    onSetContactForTag(null)
                }) { Text("Quitar") }
            },
        )
    }

    if (showLibraryAddSheet) {
        AlertDialog(
            onDismissRequest = onDismissLibraryAddSheet,
            title = { Text("Añadir a Biblioteca") },
            text = {
                Column {
                    ListItem(
                        headlineContent = { Text("Añadir documento") },
                        supportingContent = { Text("PDF, DOCX, TXT, MD, CSV o imagen con OCR") },
                        modifier = Modifier.clickable {
                            onDismissLibraryAddSheet()
                            onPickDocument()
                        },
                    )
                    ListItem(
                        headlineContent = { Text("Nueva skill compartida") },
                        supportingContent = { Text("Guía corta reutilizable por todos los agentes") },
                        modifier = Modifier.clickable {
                            onDismissLibraryAddSheet()
                            onOpenNewSkillDialog()
                        },
                    )
                    ListItem(
                        headlineContent = { Text("Importar archivo .md") },
                        supportingContent = { Text("Convertir en agente o skill") },
                        modifier = Modifier.clickable {
                            onDismissLibraryAddSheet()
                            onPickMarkdown()
                        },
                    )
                }
            },
            confirmButton = { TextButton(onClick = onDismissLibraryAddSheet) { Text("Cerrar") } },
        )
    }

    if (showNewSkillDialog) {
        var name by remember { mutableStateOf("") }
        var guide by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismissNewSkillDialog,
            title = { Text("Nueva skill") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Título") }, singleLine = true)
                    OutlinedTextField(value = guide, onValueChange = { guide = it }, label = { Text("Guía (máx. 600)") }, minLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveSkill(name, guide)
                    onDismissNewSkillDialog()
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = onDismissNewSkillDialog) { Text("Cancelar") } },
        )
    }

    state.pendingMarkdownImport?.let { md ->
        MarkdownImportDialog(
            md = md,
            onImportAsAgent = { viewModel.confirmMarkdownImport(asAgent = true) },
            onImportAsSkill = { viewModel.confirmMarkdownImport(asAgent = false) },
            onDismiss = { viewModel.dismissMarkdownImport() },
        )
    }

    state.pendingPdfImport?.let { pending ->
        PdfImportModeDialog(
            displayName = pending.displayName,
            sizeBytes = pending.sizeBytes,
            totalPages = pending.totalPages,
            onSelectMode = { mode, startPage, endPage ->
                viewModel.confirmPdfImport(mode, startPage, endPage)
            },
            onDismiss = { viewModel.cancelPdfImport() },
        )
    }

    state.pendingPhotoSend?.let { pending ->
        PhotoQuestionDialog(
            photoFile = pending.file,
            onSend = { q -> viewModel.confirmPhotoSend(q) },
            onCreateConceptMap = { viewModel.confirmPhotoSend("", forceConceptMap = true) },
            onDismiss = { viewModel.cancelPhotoSend() },
        )
    }

    state.pendingReminder?.let { (contact, initialText) ->
        ReminderDialog(
            contact = contact,
            initialText = initialText,
            onSendToChat = { text -> viewModel.sendMessage(contact, text) },
            onDismiss = { viewModel.clearReminder() },
        )
    }

    state.pendingExportContent?.let { pending ->
        val baseTitle = pending.baseName
        val isDocExport = pending.imageBaseDir == viewModel.repo.docsDir
        AlertDialog(
            onDismissRequest = { viewModel.clearPendingExport() },
            title = { Text(if (isDocExport) "Exportar documento" else "Exportar conversación") },
            text = {
                Column {
                    if (!isDocExport) {
                        ListItem(
                            headlineContent = { Text("Archivo de texto (.txt)") },
                            modifier = Modifier.clickable { onExportTxt(baseTitle) },
                        )
                        ListItem(
                            headlineContent = { Text("Markdown (.md)") },
                            supportingContent = { Text("Ideal para Obsidian, Notion o GitHub") },
                            modifier = Modifier.clickable { onExportMd(baseTitle) },
                        )
                    }
                    ListItem(
                        headlineContent = { Text("Documento PDF (.pdf)") },
                        supportingContent = if (isDocExport) {
                            { Text("Formato A4 con títulos y figuras WebP incrustadas") }
                        } else null,
                        modifier = Modifier.clickable { onExportPdf(baseTitle) },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.clearPendingExport() }) { Text("Cancelar") } },
        )
    }
}
