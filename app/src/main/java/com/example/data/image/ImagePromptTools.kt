package com.example.data.image

import com.example.data.model.TextProcessing
import kotlin.math.roundToInt
import kotlin.random.Random

data class PromptCategory(
    val title: String,
    val chips: List<Pair<String, String>>,
)

data class PromptIssue(
    val message: String,
    val isError: Boolean = false,
)

data class ClipSplit(
    val activeText: String,
    val overflowText: String,
    val totalTokens: Int,
)

object ImagePromptTools {

    const val CLIP_TOKEN_LIMIT = 77

    private val TAG_WEIGHT_REGEX = Regex("^\\((.+):([0-9]+(?:\\.[0-9]+)?)\\)$")

    val BUILDER_CATEGORIES: List<PromptCategory> = listOf(
        PromptCategory(
            title = "Encuadre",
            chips = listOf(
                "Primer plano" to "close-up shot",
                "Retrato busto" to "upper body portrait",
                "Cuerpo completo" to "full body shot",
                "Plano amplio" to "wide angle shot",
                "Vista cenital" to "from above, bird's eye view",
                "Contrapicado" to "low angle shot",
            ),
        ),
        PromptCategory(
            title = "Iluminación",
            chips = listOf(
                "Hora dorada" to "golden hour lighting, warm sunlight",
                "Luz suave" to "soft diffused natural light",
                "Estudio" to "studio lighting, rim light",
                "Neón" to "neon lights, colorful reflections",
                "Atardecer" to "sunset backlight, dramatic sky",
                "Cinematográfica" to "cinematic lighting, volumetric rays",
            ),
        ),
        PromptCategory(
            title = "Cámara / Lente",
            chips = listOf(
                "35mm" to "35mm lens, natural perspective",
                "85mm retrato" to "85mm portrait lens, shallow depth of field",
                "Bokeh" to "creamy bokeh background",
                "Película" to "film grain, analog photography",
                "Macro" to "macro lens, extreme detail",
                "Nítida" to "sharp focus, high clarity",
            ),
        ),
        PromptCategory(
            title = "Calidad",
            chips = listOf(
                "Alta calidad" to "masterpiece, best quality, highres",
                "Ultra detalle" to "ultra detailed, intricate textures",
                "Piel natural" to "natural skin texture, subtle imperfections",
                "Colores vivos" to "vibrant colors, balanced contrast",
                "Sin grano" to "clean image, crisp details",
            ),
        ),
    )

    val NEGATIVE_PRESETS: List<Pair<String, String>> = listOf(
        "Básico" to DEFAULT_IMAGE_NEGATIVE_PROMPT,
        "Manos / Anatomía" to "bad anatomy, bad hands, extra fingers, missing fingers, fused fingers, extra limbs, malformed limbs, mutated hands, long neck, crossed eyes, deformed",
        "Fotorrealismo" to "cartoon, anime, 3d render, cgi, illustration, plastic skin, airbrushed, oversaturated, doll, uncanny valley, watermark, text, blurry",
        "Anime limpio" to "3d, photorealistic, photo, ugly, bad anatomy, bad hands, extra fingers, blurry, lowres, worst quality, low quality, text, signature, watermark",
        "Sin texto / firmas" to "text, watermark, signature, logo, username, caption, subtitle, border, frame, stamp, qr code",
    )

    val OFFLINE_TAG_SUGGESTIONS: List<String> = listOf(
        "photorealistic", "raw photo", "natural skin texture", "portrait", "upper body", "full body",
        "golden hour", "soft light", "studio lighting", "dramatic lighting", "rim light", "neon lights",
        "depth of field", "bokeh", "85mm lens", "35mm film", "cinematic lighting", "film still",
        "detailed eyes", "detailed face", "dynamic pose", "candid photo", "looking at viewer",
        "beach", "ocean waves", "sunset", "cyberpunk city", "rainy street", "forest", "cozy cafe",
        "mountain landscape", "magical atmosphere", "anime style", "watercolor", "oil painting",
        "masterpiece", "best quality", "sharp focus", "intricate details", "vibrant colors",
    )

    private val OFFLINE_TAG_SUGGESTIONS_LOWER: List<Pair<String, String>> =
        OFFLINE_TAG_SUGGESTIONS.map { it to it.lowercase() }

    private val CONTRADICTION_PAIRS: List<Triple<Set<String>, Set<String>, String>> = listOf(
        Triple(
            setOf("daylight", "sunny day", "bright sun", "noon", "morning sun"),
            setOf("midnight", "pitch black", "nighttime", "dark night", "starry night"),
            "Mezcla día soleado y noche oscura",
        ),
        Triple(
            setOf("photorealistic", "raw photo", "photograph", "dslr", "film still"),
            setOf("anime", "cartoon", "chibi", "manga", "watercolor"),
            "Mezcla fotorrealismo con estilo anime/dibujo",
        ),
        Triple(
            setOf("close-up", "closeup", "headshot", "face focus"),
            setOf("full body", "wide shot", "distant view", "far away"),
            "Mezcla primer plano con cuerpo completo/plano amplio",
        ),
        Triple(
            setOf("indoors", "bedroom", "living room", "kitchen", "office"),
            setOf("beach", "ocean", "forest", "desert", "mountain peak"),
            "Mezcla interior con escenario exterior",
        ),
        Triple(
            setOf("monochrome", "black and white", "grayscale"),
            setOf("vibrant colors", "colorful", "rainbow", "neon lights"),
            "Mezcla blanco y negro con colores vibrantes",
        ),
    )

    /**
     * OPTIMIZADO: O(n) en vez de O(n²). Estima tokens incrementalmente con StringBuilder.
     */
    fun splitClipOverflow(prompt: String, limit: Int = CLIP_TOKEN_LIMIT): ClipSplit {
        val total = TextProcessing.estimateTokens(prompt)
        if (total <= limit || prompt.isBlank()) {
            return ClipSplit(activeText = prompt, overflowText = "", totalTokens = total)
        }

        val active = StringBuilder()
        val overflow = StringBuilder()
        var activeTokens = 0
        var overflowStarted = false

        // split sin map/filter intermedios: recorremos manualmente
        var start = 0
        val n = prompt.length
        while (start <= n) {
            var end = prompt.indexOf(',', start).let { if (it < 0) n else it }
            // trim
            var s = start
            while (s < end && prompt[s].isWhitespace()) s++
            var e = end
            while (e > s && prompt[e - 1].isWhitespace()) e--
            if (e > s) {
                val part = prompt.substring(s, e)
                val partTokens = TextProcessing.estimateTokens(part)
                val sep = if (active.isNotEmpty()) 1 else 0
                if (!overflowStarted && activeTokens + sep + partTokens <= limit) {
                    if (active.isNotEmpty()) active.append(", ")
                    active.append(part)
                    activeTokens += sep + partTokens
                } else {
                    overflowStarted = true
                    if (overflow.isNotEmpty()) overflow.append(", ")
                    overflow.append(part)
                }
            }
            if (end >= n) break
            start = end + 1
        }
        return ClipSplit(
            activeText = active.toString(),
            overflowText = overflow.toString(),
            totalTokens = total,
        )
    }

    fun analyzePrompt(prompt: String, negativePrompt: String = ""): List<PromptIssue> {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return emptyList()
        val issues = mutableListOf<PromptIssue>()
        val lower = trimmed.lowercase()

        val tokens = TextProcessing.estimateTokens(trimmed)
        if (tokens > CLIP_TOKEN_LIMIT) {
            issues += PromptIssue(
                "Supera $CLIP_TOKEN_LIMIT tokens (~$tokens): SD 1.5 ignorará los términos finales.",
                isError = true,
            )
        }

        val negTokens = TextProcessing.estimateTokens(negativePrompt)
        if (negTokens > CLIP_TOKEN_LIMIT) {
            issues += PromptIssue(
                "El prompt negativo supera $CLIP_TOKEN_LIMIT tokens (~$negTokens).",
                isError = false,
            )
        }

        for ((groupA, groupB, msg) in CONTRADICTION_PAIRS) {
            var hasA = false
            for (s in groupA) if (lower.contains(s)) { hasA = true; break }
            if (!hasA) continue
            var hasB = false
            for (s in groupB) if (lower.contains(s)) { hasB = true; break }
            if (hasB) issues += PromptIssue("Posible contradicción: $msg.", isError = false)
        }

        // Duplicados y conflictos: una sola pasada, sin listas intermedias grandes
        val seen = HashMap<String, Int>(16)
        val conflictsWithNeg = LinkedHashSet<String>()
        val negTags = if (negativePrompt.isNotBlank()) {
            val set = HashSet<String>(16)
            for (tok in negativePrompt.split(',')) {
                val t = tok.trim().lowercase()
                if (t.length > 3) set += t
            }
            set
        } else null

        for (tok in trimmed.split(',')) {
            val t = tok.trim().lowercase()
            if (t.length <= 2) continue
            val prev = seen[t]
            if (prev != null) {
                seen[t] = prev + 1
            } else {
                seen[t] = 1
                if (negTags != null && negTags.contains(t)) conflictsWithNeg += t
            }
        }

        val duplicates = seen.entries.filter { it.value > 1 }.map { it.key }
        if (duplicates.isNotEmpty()) {
            issues += PromptIssue(
                "Etiquetas repetidas: ${duplicates.take(3).joinToString(", ")}.",
                isError = false,
            )
        }

        if (conflictsWithNeg.isNotEmpty()) {
            issues += PromptIssue(
                "Conflicto positivo/negativo: ${conflictsWithNeg.take(3).joinToString(", ")}.",
                isError = true,
            )
        }

        return issues
    }

    fun adjustTagWeight(tag: String, delta: Float): String {
        val clean = tag.trim()
        if (clean.isEmpty()) return clean
        val match = TAG_WEIGHT_REGEX.matchEntire(clean)
        val base: String
        val currentWeight: Float
        if (match != null) {
            base = match.groupValues[1].trim()
            currentWeight = match.groupValues[2].toFloatOrNull() ?: 1.0f
        } else {
            base = clean.trim('(', ')')
            currentWeight = 1.0f
        }
        val next = (((currentWeight + delta) * 10f).roundToInt() / 10f).coerceIn(0.5f, 1.8f)
        return if (kotlin.math.abs(next - 1.0f) < 0.05f) base
        else "($base:${"%.1f".format(java.util.Locale.US, next)})"
    }

    fun appendTag(prompt: String, tag: String): String {
        if (prompt.isBlank()) return tag
        // Búsqueda directa case-insensitive sin crear listas
        var start = 0
        val n = prompt.length
        val tagLen = tag.length
        while (start <= n) {
            val end = prompt.indexOf(',', start).let { if (it < 0) n else it }
            var s = start
            while (s < end && prompt[s].isWhitespace()) s++
            var e = end
            while (e > s && prompt[e - 1].isWhitespace()) e--
            if (e - s == tagLen && prompt.regionMatches(s, tag, 0, tagLen, ignoreCase = true)) {
                return prompt
            }
            if (end >= n) break
            start = end + 1
        }
        return "$prompt, $tag"
    }

    fun mergeTags(base: String, addition: String): String {
        if (addition.isBlank()) return base.trim()
        var out = base.trim()
        var start = 0
        val n = addition.length
        while (start <= n) {
            val end = addition.indexOf(',', start).let { if (it < 0) n else it }
            var s = start
            while (s < end && addition[s].isWhitespace()) s++
            var e = end
            while (e > s && addition[e - 1].isWhitespace()) e--
            if (e > s) out = appendTag(out, addition.substring(s, e))
            if (end >= n) break
            start = end + 1
        }
        return out
    }

    fun bumpLastTagWeight(prompt: String, delta: Float): String {
        val lastComma = prompt.lastIndexOf(',')
        if (lastComma < 0) return adjustTagWeight(prompt, delta)
        val head = prompt.substring(0, lastComma + 1)
        val tail = prompt.substring(lastComma + 1).trim()
        if (tail.isEmpty()) return prompt
        return head + " " + adjustTagWeight(tail, delta)
    }

    fun suggestTags(currentPrompt: String, maxResults: Int = 6): List<String> {
        val tail = currentPrompt.substringAfterLast(',').trim().lowercase()
        if (tail.length < 2) return emptyList()
        val already = HashSet<String>(8)
        for (tok in currentPrompt.split(',')) {
            already += tok.trim().lowercase()
        }
        val out = ArrayList<String>(maxResults)
        for ((original, lower) in OFFLINE_TAG_SUGGESTIONS_LOWER) {
            if (lower.contains(tail) && lower !in already) {
                out += original
                if (out.size >= maxResults) break
            }
        }
        return out
    }

    fun blendPrompts(promptA: String, promptB: String, weightA: Float): String {
        val ratioA = weightA.coerceIn(0f, 1f)
        val tagsA = splitCleanDistinct(promptA)
        val tagsB = splitCleanDistinct(promptB)
        if (tagsA.isEmpty()) return tagsB.joinToString(", ")
        if (tagsB.isEmpty()) return tagsA.joinToString(", ")

        val keepA = (tagsA.size * ratioA).roundToInt().coerceIn(0, tagsA.size)
        val keepB = (tagsB.size * (1f - ratioA)).roundToInt().coerceIn(0, tagsB.size)

        val seen = HashSet<String>(keepA + keepB)
        val sb = StringBuilder()
        for (i in 0 until keepA) {
            val t = tagsA[i]
            if (seen.add(t.lowercase())) {
                if (sb.isNotEmpty()) sb.append(", ")
                sb.append(t)
            }
        }
        for (i in 0 until keepB) {
            val t = tagsB[i]
            if (seen.add(t.lowercase())) {
                if (sb.isNotEmpty()) sb.append(", ")
                sb.append(t)
            }
        }
        return TextProcessing.trimPromptTokens(sb.toString(), maxTokens = CLIP_TOKEN_LIMIT - 4)
    }

    private fun splitCleanDistinct(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<String>(8)
        val seen = HashSet<String>(8)
        var start = 0
        val n = text.length
        while (start <= n) {
            val end = text.indexOf(',', start).let { if (it < 0) n else it }
            var s = start
            while (s < end && text[s].isWhitespace()) s++
            var e = end
            while (e > s && text[e - 1].isWhitespace()) e--
            if (e > s) {
                val part = text.substring(s, e)
                if (seen.add(part)) out += part
            }
            if (end >= n) break
            start = end + 1
        }
        return out
    }

    fun generateRandomIdea(random: Random = Random.Default): String {
        val subjects = listOf(
            "young traveler", "cyberpunk courier", "lone astronaut", "vintage detective",
            "mountain hiker", "street photographer", "botanist in greenhouse", "futuristic samurai",
            "cafe barista", "cozy ginger cat", "fantasy alchemist", "classic sports car",
        )
        val settings = listOf(
            "rainy neon street in Tokyo", "sunlit Mediterranean beach", "misty pine forest at dawn",
            "ancient stone library", "rooftop overlooking glowing city", "quiet desert canyon",
            "snowy Nordic cabin", "bustling night market", "tranquil botanical garden",
        )
        val lighting = listOf(
            "golden hour sunlight", "soft cinematic lighting", "dramatic rim light",
            "warm lantern glow", "cool twilight atmosphere", "volumetric fog rays",
        )
        val camera = listOf(
            "85mm portrait lens, shallow depth of field", "35mm film photography, natural grain",
            "wide angle cinematic frame", "sharp focus, editorial composition",
        )
        val style = listOf(
            "photorealistic, natural textures", "detailed anime illustration, vibrant colors",
            "painterly concept art, rich contrast", "film still, balanced colors",
        )
        return buildString(160) {
            append(subjects.random(random)).append(", ")
            append(settings.random(random)).append(", ")
            append(lighting.random(random)).append(", ")
            append(camera.random(random)).append(", ")
            append(style.random(random))
        }
    }
}