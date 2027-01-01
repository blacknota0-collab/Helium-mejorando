package com.example.data.ai

import com.example.data.ai.presets.businessAndHomePresets
import com.example.data.ai.presets.educationAndCreativePresets
import com.example.data.ai.presets.techAndHealthPresets
import com.example.data.model.Agent
import com.example.data.model.ModelMode
import com.example.data.model.TextProcessing
import kotlin.random.Random

data class AgentTemplate(
    val category: String,
    val name: String,
    val emoji: String,
    val colorIndex: Int,
    val temperature: Double,
    val modelMode: ModelMode,
    val keywords: List<String>,
    val instructions: String,
)

/**
 * 100% offline catalog of specialized agent templates and automatic generator.
 * Static presets are modularized under `com.example.data.ai.presets`.
 */
object AgentCatalog {

    val allTemplates: List<AgentTemplate> =
        techAndHealthPresets + educationAndCreativePresets + businessAndHomePresets

    val categories: List<String> = listOf("Todas") + allTemplates.map { it.category }.distinct()

    fun generateRandomAgents(
        count: Int = 10,
        existingNames: Set<String> = emptySet(),
        random: Random = Random.Default,
    ): List<Agent> = ProceduralAgentGenerator.generate(
        count = count,
        existingNames = existingNames,
        random = random,
    )

    fun generateFromDescription(
        description: String,
        count: Int = 4,
        existingNames: Set<String> = emptySet(),
    ): List<Agent> {
        val cleanDesc = description.trim()
        if (cleanDesc.isEmpty()) return generateRandomAgents(count, existingNames)

        val norm = TextProcessing.normalizeForSearch(cleanDesc)
        val tokens = TextProcessing.extractKeywords(cleanDesc)
        val taken = existingNames.map { it.lowercase() }.toMutableSet()

        val scored = allTemplates.map { tpl ->
            val kwScore = tpl.keywords.count { kw ->
                val nKw = TextProcessing.normalizeForSearch(kw)
                norm.contains(nKw) || tokens.any { it.startsWith(nKw.take(4)) || nKw.startsWith(it.take(4)) }
            }
            val textScore = if (norm.contains(TextProcessing.normalizeForSearch(tpl.category))) 1 else 0
            tpl to (kwScore * 3 + textScore)
        }.sortedByDescending { it.second }

        val topMatches = scored.filter { it.second > 0 }.take((count - 1).coerceAtLeast(1)).map { it.first }
        val customTitle = buildCustomAgentName(cleanDesc)
        val customAgent = Agent(
            name = makeUniqueName(customTitle, taken),
            instructions = "Eres un agente especialista creado para: \"$cleanDesc\". " +
                "Responde siempre en español claro, directo y accionable. Organiza tus respuestas en pasos cuando convenga y avisa si necesitas más datos.",
            temperature = 0.5,
            colorIndex = kotlin.math.abs(cleanDesc.hashCode()) % 6,
            avatarEmoji = pickEmojiForDescription(norm),
            modelMode = ModelMode.AUTO,
        )
        taken += customAgent.name.lowercase()

        val results = mutableListOf(customAgent)
        topMatches.forEach { tpl ->
            if (results.size < count) {
                results += tpl.toUniqueAgent(taken)
            }
        }
        if (results.size < count) {
            allTemplates.filter { tpl -> tpl.name.lowercase() !in taken }
                .shuffled()
                .take(count - results.size)
                .forEach { results += it.toUniqueAgent(taken) }
        }
        return results
    }

    private fun AgentTemplate.toUniqueAgent(taken: MutableSet<String>): Agent {
        val unique = makeUniqueName(name, taken)
        taken += unique.lowercase()
        return Agent(
            name = unique,
            instructions = instructions,
            temperature = temperature,
            colorIndex = colorIndex,
            avatarEmoji = emoji,
            modelMode = modelMode,
        )
    }

    private fun makeUniqueName(base: String, taken: Set<String>): String {
        val clean = base.trim().ifBlank { "Especialista" }
        if (clean.lowercase() !in taken) return clean
        var n = 2
        while ("$clean $n".lowercase() in taken && n < 50) n++
        return "$clean $n"
    }

    private fun buildCustomAgentName(description: String): String {
        val words = description.replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 2 && it.lowercase() !in TextProcessing.commonSpanishStopWords }
        val title = words.take(3).joinToString(" ") { w ->
            w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
        return title.ifBlank { "Especialista" }.take(28)
    }

    private fun pickEmojiForDescription(norm: String): String = when {
        "codigo" in norm || "app" in norm || "kotlin" in norm || "web" in norm -> "💻"
        "salud" in norm || "medic" in norm || "enferm" in norm -> "🩺"
        "ley" in norm || "legal" in norm || "contrat" in norm -> "⚖️"
        "cocin" in norm || "recet" in norm || "comid" in norm -> "🍳"
        "dinero" in norm || "finanz" in norm || "ahorr" in norm -> "💰"
        "foto" in norm || "imagen" in norm || "video" in norm -> "📷"
        "estudi" in norm || "examen" in norm || "apunt" in norm -> "📚"
        "viaj" in norm || "ruta" in norm || "hotel" in norm -> "🧭"
        "gym" in norm || "entren" in norm || "deport" in norm -> "🏋️"
        "music" in norm || "audio" in norm || "cancion" in norm -> "🎵"
        else -> "🤖"
    }
}
