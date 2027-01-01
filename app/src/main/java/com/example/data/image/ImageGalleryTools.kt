package com.example.data.image

import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

object ImageGalleryTools {

    const val TRASH_RETENTION_DAYS = 30
    const val TRASH_RETENTION_MS = TRASH_RETENTION_DAYS * 24L * 60L * 60L * 1000L

    private val KEYWORD_TAGS = listOf(
        "retrato" to listOf("portrait", "retrato", "face", "rostro", "close-up", "headshot"),
        "anime" to listOf("anime", "manga", "chibi", "cel shading"),
        "realismo" to listOf("photorealistic", "raw photo", "realistic", "realismo", "dslr", "85mm"),
        "cyberpunk" to listOf("cyberpunk", "neon", "futuristic", "sci-fi", "ciudad neón"),
        "fantasía" to listOf("fantasy", "magic", "dragon", "wizard", "fantasía", "elf"),
        "paisaje" to listOf("landscape", "mountain", "beach", "forest", "city", "paisaje", "playa", "bosque"),
        "noche" to listOf("night", "noche", "moon", "midnight", "dark"),
        "cine" to listOf("cinematic", "film still", "cine", "bokeh", "depth of field"),
        "acuarela" to listOf("watercolor", "acuarela", "oil painting", "sketch", "boceto"),
        "matriz" to listOf("matriz ", "hoja de contactos"),
        "estudio" to listOf("infographic", "diagram", "flashcard", "study card", "esquema"),
    )

    private val WS_SPLIT = Regex("\\s+")
    private val SENTENCE_SPLIT = Regex("(?<=\\.|!|\\?|\\n)\\s+")

    /**
     * Cache de strings lower y tags extraídos por record.
     *
     * Motivo: antes `matchesSearch` hacía `record.prompt.lowercase()` + `negativePrompt.lowercase()`
     * + `modelName.lowercase()` + `joinToString(...).lowercase()` en CADA llamada, para CADA record,
     * en CADA tecla del buscador. Con 500 imágenes y el usuario escribiendo rápido, son
     * decenas de miles de allocations de String por segundo.
     *
     * Este cache vive a nivel de JVM (singleton del object) y se indexa por `record.id`.
     * Se invalida si `deletedAt` o el tamaño de `autoTags` cambia, y se vacía por completo
     * si crece demasiado (> MAX_CACHE_ENTRIES) para no retener memoria indefinidamente.
     */
    private const val MAX_CACHE_ENTRIES = 2000

    private data class LoweredRecord(
        val promptLower: String,
        val negativeLower: String,
        val modelLower: String,
        val seedStr: String,
        val dimStr: String,
        val tags: List<String>,
        val tagStr: String,
        val deletedAt: Long?,
        val autoTagsSize: Int,
    )

    private val lowerCache = ConcurrentHashMap<String, LoweredRecord>()

    private fun loweredFor(record: GeneratedImageRecord): LoweredRecord {
        val existing = lowerCache[record.id]
        // Reusar si: existe y los campos que pueden cambiar (deletedAt, autoTags.size)
        // no se han modificado. Prompt/negative/model/seed/dim son inmutables en un record
        // (nunca se editan en la app, solo se crea una versión nueva con nuevo id).
        if (existing != null &&
            existing.deletedAt == record.deletedAt &&
            existing.autoTagsSize == record.autoTags.size
        ) {
            return existing
        }
        val tags = record.autoTags.ifEmpty {
            extractAutoTags(record.prompt, record.modelName, record.width, record.height)
        }
        val fresh = LoweredRecord(
            promptLower = record.prompt.lowercase(),
            negativeLower = record.negativePrompt.lowercase(),
            modelLower = record.modelName.lowercase(),
            seedStr = record.seed.toString(),
            dimStr = "${record.width}x${record.height}",
            tags = tags,
            tagStr = tags.joinToString(" ") { "#$it $it" }.lowercase(),
            deletedAt = record.deletedAt,
            autoTagsSize = record.autoTags.size,
        )
        // Cap defensivo: si el cache crece demasiado, lo vaciamos por completo.
        // Preferimos un pico puntual de re-cálculo a retener memoria indefinidamente.
        if (lowerCache.size >= MAX_CACHE_ENTRIES) {
            lowerCache.clear()
        }
        lowerCache[record.id] = fresh
        return fresh
    }

    fun extractAutoTags(
        prompt: String,
        modelName: String,
        width: Int,
        height: Int,
    ): List<String> {
        val lower = prompt.lowercase()
        val tags = linkedSetOf<String>()
        for ((tag, keywords) in KEYWORD_TAGS) {
            if (keywords.any { it in lower }) tags += tag
        }
        if (width >= 1024 || height >= 1024) tags += "hd"
        if (width != height) tags += if (width > height) "horizontal" else "vertical"
        modelName.trim().lowercase().takeIf { it.isNotBlank() && it != "local sd" }?.let {
            val shortModel = it.substringBefore(' ').take(16)
            if (shortModel.isNotBlank()) tags += shortModel
        }
        return tags.take(6)
    }

    /**
     * Búsqueda más eficiente: usa el cache de strings lower por record.
     * Evita recalcular `prompt.lowercase()`, `tags`, etc. en cada tecla del buscador.
     *
     * Orden de checks:
     *  1. Banderas baratas (deletedAt, isInVault, albumFilter) — cortan rápido.
     *  2. tagFilter — usa tags del cache.
     *  3. Query — token por token contra campos del cache.
     *  4. `tagStr` lazy — solo se construye si el token no se encontró en otro campo.
     */
    fun matchesSearch(
        record: GeneratedImageRecord,
        query: String,
        tagFilter: String?,
        albumFilter: String?,
        showVaultOnly: Boolean,
    ): Boolean {
        if (record.deletedAt != null) return false
        if (showVaultOnly && !record.isInVault) return false
        if (!showVaultOnly && record.isInVault) return false
        if (albumFilter != null && record.albumId != albumFilter) return false

        val cached = loweredFor(record)

        if (tagFilter != null && tagFilter !in cached.tags) return false

        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        val tokens = q.split(WS_SPLIT).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return true

        for (token in tokens) {
            // Búsqueda en campos ya normalizados del cache. El orden va de más probable
            // (prompt) a menos probable (dim, seed) para cortar antes.
            if (token in cached.promptLower) continue
            if (token in cached.negativeLower) continue
            if (token in cached.modelLower) continue
            if (token in cached.seedStr) continue
            if (token in cached.dimStr) continue
            // `tagStr` solo se consulta si los demás fallaron. Evita escanear tags
            // en el caso feliz (token en prompt).
            if (token in cached.tagStr) continue
            return false
        }
        return true
    }

    fun collectTopTags(records: List<GeneratedImageRecord>, limit: Int = 10): List<Pair<String, Int>> {
        val counts = linkedMapOf<String, Int>()
        for (rec in records) {
            if (rec.deletedAt != null) continue
            // Usa tags del cache en vez de recalcular extractAutoTags por record.
            val tags = loweredFor(rec).tags
            for (t in tags) {
                counts[t] = (counts[t] ?: 0) + 1
            }
        }
        return counts.entries.sortedByDescending { it.value }.take(limit).map { it.key to it.value }
    }

    fun resolveLineage(
        record: GeneratedImageRecord,
        allRecords: List<GeneratedImageRecord>,
    ): Pair<List<GeneratedImageRecord>, List<GeneratedImageRecord>> {
        val byId = allRecords.associateBy { it.id }
        val ancestors = mutableListOf<GeneratedImageRecord>()
        var cursorId = record.parentRecordId
        val visited = mutableSetOf(record.id)
        while (cursorId != null && cursorId !in visited && ancestors.size < 8) {
            val parent = byId[cursorId] ?: break
            visited += parent.id
            ancestors += parent
            cursorId = parent.parentRecordId
        }
        val children = allRecords.filter { it.parentRecordId == record.id && it.deletedAt == null }
        return ancestors.reversed() to children
    }

    fun daysRemainingInTrash(deletedAt: Long, nowMs: Long = System.currentTimeMillis()): Int {
        val age = (nowMs - deletedAt).coerceAtLeast(0L)
        val remainingMs = (TRASH_RETENTION_MS - age).coerceAtLeast(0L)
        return kotlin.math.ceil(remainingMs / (24.0 * 60.0 * 60.0 * 1000.0)).toInt()
    }

    fun splitStoryIntoScenes(
        story: String,
        styleSuffix: String = "cinematic illustration, consistent lighting, detailed background, masterpiece",
        maxScenes: Int = 6,
    ): List<String> {
        val cleaned = story.replace("\r\n", "\n").trim()
        if (cleaned.isEmpty()) return emptyList()
        val rawSegments = cleaned
            .split(SENTENCE_SPLIT)
            .map { it.trim().trimEnd('.', ' ') }
            .filter { it.length >= 6 }
            .ifEmpty { listOf(cleaned) }
            .take(maxScenes.coerceIn(1, 8))

        val style = styleSuffix.trim()
        return rawSegments.map { scene ->
            val clipped = scene.take(220)
            if (style.isNotBlank()) "$clipped, $style" else clipped
        }
    }

    fun buildStudyCardPrompt(topic: String, keyDetail: String = ""): String {
        val cleanTopic = topic.trim().ifBlank { "biology cell structure" }
        val extra = keyDetail.trim()
        return buildString {
            append("clean minimalist educational study card illustration of $cleanTopic")
            if (extra.isNotBlank()) append(", highlighting $extra")
            append(", soft cream background, vector infographic style, crisp shapes, high clarity, balanced composition")
        }
    }

    fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("chatlocal_vault:$pin".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, storedHash: String?): Boolean {
        if (storedHash.isNullOrBlank() || pin.length < 4) return false
        return hashPin(pin) == storedHash
    }

    /**
     * Limpia el cache de strings lower. Llamar cuando la galería se recarga por completo
     * (ej: tras restore de backup) o si se detecta que el cache está desactualizado.
     * No es obligatorio llamarlo: el cache se auto-invalida por entry y se vacía solo
     * al exceder MAX_CACHE_ENTRIES.
     */
    fun clearSearchCache() {
        lowerCache.clear()
    }
}