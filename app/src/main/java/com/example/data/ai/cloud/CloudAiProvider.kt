package com.example.data.ai.cloud

/**
 * OpenAI-compatible HTTPS Cloud AI providers with pinned official hosts and free/low-cost defaults.
 * Every provider requires a user-supplied API key stored strictly inside [TeleDriveVault]
 * (Android Keystore AES-256-GCM) — zero keys are ever bundled or hardcoded in the APK.
 */
enum class CloudAiProvider(
    val id: String,
    val displayName: String,
    val endpointUrl: String,
    val allowedHost: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val note: String,
    val extraHeaders: Map<String, String> = emptyMap(),
) {
    GROQ(
        id = "groq",
        displayName = "Groq",
        endpointUrl = "https://api.groq.com/openai/v1/chat/completions",
        allowedHost = "api.groq.com",
        defaultModel = "llama-3.3-70b-versatile",
        suggestedModels = listOf(
            "llama-3.3-70b-versatile",
            "llama-3.1-8b-instant",
            "qwen/qwen3-32b",
            "meta-llama/llama-4-scout-17b-16e-instruct",
        ),
        note = "Ultra rápido · cuota gratuita generosa (incluye Whisper aparte)",
    ),
    CEREBRAS(
        id = "cerebras",
        displayName = "Cerebras",
        endpointUrl = "https://api.cerebras.ai/v1/chat/completions",
        allowedHost = "api.cerebras.ai",
        defaultModel = "llama-3.3-70b",
        suggestedModels = listOf("llama-3.3-70b", "llama3.1-8b", "qwen-3-32b"),
        note = "Inferencia instantánea · plan gratuito diario",
    ),
    GEMINI(
        id = "gemini",
        displayName = "Google AI Studio (Gemini)",
        endpointUrl = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        allowedHost = "generativelanguage.googleapis.com",
        defaultModel = "gemini-2.5-flash",
        suggestedModels = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro"),
        note = "Ventana enorme · compatible con OpenAI",
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter (Free)",
        endpointUrl = "https://openrouter.ai/api/v1/chat/completions",
        allowedHost = "openrouter.ai",
        defaultModel = "meta-llama/llama-3.3-70b-instruct:free",
        suggestedModels = listOf(
            "meta-llama/llama-3.3-70b-instruct:free",
            "google/gemma-3-27b-it:free",
            "deepseek/deepseek-chat-v3-0324:free",
            "qwen/qwen3-coder:free",
        ),
        note = "Decenas de modelos gratuitos rotando con una sola clave",
        extraHeaders = mapOf("X-Title" to "Chat Local"),
    ),
    MISTRAL(
        id = "mistral",
        displayName = "Mistral AI",
        endpointUrl = "https://api.mistral.ai/v1/chat/completions",
        allowedHost = "api.mistral.ai",
        defaultModel = "mistral-small-latest",
        suggestedModels = listOf("mistral-small-latest", "open-mistral-nemo", "codestral-latest"),
        note = "Excelente en español y código · nivel gratuito",
    ),
    SAMBANOVA(
        id = "sambanova",
        displayName = "SambaNova Cloud",
        endpointUrl = "https://api.sambanova.ai/v1/chat/completions",
        allowedHost = "api.sambanova.ai",
        defaultModel = "Meta-Llama-3.3-70B-Instruct",
        suggestedModels = listOf("Meta-Llama-3.3-70B-Instruct", "Meta-Llama-3.1-8B-Instruct", "DeepSeek-R1-Distill-Llama-70B"),
        note = "Modelos grandes de código abierto a alta velocidad",
    ),
    GITHUB_MODELS(
        id = "github_models",
        displayName = "GitHub Models",
        endpointUrl = "https://models.inference.ai.azure.com/chat/completions",
        allowedHost = "models.inference.ai.azure.com",
        defaultModel = "gpt-4o-mini",
        suggestedModels = listOf("gpt-4o-mini", "Meta-Llama-3.3-70B-Instruct", "Phi-4"),
        note = "Usa un Personal Access Token de GitHub (solo permiso models)",
    ),
    HUGGINGFACE(
        id = "huggingface",
        displayName = "Hugging Face Router",
        endpointUrl = "https://router.huggingface.co/v1/chat/completions",
        allowedHost = "router.huggingface.co",
        defaultModel = "Qwen/Qwen2.5-72B-Instruct",
        suggestedModels = listOf("Qwen/Qwen2.5-72B-Instruct", "meta-llama/Llama-3.3-70B-Instruct", "google/gemma-3-27b-it"),
        note = "Acceso unificado a modelos open-source con token HF",
    );

    companion object {
        val ALLOWED_HOSTS: Set<String> = entries.map { it.allowedHost }.toSet()
    }
}
