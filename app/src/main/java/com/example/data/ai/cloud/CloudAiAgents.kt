package com.example.data.ai.cloud

import com.example.data.model.Agent
import com.example.data.model.ContactItem
import com.example.data.model.Group
import com.example.data.model.ModelMode
import com.example.data.repository.LocalStoreRepository

/**
 * Maps every [CloudAiProvider] into a dedicated WhatsApp/Telegram-style chat Agent
 * plus one unified group (`Consejo IA (Nube)`) containing all of them so the user
 * can message either a single provider or all configured providers together.
 */
object CloudAiAgents {
    const val CLOUD_AI_GROUP_NAME = "Consejo IA (Nube)"

    data class Spec(
        val provider: CloudAiProvider,
        val agentName: String,
        val emoji: String,
        val colorIndex: Int,
        val tag: String,
    )

    val specs: List<Spec> = listOf(
        Spec(CloudAiProvider.GROQ, "IA · Groq", "⚡", 0, "Nube"),
        Spec(CloudAiProvider.CEREBRAS, "IA · Cerebras", "🚀", 1, "Nube"),
        Spec(CloudAiProvider.GEMINI, "IA · Gemini", "✨", 2, "Nube"),
        Spec(CloudAiProvider.OPENROUTER, "IA · OpenRouter", "🧭", 3, "Nube"),
        Spec(CloudAiProvider.MISTRAL, "IA · Mistral", "🌬️", 4, "Nube"),
        Spec(CloudAiProvider.SAMBANOVA, "IA · SambaNova", "🔥", 5, "Nube"),
        Spec(CloudAiProvider.GITHUB_MODELS, "IA · GitHub", "🐙", 0, "Nube"),
        Spec(CloudAiProvider.HUGGINGFACE, "IA · HuggingFace", "🤗", 2, "Nube"),
    )

    private val specByName = specs.associateBy { it.agentName }

    fun resolveProvider(agentName: String): CloudAiProvider? =
        specByName[agentName.trim()]?.provider

    fun isCloudAgent(contact: ContactItem): Boolean =
        !contact.isGroup && resolveProvider(contact.name) != null

    fun isCloudGroup(contact: ContactItem): Boolean =
        contact.isGroup && contact.name == CLOUD_AI_GROUP_NAME

    fun isCloudChat(contact: ContactItem): Boolean =
        isCloudAgent(contact) || isCloudGroup(contact)

    /** Ensures all cloud AI agent contacts and the unified group exist without wiping user data. */
    fun ensureSeeded(repo: LocalStoreRepository): Boolean {
        var changed = false
        val existingAgents = repo.loadAgents().toMutableList()
        val existingNames = existingAgents.map { it.name }.toMutableSet()

        for (spec in specs) {
            if (spec.agentName !in existingNames) {
                existingAgents += Agent(
                    name = spec.agentName,
                    instructions = "Agente en la nube (${spec.provider.displayName}). ${spec.provider.note}. " +
                        "Usa tu clave API guardada cifrada en la bóveda de Herramientas → Claves IA Nube.",
                    temperature = 0.6,
                    colorIndex = spec.colorIndex,
                    avatarEmoji = spec.emoji,
                    modelMode = ModelMode.AUTO,
                    id = "cloud_${spec.provider.id}",
                    isCustom = false,
                    createdAt = 1L,
                )
                existingNames += spec.agentName
                changed = true
            }
        }
        if (changed) {
            repo.saveAgents(existingAgents)
        }

        val existingGroups = repo.loadGroups().toMutableList()
        val allNames = specs.map { it.agentName }
        val groupIdx = existingGroups.indexOfFirst { it.name == CLOUD_AI_GROUP_NAME }
        if (groupIdx < 0) {
            existingGroups += Group(name = CLOUD_AI_GROUP_NAME, memberNames = allNames)
            repo.saveGroups(existingGroups)
            changed = true
        } else {
            val cur = existingGroups[groupIdx]
            val merged = (cur.memberNames + allNames).distinct()
            if (merged.size != cur.memberNames.size) {
                existingGroups[groupIdx] = cur.copy(memberNames = merged)
                repo.saveGroups(existingGroups)
                changed = true
            }
        }
        return changed
    }

    /**
     * Parses optional `@mention` targeting inside the group chat (e.g. `@gemini dime…`, `@groq`).
     * If none match, returns all specs so every enabled & configured provider can respond.
     */
    fun selectTargetsForGroupMessage(rawText: String): List<CloudAiProvider> {
        val lower = rawText.lowercase()
        val mentioned = specs.filter { spec ->
            val short = spec.provider.id.substringBefore('_').lowercase()
            val disp = spec.provider.displayName.substringBefore(' ').lowercase()
            lower.contains("@$short") || lower.contains("@$disp")
        }.map { it.provider }
        return if (mentioned.isNotEmpty()) mentioned else specs.map { it.provider }
    }
}
