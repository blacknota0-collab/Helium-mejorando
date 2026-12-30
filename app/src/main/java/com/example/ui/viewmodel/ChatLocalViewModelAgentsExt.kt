package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.model.Agent
import com.example.data.model.ContactItem
import com.example.data.model.Group
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Modular ViewModel extension functions for managing chat agents, groups,
 * and persistent custom/random catalog agents (`custom_agents.json`).
 */
fun ChatLocalViewModel.refreshCustomCatalogAgents() {
    viewModelScope.launch {
        val saved = withContext(Dispatchers.IO) { repo.agentCatalogStore.load() }
        _uiState.update { it.copy(customCatalogAgents = saved) }
    }
}

fun ChatLocalViewModel.saveGeneratedAgentToCatalog(agent: Agent, isFromRandom: Boolean = true) {
    viewModelScope.launch {
        val saved = withContext(Dispatchers.IO) {
            repo.agentCatalogStore.saveCustomAgent(agent, isFromRandom = isFromRandom)
            repo.agentCatalogStore.load()
        }
        _uiState.update { it.copy(customCatalogAgents = saved) }
        emitToast("Guardado en el catálogo: ${agent.name}")
    }
}

fun ChatLocalViewModel.deleteCustomCatalogAgent(agentId: String) {
    viewModelScope.launch {
        val (removed, saved) = withContext(Dispatchers.IO) {
            val ok = repo.agentCatalogStore.deleteCustomAgent(agentId)
            ok to repo.agentCatalogStore.load()
        }
        _uiState.update { it.copy(customCatalogAgents = saved) }
        if (removed) emitToast("Agente eliminado del catálogo")
    }
}

fun ChatLocalViewModel.renameCustomCatalogAgent(agentId: String, newName: String) {
    val clean = newName.trim()
    if (clean.isEmpty()) return
    viewModelScope.launch {
        val (ok, saved) = withContext(Dispatchers.IO) {
            val renamed = repo.agentCatalogStore.renameCustomAgent(agentId, clean)
            renamed to repo.agentCatalogStore.load()
        }
        _uiState.update { it.copy(customCatalogAgents = saved) }
        if (ok) emitToast("Renombrado a $clean")
    }
}

fun ChatLocalViewModel.updateCustomCatalogAgent(agent: Agent) {
    viewModelScope.launch {
        val (ok, saved) = withContext(Dispatchers.IO) {
            val updated = repo.agentCatalogStore.updateCustomAgent(agent)
            updated to repo.agentCatalogStore.load()
        }
        _uiState.update { it.copy(customCatalogAgents = saved) }
        if (ok) emitToast("Agente actualizado en el catálogo")
    }
}

fun ChatLocalViewModel.duplicateCustomCatalogAgent(agentId: String) {
    viewModelScope.launch {
        val (copy, saved) = withContext(Dispatchers.IO) {
            val c = repo.agentCatalogStore.duplicateCustomAgent(agentId)
            c to repo.agentCatalogStore.load()
        }
        _uiState.update { it.copy(customCatalogAgents = saved) }
        if (copy != null) emitToast("Duplicado: ${copy.name}")
    }
}

fun ChatLocalViewModel.importCustomCatalogAgentsJson(rawJson: String) {
    viewModelScope.launch {
        val (added, saved) = withContext(Dispatchers.IO) {
            val count = repo.agentCatalogStore.importJson(rawJson)
            count to repo.agentCatalogStore.load()
        }
        _uiState.update { it.copy(customCatalogAgents = saved) }
        if (added > 0) emitToast("$added agentes importados al catálogo")
        else emitToast("No se encontraron agentes nuevos para importar")
    }
}

fun ChatLocalViewModel.exportCustomCatalogAgentsJson(): String =
    repo.agentCatalogStore.exportJson(_uiState.value.customCatalogAgents)

fun ChatLocalViewModel.saveAgent(agent: Agent, isEdit: Boolean) {
    val list = repo.loadAgents().toMutableList()
    if (isEdit) {
        val idx = list.indexOfFirst { it.name == agent.name }
        if (idx >= 0) list[idx] = agent else list.add(agent)
    } else {
        if (list.any { it.name.equals(agent.name, ignoreCase = true) }) {
            emitToast("Ya existe un agente con ese nombre")
            return
        }
        list.add(agent)
    }
    repo.saveAgents(list)
    refreshAgents()
    refreshChats()
}

fun ChatLocalViewModel.deleteAgentOrGroup(contact: ContactItem) {
    if (contact.isGroup) {
        repo.saveGroups(repo.loadGroups().filterNot { it.name == contact.name })
    } else if (contact.isCustomAgent) {
        repo.saveAgents(repo.loadAgents().filterNot { it.name == contact.name })
    }
    repo.deleteMessages(contact.file)
    repo.forgetContactMetadata(contact.file)
    refreshAgents()
    refreshChats()
}

fun ChatLocalViewModel.createGroup(name: String, memberNames: List<String>) {
    val clean = name.trim()
    if (clean.isEmpty() || memberNames.size < 2) {
        emitToast("Pon un nombre y marca al menos dos agentes")
        return
    }
    val existing = repo.loadGroups()
    if (existing.any { it.name.equals(clean, ignoreCase = true) }) {
        emitToast("Ya existe un grupo con ese nombre")
        return
    }
    repo.saveGroups(existing + Group(clean, memberNames))
    refreshChats()
}

fun ChatLocalViewModel.togglePinned(contact: ContactItem) {
    repo.togglePinned(contact.file)
    refreshChats()
}
