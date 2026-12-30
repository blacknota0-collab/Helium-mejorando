package com.example.data.video

import com.example.data.security.WebSafetyGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pure, testable AI title resolver backed by the app's existing single-instance [com.example.data.ai.LocalInferenceEngine].
 * Fences untrusted input to mitigate indirect prompt injection and normalizes the returned title for catalog search.
 */
class BuscadorInteligenteIA(
    private val ejecutarModeloLocal: suspend (systemPrompt: String, userPrompt: String) -> String,
) {
    suspend fun identificarTitulo(descripcionUsuario: String): String = withContext(Dispatchers.Default) {
        val sanitized = VideoSecurityPolicy.sanitizePromptForAi(descripcionUsuario)
        if (sanitized.isBlank()) return@withContext ""

        val guarded = WebSafetyGuard.buildGuardedAiPrompt(
            taskDirective = """
                Identifica UNICAMENTE el titulo oficial de la pelicula, serie, anime o video descrito en los datos externos.
                - Responde solo con el titulo oficial mas probable (sin saludos, comillas ni puntos finales).
                - Si es un tema general, devuelve 2 o 3 palabras clave para buscarlo.
            """.trimIndent(),
            untrustedExternalText = sanitized,
            sourceLabel = "busqueda_video",
            maxChars = VideoSecurityPolicy.MAX_AI_PROMPT_CHARS,
        )

        val rawResponse = ejecutarModeloLocal(guarded.systemInstruction, guarded.userPrompt)
        limpiarRespuestaTitulo(WebSafetyGuard.sanitizeAiWebOutput(rawResponse, maxChars = 240))
    }

    companion object {
        fun limpiarRespuestaTitulo(raw: String): String {
            return raw
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()
                .removePrefix("- ")
                .removePrefix("* ")
                .removePrefix("Título:")
                .removePrefix("Titulo:")
                .trim()
                .removeSurrounding("\"")
                .removeSurrounding("'")
                .removeSurrounding("«", "»")
                .removeSuffix(".")
                .trim()
                .take(120)
        }
    }
}
