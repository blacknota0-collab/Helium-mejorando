package com.example.data.repository.stores

import com.example.data.model.Agent
import com.example.data.model.ModelMode
import com.example.data.util.AppUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Persistent local store for user-saved custom / random agents inside the generator catalog.
 * Backed by `custom_agents.json` with atomic write-then-rename so backups include it automatically.
 */
class AgentCatalogStore(filesDir: File) {

    val file: File = File(filesDir, FILE_NAME)
    private val lock = Any()
    private val _agents = MutableStateFlow<List<Agent>>(emptyList())
    val agents: StateFlow<List<Agent>> = _agents.asStateFlow()

    fun load(): List<Agent> = synchronized(lock) {
        val loaded = readFromDisk()
        _agents.value = loaded
        loaded
    }

    fun saveCustomAgent(
        agent: Agent,
        isFromRandom: Boolean = true,
        nowMs: Long = System.currentTimeMillis(),
    ): Agent = synchronized(lock) {
        val current = readFromDisk().toMutableList()
        val cleanName = agent.name.trim().ifBlank { "Especialista" }
        val cleanInstructions = agent.instructions.trim()
        val assignedId = agent.id.ifBlank { UUID.randomUUID().toString() }
        val toSave = agent.copy(
            id = assignedId,
            name = cleanName,
            instructions = cleanInstructions,
            temperature = agent.temperature.coerceIn(0.0, 1.5),
            colorIndex = ((agent.colorIndex % 6) + 6) % 6,
            isCustom = true,
            isSavedFromRandom = isFromRandom || agent.isSavedFromRandom,
            createdAt = if (agent.createdAt > 0L) agent.createdAt else nowMs,
        )

        val existingIdx = current.indexOfFirst {
            (it.id.isNotBlank() && it.id == toSave.id) ||
                it.name.equals(toSave.name, ignoreCase = true)
        }
        if (existingIdx >= 0) {
            val prev = current[existingIdx]
            current[existingIdx] = toSave.copy(
                id = prev.id.ifBlank { toSave.id },
                createdAt = if (prev.createdAt > 0L) prev.createdAt else toSave.createdAt,
            )
        } else {
            current.add(0, toSave)
        }
        writeToDisk(current)
        _agents.value = current.toList()
        if (existingIdx >= 0) current[existingIdx] else toSave
    }

    fun updateCustomAgent(updated: Agent): Boolean = synchronized(lock) {
        val current = readFromDisk().toMutableList()
        val idx = current.indexOfFirst { it.id == updated.id && updated.id.isNotBlank() }
        if (idx < 0) return false
        val prev = current[idx]
        val cleanName = updated.name.trim().ifBlank { prev.name }
        current[idx] = updated.copy(
            id = prev.id,
            name = cleanName,
            instructions = updated.instructions.trim().ifBlank { prev.instructions },
            temperature = updated.temperature.coerceIn(0.0, 1.5),
            colorIndex = ((updated.colorIndex % 6) + 6) % 6,
            isCustom = true,
            isSavedFromRandom = updated.isSavedFromRandom || prev.isSavedFromRandom,
            createdAt = if (prev.createdAt > 0L) prev.createdAt else updated.createdAt,
        )
        writeToDisk(current)
        _agents.value = current.toList()
        true
    }

    fun renameCustomAgent(agentId: String, newName: String): Boolean = synchronized(lock) {
        val clean = newName.trim()
        if (clean.isEmpty() || agentId.isBlank()) return false
        val current = readFromDisk().toMutableList()
        val idx = current.indexOfFirst { it.id == agentId }
        if (idx < 0) return false
        val collides = current.indices.any { i ->
            i != idx && current[i].name.equals(clean, ignoreCase = true)
        }
        if (collides) return false
        current[idx] = current[idx].copy(name = clean)
        writeToDisk(current)
        _agents.value = current.toList()
        true
    }

    fun duplicateCustomAgent(agentId: String, nowMs: Long = System.currentTimeMillis()): Agent? =
        synchronized(lock) {
            val current = readFromDisk().toMutableList()
            val original = current.firstOrNull { it.id == agentId } ?: return null
            val taken = current.map { it.name.lowercase() }.toSet()
            var copyName = "${original.name} copia"
            var n = 2
            while (copyName.lowercase() in taken && n < 100) {
                copyName = "${original.name} copia $n"
                n++
            }
            val copy = original.copy(
                id = UUID.randomUUID().toString(),
                name = copyName,
                isCustom = true,
                createdAt = nowMs,
            )
            current.add(0, copy)
            writeToDisk(current)
            _agents.value = current.toList()
            copy
        }

    fun deleteCustomAgent(agentId: String): Boolean = synchronized(lock) {
        if (agentId.isBlank()) return false
        val current = readFromDisk()
        val next = current.filterNot { it.id == agentId }
        if (next.size == current.size) return false
        writeToDisk(next)
        _agents.value = next
        true
    }

    fun exportJson(list: List<Agent> = load()): String {
        val arr = JSONArray()
        for (agent in list) arr.put(agent.toJson())
        return arr.toString(2)
    }

    fun importJson(raw: String, nowMs: Long = System.currentTimeMillis()): Int = synchronized(lock) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0
        val parsed = runCatching {
            if (trimmed.startsWith("[")) JSONArray(trimmed)
            else JSONArray().put(JSONObject(trimmed))
        }.getOrNull() ?: return 0

        val current = readFromDisk().toMutableList()
        var added = 0
        var changed = false
        for (i in 0 until parsed.length()) {
            val obj = parsed.optJSONObject(i) ?: continue
            val agent = parseAgent(obj, nowMs) ?: continue
            val existingIdx = current.indexOfFirst {
                (agent.id.isNotBlank() && it.id == agent.id) ||
                    it.name.equals(agent.name, ignoreCase = true)
            }
            if (existingIdx >= 0) {
                current[existingIdx] = agent.copy(id = current[existingIdx].id.ifBlank { agent.id })
            } else {
                current.add(0, agent)
                added++
            }
            changed = true
        }
        if (changed) {
            writeToDisk(current)
            _agents.value = current.toList()
        }
        added
    }

    private fun readFromDisk(): List<Agent> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            val now = System.currentTimeMillis()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    parseAgent(obj, now)?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeToDisk(list: List<Agent>) {
        val arr = JSONArray()
        for (agent in list) arr.put(agent.toJson())
        AppUtils.writeAtomically(file, arr.toString())
    }

    private fun parseAgent(obj: JSONObject, fallbackNowMs: Long): Agent? {
        val name = obj.optString("name").trim()
        val instructions = obj.optString("instructions").trim()
        if (name.isEmpty() || instructions.isEmpty()) return null
        val modeName = obj.optString("modelMode", ModelMode.AUTO.name)
        val mode = ModelMode.entries.firstOrNull { it.name.equals(modeName, ignoreCase = true) }
            ?: ModelMode.AUTO
        return Agent(
            name = name,
            instructions = instructions,
            temperature = obj.optDouble("temperature", 0.7).coerceIn(0.0, 1.5),
            colorIndex = ((obj.optInt("colorIndex", 0) % 6) + 6) % 6,
            avatarEmoji = obj.optString("avatarEmoji", ""),
            modelMode = mode,
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
            isCustom = obj.optBoolean("isCustom", true),
            isSavedFromRandom = obj.optBoolean("isSavedFromRandom", false),
            createdAt = obj.optLong("createdAt", fallbackNowMs).let { if (it > 0L) it else fallbackNowMs },
        )
    }

    private fun Agent.toJson(): JSONObject = JSONObject().apply {
        put("id", id.ifBlank { UUID.randomUUID().toString() })
        put("name", name)
        put("instructions", instructions)
        put("temperature", temperature)
        put("colorIndex", colorIndex)
        put("avatarEmoji", avatarEmoji)
        put("modelMode", modelMode.name)
        put("isCustom", true)
        put("isSavedFromRandom", isSavedFromRandom)
        put("createdAt", if (createdAt > 0L) createdAt else System.currentTimeMillis())
    }

    companion object {
        const val FILE_NAME = "custom_agents.json"
    }
}
