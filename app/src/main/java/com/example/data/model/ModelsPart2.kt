package com.example.data.model

import java.text.Normalizer

object TextProcessing {
    val commonSpanishStopWords = setOf(
        "para", "como", "este", "esta", "pero", "porque", "sobre", "cuando", "donde", "tiene",
        "puedo", "puede", "hola", "gracias", "base", "quiero", "dime", "cual", "entre", "desde",
        "todo", "documento", "hacer", "favor", "unos", "unas", "esto", "esos", "esas", "algo",
    )

    // Regex precompiladas: antes se compilaban en cada llamada → GC + CPU
    private val RX_DIACRITICS = Regex("\\p{Mn}+")
    private val RX_WHITESPACE = Regex("\\s+")
    private val RX_NON_ALNUM = Regex("[^a-z0-9]+")
    private val RX_TOKEN = Regex("[A-Za-z]+|[0-9]|[^\\sA-Za-z0-9]")
    private val RX_HASHTAG = Regex("#[\\p{L}\\p{N}_]+")
    private val RX_CODE_FENCE = Regex("```[^\\n]*\\n([\\s\\S]*?)```")
    private val RX_CODE_BLOCK = Regex("```[\\s\\S]*?```")
    private val RX_MD_IMAGE = Regex("!\\[([^]]*)]\\([^)]+\\)")
    private val RX_MD_MARKS = Regex("[*#`>]")

    fun stripAccents(input: CharSequence): String =
        Normalizer.normalize(input, Normalizer.Form.NFD).replace(RX_DIACRITICS, "")

    fun normalizeForSearch(input: CharSequence): String =
        stripAccents(input).lowercase().replace(RX_WHITESPACE, " ")

    fun extractKeywords(text: String): Set<String> {
        val stripped = stripAccents(text.lowercase())
        val out = HashSet<String>(8)
        for (word in stripped.split(RX_NON_ALNUM)) {
            if (word.length <= 3) continue
            val noS = if (word.endsWith('s')) word.substring(0, word.length - 1) else word
            val norm = if (noS.length > 4 && noS.endsWith('e')) noS.substring(0, noS.length - 1) else noS
            out.add(norm)
        }
        return out
    }

    /**
     * OPTIMIZADO: sin Regex. Estimación equivalente a la anterior:
     * cada token (letras / dígito / signo) cuenta 1 + (len-1)/7.
     */
    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        var total = 0
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                i++; continue
            }
            if ((c in 'A'..'Z') || (c in 'a'..'z')) {
                var len = 1
                i++
                while (i < n) {
                    val d = text[i]
                    if ((d in 'A'..'Z') || (d in 'a'..'z')) { len++; i++ } else break
                }
                total += 1 + (len - 1) / 7
            } else if (c in '0'..'9') {
                i++
                total += 1
            } else {
                i++
                total += 1
            }
        }
        return total
    }

    /**
     * OPTIMIZADO: sin joinToString() en el while → O(n), no O(n²).
     */
    fun trimPromptTokens(prompt: String, maxTokens: Int = 70): String {
        if (prompt.isBlank()) return ""
        val parts = ArrayList<String>(8)
        val seen = HashSet<String>(8)
        var start = 0
        val n = prompt.length
        while (start <= n) {
            val end = prompt.indexOf(',', start).let { if (it < 0) n else it }
            var s = start
            while (s < end && prompt[s].isWhitespace()) s++
            var e = end
            while (e > s && prompt[e - 1].isWhitespace()) e--
            if (e > s) {
                val part = prompt.substring(s, e)
                if (seen.add(part)) parts.add(part)
            }
            if (end >= n) break
            start = end + 1
        }
        if (parts.isEmpty()) return ""

        // Estima tokens incrementalmente y corta desde el final si excede
        var total = 0
        var cut = parts.size
        for (i in parts.indices) {
            val t = estimateTokens(parts[i])
            val sep = if (i > 0) 1 else 0
            if (total + sep + t > maxTokens) { cut = i; break }
            total += sep + t
        }
        if (cut <= 1) cut = maxOf(1, minOf(cut, parts.size))

        val sb = StringBuilder(parts.size * 16)
        for (i in 0 until cut) {
            if (i > 0) sb.append(", ")
            sb.append(parts[i])
        }
        return sb.toString()
    }

    fun extractTags(texts: List<String>): List<String> {
        if (texts.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>(8)
        for (text in texts) {
            for (m in RX_HASHTAG.findAll(text)) out.add(m.value.lowercase())
        }
        return out.toList()
    }

    fun extractCodeBlocks(markdown: String): String {
        if (markdown.indexOf("```") < 0) return ""
        val sb = StringBuilder()
        for (m in RX_CODE_FENCE.findAll(markdown)) {
            if (sb.isNotEmpty()) sb.append("\n\n")
            sb.append(m.groupValues[1])
        }
        return sb.toString().trimEnd()
    }

    fun stripMarkdownForSpeech(markdown: String): String {
        val upTo = markdown.indexOf("📄").let { if (it < 0) markdown else markdown.substring(0, it) }
        var s = upTo.replace(RX_CODE_BLOCK, " bloque de código ")
        s = s.replace(RX_MD_IMAGE, " ")
        s = s.replace(RX_MD_MARKS, "")
        return s.trim()
    }
}
