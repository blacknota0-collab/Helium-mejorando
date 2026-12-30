package com.example.data.ai.cloud

import com.example.data.security.NetworkShield
import com.example.data.security.WebSafetyGuard
import com.example.data.video.VideoSecurityPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

data class CloudChatMessage(
    val role: String,
    val content: String,
    val senderName: String? = null,
)

data class RouterCompletionResult(
    val text: String,
    val engineLabel: String,
    val usedLocalFallback: Boolean,
    val attemptsSummary: List<String>,
)

data class ProviderCooldownState(
    val provider: CloudAiProvider,
    val blockedRemainingSec: Long,
    val lastError: String = "",
)

/**
 * Hardened multi-provider Cloud AI fallback router with automatic local-LLM fallback.
 *
 * Security & reliability guarantees:
 * - Routes every call through [NetworkShield.createSafeAiClient] (TLS 1.2/1.3, DNS-pinned public IPs,
 *   no cookies, no cache, no automatic redirects, strict official host allowlist).
 * - Parses HTTP 429 `Retry-After` headers (capped 15..300s, default 60s) and trips per-provider cooldowns.
 * - Scrubs all API keys, Bearer tokens, and secret-like strings from every error message.
 * - Fences untrusted external text via [WebSafetyGuard] against indirect prompt injection.
 * - Bounds multi-bot sequential history (`MAX_HISTORY_MESSAGES = 15`, `MAX_MULTI_BOT_TURNS = 4`).
 * - Falls back seamlessly to on-device local inference when all cloud providers fail or lack keys.
 */
class AiFallbackRouter(
    private val client: OkHttpClient = sharedAiClient,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val blockedUntilMs = ConcurrentHashMap<CloudAiProvider, Long>()
    private val lastErrors = ConcurrentHashMap<CloudAiProvider, String>()

    suspend fun completeWithFallback(
        providerOrder: List<CloudAiProvider>,
        keyLookup: (CloudAiProvider) -> String?,
        enabledLookup: (CloudAiProvider) -> Boolean,
        modelLookup: (CloudAiProvider) -> String,
        systemPrompt: String,
        messages: List<CloudChatMessage>,
        temperature: Double = 0.5,
        maxTokens: Int = 700,
        untrustedExternalText: String? = null,
        localFallback: (suspend (systemPrompt: String, userPrompt: String) -> Result<String>)? = null,
    ): Result<RouterCompletionResult> = withContext(Dispatchers.IO) {
        val attempts = mutableListOf<String>()
        val safeSystemPrompt = systemPrompt.trim().take(2_500)

        val finalMessages = if (!untrustedExternalText.isNullOrBlank()) {
            val guarded = WebSafetyGuard.buildGuardedAiPrompt(
                taskDirective = messages.lastOrNull()?.content.orEmpty().ifBlank { "Responde de forma clara." },
                untrustedExternalText = untrustedExternalText,
                sourceLabel = "teledrive",
            )
            val prefix = messages.dropLast(1)
            prefix + CloudChatMessage(role = "user", content = guarded.userPrompt)
        } else {
            messages.takeLast(MAX_HISTORY_MESSAGES)
        }

        val now = clockMs()
        for (provider in providerOrder) {
            if (!enabledLookup(provider)) continue
            val apiKey = keyLookup(provider)?.trim().orEmpty()
            if (apiKey.isEmpty()) continue

            val until = blockedUntilMs[provider] ?: 0L
            if (now < until) {
                val rem = ((until - now) + 999L) / 1000L
                attempts += "${provider.displayName}: en enfriamiento (${rem}s)"
                continue
            }

            if (!NetworkShield.checkRateLimit("cloud_ai_${provider.id}", MAX_REQ_PER_MIN_PER_PROVIDER, now)) {
                attempts += "${provider.displayName}: límite local por minuto"
                continue
            }

            val model = modelLookup(provider).trim().ifBlank { provider.defaultModel }
            val result = invokeSingleProvider(
                provider = provider,
                apiKey = apiKey,
                model = model,
                systemPrompt = safeSystemPrompt,
                messages = finalMessages,
                temperature = temperature,
                maxTokens = maxTokens,
            )

            if (result.isSuccess) {
                val text = WebSafetyGuard.sanitizeAiWebOutput(result.getOrThrow())
                lastErrors.remove(provider)
                return@withContext Result.success(
                    RouterCompletionResult(
                        text = text,
                        engineLabel = "${provider.displayName} · $model",
                        usedLocalFallback = false,
                        attemptsSummary = attempts,
                    ),
                )
            } else {
                val msg = NetworkShield.scrubSensitiveTokens(result.exceptionOrNull()?.message.orEmpty())
                lastErrors[provider] = msg
                attempts += "${provider.displayName}: $msg"
            }
        }

        // Seamless automatic fallback to on-device LiteRT-LM when cloud fails / no keys / offline.
        if (localFallback != null) {
            val fallbackPrompt = finalMessages.joinToString("\n") { msg ->
                val label = msg.senderName?.takeIf { it.isNotBlank() } ?: msg.role
                "[$label]: ${msg.content}"
            }
            val localRes = localFallback(safeSystemPrompt, fallbackPrompt)
            if (localRes.isSuccess) {
                val text = WebSafetyGuard.sanitizeAiWebOutput(localRes.getOrThrow())
                return@withContext Result.success(
                    RouterCompletionResult(
                        text = text,
                        engineLabel = "IA Local en dispositivo",
                        usedLocalFallback = true,
                        attemptsSummary = attempts,
                    ),
                )
            } else {
                val localErr = NetworkShield.scrubSensitiveTokens(localRes.exceptionOrNull()?.message.orEmpty())
                attempts += "IA Local: $localErr"
            }
        }

        val summary = if (attempts.isEmpty()) {
            "No hay claves API configuradas ni modelo local disponible."
        } else {
            attempts.joinToString(" · ")
        }
        Result.failure(IllegalStateException(summary))
    }

    suspend fun testProvider(
        provider: CloudAiProvider,
        apiKey: String,
        model: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        invokeSingleProvider(
            provider = provider,
            apiKey = apiKey.trim(),
            model = model.trim().ifBlank { provider.defaultModel },
            systemPrompt = "Responde únicamente con: OK",
            messages = listOf(CloudChatMessage(role = "user", content = "ping")),
            temperature = 0.0,
            maxTokens = 16,
        ).map { WebSafetyGuard.sanitizeAiWebOutput(it).ifBlank { "OK" } }
    }

    private fun invokeSingleProvider(
        provider: CloudAiProvider,
        apiKey: String,
        model: String,
        systemPrompt: String,
        messages: List<CloudChatMessage>,
        temperature: Double,
        maxTokens: Int,
    ): Result<String> = runCatching {
        val uri = VideoSecurityPolicy.parseHttpsUri(provider.endpointUrl)
            ?: error("URL de proveedor inválida.")
        require(uri.host?.lowercase() in CloudAiProvider.ALLOWED_HOSTS) {
            "Servidor no permitido por política de seguridad."
        }
        require(VideoSecurityPolicy.isSafeHeaderValue(apiKey) && apiKey.length >= 10) {
            "Clave API inválida."
        }

        val msgArray = JSONArray()
        if (systemPrompt.isNotBlank()) {
            msgArray.put(JSONObject().put("role", "system").put("content", systemPrompt))
        }
        for (m in messages.takeLast(MAX_HISTORY_MESSAGES)) {
            val safeRole = when (m.role) {
                "assistant", "user", "system" -> m.role
                else -> "user"
            }
            msgArray.put(JSONObject().put("role", safeRole).put("content", m.content.take(4_000)))
        }

        val payload = JSONObject()
            .put("model", model)
            .put("messages", msgArray)
            .put("temperature", temperature.coerceIn(0.0, 1.5))
            .put("max_tokens", maxTokens.coerceIn(16, 2_048))
            .put("stream", false)

        val reqBuilder = Request.Builder()
            .url(provider.endpointUrl)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
        for ((k, v) in provider.extraHeaders) {
            if (VideoSecurityPolicy.isSafeHeaderValue(k) && VideoSecurityPolicy.isSafeHeaderValue(v)) {
                reqBuilder.header(k, v)
            }
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            val code = response.code
            if (code == 429) {
                val waitSec = parseRetryAfterSeconds(response.header("Retry-After"))
                tripCooldown(provider, waitSec, "Límite 429 (enfriamiento ${waitSec}s)")
                error("Límite 429 (pausa ${waitSec}s)")
            }
            if (code == 401 || code == 403) {
                tripCooldown(provider, AUTH_COOLDOWN_SEC, "Clave rechazada (HTTP $code)")
                error("Clave rechazada (HTTP $code)")
            }
            if (code in 500..599) {
                tripCooldown(provider, SERVER_ERR_COOLDOWN_SEC, "Servidor ocupado (HTTP $code)")
                error("Servidor ocupado (HTTP $code)")
            }
            if (code !in 200..299) {
                error("HTTP $code")
            }

            val bytes = response.body?.byteStream()?.use { stream ->
                readBounded(stream, MAX_RESPONSE_BYTES)
            } ?: ByteArray(0)
            val root = JSONObject(bytes.toString(Charsets.UTF_8))
            val content = root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()
            if (content.isEmpty()) error("Respuesta vacía del servidor")
            content
        }
    }

    fun tripCooldown(provider: CloudAiProvider, seconds: Long, reason: String = "") {
        val capped = seconds.coerceIn(15L, MAX_COOLDOWN_SEC)
        blockedUntilMs[provider] = clockMs() + (capped * 1_000L)
        if (reason.isNotBlank()) lastErrors[provider] = NetworkShield.scrubSensitiveTokens(reason)
    }

    fun clearCooldown(provider: CloudAiProvider) {
        blockedUntilMs.remove(provider)
        lastErrors.remove(provider)
    }

    fun cooldownSnapshot(): Map<CloudAiProvider, ProviderCooldownState> {
        val now = clockMs()
        return CloudAiProvider.entries.associateWith { provider ->
            val remMs = ((blockedUntilMs[provider] ?: 0L) - now).coerceAtLeast(0L)
            ProviderCooldownState(
                provider = provider,
                blockedRemainingSec = (remMs + 999L) / 1000L,
                lastError = lastErrors[provider].orEmpty(),
            )
        }
    }

    private fun readBounded(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(maxBytes, 16 * 1024))
        val buf = ByteArray(4 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) error("Respuesta demasiado grande")
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    companion object {
        const val MAX_HISTORY_MESSAGES = 15
        const val MAX_MULTI_BOT_TURNS = 4
        private const val MAX_REQ_PER_MIN_PER_PROVIDER = 12
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private const val DEFAULT_RETRY_AFTER_SEC = 60L
        private const val AUTH_COOLDOWN_SEC = 300L
        private const val SERVER_ERR_COOLDOWN_SEC = 30L
        private const val MAX_COOLDOWN_SEC = 300L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        val sharedAiClient: OkHttpClient by lazy { NetworkShield.createSafeAiClient() }
        val shared: AiFallbackRouter by lazy { AiFallbackRouter() }

        /** Parses HTTP `Retry-After` integer seconds header safely, falling back to 60s. */
        fun parseRetryAfterSeconds(rawHeader: String?): Long {
            val parsed = rawHeader?.trim()?.toLongOrNull() ?: return DEFAULT_RETRY_AFTER_SEC
            return parsed.coerceIn(15L, MAX_COOLDOWN_SEC)
        }

        /**
         * Rebuilds role-mapped conversation history for a collaborative multi-bot room:
         * - Own previous messages map to `assistant`.
         * - User or other bots' messages map to `user` tagged with `[Nombre]: contenido`.
         * - Capped at [MAX_HISTORY_MESSAGES] to preserve RAM and token budgets.
         */
        fun buildRoleMappedHistory(
            activeBotId: String,
            rawHistory: List<CloudChatMessage>,
        ): List<CloudChatMessage> {
            return rawHistory.takeLast(MAX_HISTORY_MESSAGES).map { msg ->
                if (msg.role == "assistant" && msg.senderName == activeBotId) {
                    CloudChatMessage(role = "assistant", content = msg.content)
                } else {
                    val label = msg.senderName?.takeIf { it.isNotBlank() } ?: "Usuario"
                    CloudChatMessage(role = "user", content = "[$label]: ${msg.content}")
                }
            }
        }
    }
}
