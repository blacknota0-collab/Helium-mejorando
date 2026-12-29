package com.example.data.model

import androidx.compose.runtime.Immutable
import java.text.Normalizer
import kotlin.math.abs

enum class ConceptMapMode(
    val label: String,
    val description: String,
    val temperature: Double,
    val topK: Int,
    val topP: Double,
) {
    STRICT(
        label = "Estricto",
        description = "Solo hechos del texto, sin inventar",
        temperature = 0.15,
        topK = 10,
        topP = 0.85,
    ),
    BALANCED(
        label = "Equilibrado",
        description = "Fiel al texto y ordena relaciones",
        temperature = 0.45,
        topK = 32,
        topP = 0.92,
    ),
    CREATIVE(
        label = "Creativo",
        description = "Amplía analogías e ideas conectadas",
        temperature = 0.95,
        topK = 64,
        topP = 0.95,
    );

    companion object {
        const val CHAT_DEFAULT_TEMPERATURE = 0.15

        fun fromTemperature(temp: Double): ConceptMapMode = when {
            temp <= 0.28 -> STRICT
            temp <= 0.70 -> BALANCED
            else -> CREATIVE
        }

        fun topKFor(temp: Double): Int = when {
            temp <= 0.18 -> 10
            temp <= 0.30 -> 16
            temp <= 0.60 -> 32
            temp <= 0.85 -> 48
            else -> 64
        }

        fun topPFor(temp: Double): Double = when {
            temp <= 0.25 -> 0.85
            temp <= 0.65 -> 0.92
            else -> 0.95
        }
    }
}

enum class ConceptMapDensity(
    val label: String,
    val subtitle: String,
    val targetNodesText: String,
    val maxNodes: Int,
    val maxEdges: Int,
) {
    COMPACT(
        label = "Compacto",
        subtitle = "Más rápido · 8 a 10 nodos",
        targetNodesText = "8 a 10 nodos",
        maxNodes = 10,
        maxEdges = 16,
    ),
    DETAILED(
        label = "Completo",
        subtitle = "Más detalle · 12 a 16 nodos",
        targetNodesText = "12 a 16 nodos",
        maxNodes = 16,
        maxEdges = 26,
    ),
}

@Immutable
data class ConceptNode(
    val id: String,
    val label: String,
    val level: Int,
    val group: Int = 0,
)

@Immutable
data class ConceptEdge(
    val fromId: String,
    val toId: String,
    val label: String = "",
    val isCrossLink: Boolean = false,
)

@Immutable
data class ConceptMapData(
    val title: String,
    val sourceTitle: String,
    val sourceText: String,
    val nodes: List<ConceptNode>,
    val edges: List<ConceptEdge>,
    val mode: ConceptMapMode,
    val temperature: Double,
    val density: ConceptMapDensity,
    val rawOutput: String,
) {
    fun nodeById(id: String): ConceptNode? = nodes.firstOrNull { it.id == id }

    /**
     * OPTIMIZADO: construcción O(n) usando índice id→índice precomputado.
     */
    fun toPipeFormat(): String = buildString(nodes.size * 24 + 32) {
        append("TITULO: ").append(title).append('\n')
        val indexById = HashMap<String, Int>(nodes.size * 2)
        for (i in nodes.indices) indexById[nodes[i].id] = i + 1

        val parentEdgeByChild = HashMap<String, ConceptEdge>(edges.size * 2)
        for (e in edges) if (!e.isCrossLink) parentEdgeByChild[e.toId] = e

        for (idx in nodes.indices) {
            val node = nodes[idx]
            val idNum = idx + 1
            val edge = parentEdgeByChild[node.id]
            val parentNum = edge?.let { indexById[it.fromId] }
            val connector = edge?.label?.replace('|', ' ')?.trim().orEmpty().ifEmpty { "conector" }
            val cleanLabel = node.label.replace('|', ' ').replace('\n', ' ').trim()
            append(idNum).append(" | ")
            if (parentNum != null) append(parentNum) else append("null")
            append(" | ").append(connector).append(" | ").append(cleanLabel).append('\n')
        }
    }.trimEnd()

    fun toMermaid(): String {
        val sb = StringBuilder(nodes.size * 40 + edges.size * 40 + 16)
        sb.append("flowchart TD\n")
        for (node in nodes) {
            val safeLabel = sanitizeMermaidText(node.label)
            if (node.level == 0) {
                sb.append("    ").append(node.id).append("([\"").append(safeLabel).append("\"])\n")
            } else {
                sb.append("    ").append(node.id).append("[\"").append(safeLabel).append("\"]\n")
            }
        }
        for (edge in edges) {
            val arrow = if (edge.isCrossLink) "-.->" else "-->"
            val clean = sanitizeMermaidText(edge.label)
            sb.append("    ").append(edge.fromId).append(' ').append(arrow)
            if (clean.isNotBlank()) {
                sb.append("|\"").append(clean).append("\"| ")
            } else {
                sb.append(' ')
            }
            sb.append(edge.toId).append('\n')
        }
        return sb.toString().trimEnd()
    }

    /**
     * OPTIMIZADO: O(n) con mapa id→nodo en vez de nodeById() dentro del bucle.
     */
    fun toOutlineMarkdown(): String {
        val sb = StringBuilder(nodes.size * 40 + 64)
        sb.append("# ").append(title).append('\n')
        sb.append("_Modo: ").append(mode.label).append(" · Temp ")
            .append("%.2f".format(temperature)).append(" · ")
            .append(nodes.size).append(" conceptos_\n\n")

        val nodeById = HashMap<String, ConceptNode>(nodes.size * 2)
        for (n in nodes) nodeById[n.id] = n
        val outgoing = HashMap<String, MutableList<ConceptEdge>>(nodes.size * 2)
        for (e in edges) outgoing.getOrPut(e.fromId) { ArrayList(4) }.add(e)
        val crossLinks = ArrayList<ConceptEdge>(4)
        for (e in edges) if (e.isCrossLink) crossLinks.add(e)

        val root = nodes.firstOrNull { it.level == 0 } ?: nodes.firstOrNull()
        val visited = HashSet<String>(nodes.size * 2)

        fun writeBranch(node: ConceptNode, depth: Int, linkLabel: String) {
            if (depth > 0) {
                // indent manual sin "  ".repeat()
                val indentLen = depth.coerceAtMost(5) * 2
                for (k in 0 until indentLen) sb.append(' ')
                sb.append("- ")
                if (linkLabel.isNotBlank()) sb.append('*').append(linkLabel).append("* → ")
                sb.append("**").append(node.label).append("**\n")
            } else {
                sb.append("## ").append(node.label).append('\n')
            }
            if (!visited.add(node.id)) return
            val children = outgoing[node.id] ?: return
            for (edge in children) {
                if (edge.isCrossLink) continue
                val target = nodeById[edge.toId] ?: continue
                if (target.id !in visited) writeBranch(target, depth + 1, edge.label)
            }
        }
        if (root != null) writeBranch(root, 0, "")

        if (crossLinks.isNotEmpty()) {
            sb.append('\n').append("### Conexiones cruzadas\n")
            for (e in crossLinks) {
                val from = nodeById[e.fromId]?.label ?: continue
                val to = nodeById[e.toId]?.label ?: continue
                sb.append("- **").append(from).append("**")
                if (e.label.isNotBlank()) sb.append(" — *").append(e.label).append("* → ")
                else sb.append(" → ")
                sb.append("**").append(to).append("**\n")
            }
        }
        return sb.toString().trimEnd()
    }

    private fun sanitizeMermaidText(raw: String): String {
        // Un solo StringBuilder, sin replace encadenados (cada replace crea un String nuevo)
        val out = StringBuilder(raw.length)
        for (c in raw) {
            when (c) {
                '"' -> out.append('\'')
                '[' -> out.append('(')
                ']' -> out.append(')')
                '{' -> out.append('(')
                '}' -> out.append(')')
                '|' -> out.append('/')
                '\n' -> out.append(' ')
                else -> out.append(c)
            }
        }
        return out.toString().trim()
    }
}

@Immutable
data class SplitConceptMapReply(
    val leadingText: String,
    val trailingText: String,
    val map: ConceptMapData,
)

object ConceptMapParser {
    private val themeLineRegex = Regex("""^(?:T[ÍI]TULO|TEMA|CENTRAL|TOPIC)\s*[:=\-]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val pipeRowRegex = Regex("""^\s*(?:[-*•]\s*)?([A-Za-z0-9_]+)\s*\|\s*([^|]*?)\s*\|\s*([^|]*?)\s*\|\s*(.+?)\s*$""")
    private val bracketEdgeRegex = Regex("""^\s*[-*•\d.)]*\s*\[?([^\]\n—>]+?)\]?\s*--\s*([^->|]+?)\s*-->\s*\[?([^\]\n]+?)\]?\s*$""")
    private val mermaidPipeEdgeRegex = Regex("""^\s*[-*•\d.)]*\s*\[?([^\]\n|>-]+?)\]?\s*(?:-->|-.->|==>|->)\s*\|\s*"?([^"|]+?)"?\s*\|\s*\[?([^\]\n]+?)\]?\s*$""")
    private val plainArrowRegex = Regex("""^\s*[-*•\d.)]*\s*\[?([^\]\n->→]+?)\]?\s*(?:-->|->|→|⇒)\s*\[?([^\]\n]+?)\]?\s*$""")
    private val headingRegex = Regex("""^#{1,3}\s+(.+)$""")
    private val boldBranchRegex = Regex("""^(?:[-*•]\s*)?\*\*([^*]+)\*\*\s*(?::\s*(.*))?$""")
    private val bulletRegex = Regex("""^(\s*)[-*•]\s+(.+)$""")
    private val numberedRegex = Regex("""^\s*\d+[.)]\s+(.+)$""")
    private val nodeInlineRegex = Regex("""^([A-Za-z0-9_]+)\s*[\[(]+\s*"?([^"\])]+)"?\s*[\])]+$""")

    // Regex precompiladas para cleanLabel / cleanLink / normalizeKey (antes se creaban en cada llamada)
    private val rxBoldMarkers = Regex("""\*\*|__|`|~~""")
    private val rxLeadingJunk = Regex("""^[\s•\-*>#\d.)\[]+""")
    private val rxTrailingJunk = Regex("""[\]\s:;,]+$""")
    private val rxWhitespace = Regex("""\s+""")
    private val rxLinkJunk = Regex("""["'|*`]""")
    private val rxDiacritics = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val rxNonAlnum = Regex("""[^a-z0-9]+""")
    private val rxSentenceSplit = Regex("""[\n.;]+""")

    private val chatMapIntentRegex = Regex(
        """(?i)(mapa\s+conceptual|mapa\s+de\s+ideas|mapa\s+mental|esquema\s+conceptual|esquema\s+visual|diagrama\s+conceptual|diagrama\s+de\s+flujo|(?:haz|hazme|crea|créame|genera|dibuja|arma|elabora|construye)\s+(?:un|una|el)\s+(?:mapa|esquema|diagrama))""",
    )

    fun isConceptMapIntent(text: String): Boolean {
        val clean = text.trim()
        if (clean.length < 6) return false
        return chatMapIntentRegex.containsMatchIn(clean)
    }

    fun buildChatPrompt(userText: String): String = """
${userText.trim()}

Responde ÚNICAMENTE con un mapa conceptual en texto plano delimitado por barras (|) y SIN JSON ni bloques de código:
TITULO: Nombre del tema
1 | null | conector | Concepto central
2 | 1 | conector | Subtema A
3 | 1 | conector | Subtema B

Reglas:
- Entre 8 y 14 nodos en total.
- Máximo 4 palabras por concepto.
- Conector corto (1 a 3 palabras: incluye, causa, requiere, produce, divide en, permite).
- El nodo 1 siempre tiene padre null.
- No agregues explicaciones antes ni después.
    """.trimIndent()

    fun buildPrompt(
        sourceText: String,
        mode: ConceptMapMode,
        density: ConceptMapDensity,
    ): String {
        val text = sourceText.take(if (density == ConceptMapDensity.COMPACT) 3600 else 5200).trim()
        val modeRule = when (mode) {
            ConceptMapMode.STRICT ->
                "REGLA ESTRICTA: Usa SOLO conceptos y relaciones que estén explícitamente en el texto. No inventes."
            ConceptMapMode.BALANCED ->
                "REGLA EQUILIBRADA: Basa los conceptos en el texto y usa conectores breves que ordenen las relaciones."
            ConceptMapMode.CREATIVE ->
                "REGLA CREATIVA: Parte del texto y amplía con analogías, aplicaciones o ideas relacionadas."
        }
        return """
TEXTO:
$text

TAREA:
Genera un MAPA CONCEPTUAL en español con ${density.targetNodesText}.
$modeRule

FORMATO EXACTO (texto plano separado por |, sin JSON, sin bloques de código, sin explicaciones extra):
TITULO: Nombre del tema
1 | null | conector | Concepto central
2 | 1 | conector | Subtema A
3 | 1 | conector | Subtema B

Reglas:
- Columnas: ID | ID_PADRE | conector | Concepto.
- Nodo 1 siempre con ID_PADRE = null.
- Máximo 4 palabras por concepto y 1 a 3 palabras en conector.
- Puedes poner una sola relación principal por línea (o IDs de padre separados por coma para enlaces cruzados).
        """.trimIndent()
    }

    fun systemInstructionFor(mode: ConceptMapMode): String = when (mode) {
        ConceptMapMode.STRICT ->
            "Eres un extractor riguroso de mapas conceptuales. Respondes SOLO con TITULO: y líneas ID | ID_PADRE | conector | Concepto (máx 4 palabras). JAMÁS uses JSON ni inventes datos."
        ConceptMapMode.BALANCED ->
            "Eres un diseñador pedagógico de mapas conceptuales claros y concisos. Respondes SOLO con TITULO: y líneas ID | ID_PADRE | conector | Concepto (máx 4 palabras)."
        ConceptMapMode.CREATIVE ->
            "Eres un pensador lateral que crea mapas conceptuales enriquecidos. Respondes SOLO con TITULO: y líneas ID | ID_PADRE | conector | Concepto (máx 4 palabras)."
    }

    fun tryParseFromChatMessage(
        rawOutput: String,
        fallbackTitle: String = "Mapa conceptual",
    ): ConceptMapData? = splitChatReply(rawOutput, fallbackTitle)?.map

    /**
     * Cache acotado por número Y por tamaño total estimado para evitar retener cientos de KB.
     */
    private object SplitCache {
        private const val MAX_ENTRIES = 40
        private const val MAX_TOTAL_CHARS = 200_000
        private val map = object : LinkedHashMap<String, SplitConceptMapReply?>(48, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SplitConceptMapReply?>?): Boolean {
                if (size > MAX_ENTRIES) return true
                var total = 0
                for (k in keys) total += k.length
                return total > MAX_TOTAL_CHARS
            }
        }
        fun get(key: String): SplitConceptMapReply? {
            synchronized(map) {
                if (map.containsKey(key)) return map[key]
            }
            return null
        }
        fun put(key: String, value: SplitConceptMapReply?) {
            synchronized(map) { map[key] = value }
        }
    }

    fun splitChatReply(
        rawOutput: String,
        fallbackTitle: String = "Mapa conceptual",
    ): SplitConceptMapReply? {
        // Si el rawOutput es enorme (>200KB), evitar cachearlo: solo parsear
        if (rawOutput.length > MAX_RAW_CACHE_CHARS) {
            return parseChatReply(rawOutput, fallbackTitle)
        }
        val key = fallbackTitle + "\u0000" + rawOutput
        SplitCache.get(key)?.let { return it }
        val result = parseChatReply(rawOutput, fallbackTitle)
        SplitCache.put(key, result)
        return result
    }

    private const val MAX_RAW_CACHE_CHARS = 8_000

    private fun parseChatReply(
        rawOutput: String,
        fallbackTitle: String,
    ): SplitConceptMapReply? {
        if (rawOutput.isBlank()) return null
        val hasPipe = rawOutput.indexOf('|') >= 0
        val hasArrow = rawOutput.indexOf("-->") >= 0
        if (!hasPipe && !hasArrow) return null

        // replace encadenados → un solo string solo cuando es necesario
        val cleaned = rawOutput
            .replace("```mermaid", "")
            .replace("```text", "")
            .replace("```", "")
        val lines = cleaned.lines()

        var blockStart = -1
        var blockEnd = -1
        var pipeMatches = 0
        for (i in lines.indices) {
            val trimmed = lines[i].trim()
            val isHeader = themeLineRegex.matches(trimmed)
            val isRow = isValidPipeRow(trimmed)
            if (isRow) {
                if (blockStart == -1) {
                    blockStart = if (i > 0 && themeLineRegex.matches(lines[i - 1].trim())) i - 1 else i
                }
                blockEnd = i
                pipeMatches++
            } else if (isHeader && i + 1 < lines.size && isValidPipeRow(lines[i + 1].trim())) {
                if (blockStart == -1) blockStart = i
            } else if (blockStart != -1 && trimmed.isBlank()) {
                var nextNonBlank = -1
                for (k in (i + 1) until lines.size) {
                    if (lines[k].isNotBlank()) { nextNonBlank = k; break }
                }
                if (nextNonBlank == -1 || !isValidPipeRow(lines[nextNonBlank].trim())) break
            } else if (blockStart != -1 && pipeMatches >= 2) {
                break
            }
        }

        if (pipeMatches >= 2 && blockStart != -1 && blockEnd >= blockStart) {
            val blockLines = ArrayList<String>(blockEnd - blockStart + 1)
            for (i in blockStart..blockEnd) blockLines.add(lines[i])
            val map = parsePipeBlock(
                lines = blockLines,
                sourceTitle = fallbackTitle,
                sourceText = blockLines.joinToString("\n"),
                mode = ConceptMapMode.STRICT,
                temperature = ConceptMapMode.CHAT_DEFAULT_TEMPERATURE,
                density = ConceptMapDensity.DETAILED,
            )
            if (map != null && map.nodes.size >= 2) {
                val leading = if (blockStart > 0) {
                    val lb = StringBuilder()
                    for (i in 0 until blockStart) {
                        if (lb.isNotEmpty()) lb.append('\n')
                        lb.append(lines[i])
                    }
                    lb.toString().trim()
                } else ""
                val trailing = if (blockEnd + 1 < lines.size) {
                    val tb = StringBuilder()
                    for (i in blockEnd + 1 until lines.size) {
                        if (tb.isNotEmpty()) tb.append('\n')
                        tb.append(lines[i])
                    }
                    tb.toString().trim()
                } else ""
                return SplitConceptMapReply(leading, trailing, map)
            }
        }

        var arrowLines = 0
        for (l in lines) if (l.contains("-->")) arrowLines++
        if (arrowLines >= 2) {
            val parsed = parse(
                rawOutput = rawOutput,
                sourceTitle = fallbackTitle,
                sourceText = rawOutput,
                mode = ConceptMapMode.STRICT,
                temperature = ConceptMapMode.CHAT_DEFAULT_TEMPERATURE,
                density = ConceptMapDensity.DETAILED,
            )
            if (parsed.nodes.size >= 3 && parsed.edges.size >= 2) {
                return SplitConceptMapReply(leadingText = "", trailingText = "", map = parsed)
            }
        }
        return null
    }

    private fun isValidPipeRow(trimmed: String): Boolean {
        if (trimmed.startsWith("http", ignoreCase = true)) return false
        // Contar '|' rápido
        var pipes = 0
        for (c in trimmed) if (c == '|') { pipes++; if (pipes >= 3) break }
        if (pipes < 3) return false
        val m = pipeRowRegex.matchEntire(trimmed) ?: return false
        val id = m.groupValues[1].trim().lowercase()
        if (id == "id") return false
        var allPunct = true
        for (c in id) if (c != '-' && c != ':') { allPunct = false; break }
        if (allPunct) return false
        val label = cleanLabel(m.groupValues[4])
        if (label.isBlank()) return false
        var labelPunct = true
        for (c in label) if (c != '-' && c != ':') { labelPunct = false; break }
        return !labelPunct
    }

    private fun parsePipeBlock(
        lines: List<String>,
        sourceTitle: String,
        sourceText: String,
        mode: ConceptMapMode,
        temperature: Double,
        density: ConceptMapDensity,
    ): ConceptMapData? {
        var detectedTitle = ""
        data class RawPipeNode(val rawId: String, val rawParents: List<String>, val link: String, val label: String)

        val rows = ArrayList<RawPipeNode>(minOf(lines.size, 20))
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isBlank()) continue
            val hm = themeLineRegex.matchEntire(trimmed)
            if (hm != null) {
                val t = cleanLabel(hm.groupValues[1], maxWords = 6)
                if (t.isNotBlank() && detectedTitle.isBlank()) detectedTitle = t
                continue
            }
            if (!isValidPipeRow(trimmed)) continue
            val m = pipeRowRegex.matchEntire(trimmed) ?: continue
            val rawId = m.groupValues[1].trim()
            val parentToken = m.groupValues[2].trim()
            val link = cleanLink(m.groupValues[3])
            val label = cleanLabel(m.groupValues[4], maxWords = 4)
            if (label.isBlank()) continue
            val parents: List<String> = if (
                parentToken.isBlank() ||
                parentToken.equals("null", ignoreCase = true) ||
                parentToken.equals("ninguno", ignoreCase = true) ||
                parentToken.equals("root", ignoreCase = true) ||
                parentToken.equals("raiz", ignoreCase = true) ||
                parentToken.equals("raíz", ignoreCase = true) ||
                parentToken == "-" ||
                parentToken == "0"
            ) {
                emptyList()
            } else {
                val out = ArrayList<String>(2)
                var s = 0
                val pn = parentToken.length
                while (s <= pn) {
                    var e = s
                    while (e < pn && parentToken[e] != ',' && parentToken[e] != ';') e++
                    val sub = parentToken.substring(s, e).trim()
                    if (sub.isNotEmpty()) out.add(sub)
                    if (e >= pn) break
                    s = e + 1
                }
                out
            }
            rows.add(RawPipeNode(rawId, parents, link, label))
        }
        if (rows.size < 2) return null

        val maxNodes = density.maxNodes.coerceIn(8, 16)
        val cappedRows = if (rows.size <= maxNodes) rows else rows.subList(0, maxNodes)
        val idMap = HashMap<String, String>(cappedRows.size * 2)
        val labelById = LinkedHashMap<String, String>(cappedRows.size * 2)
        val rawEdges = ArrayList<Triple<String, String, String>>(density.maxEdges)

        var rootRaw = cappedRows[0]
        for (r in cappedRows) if (r.rawParents.isEmpty()) { rootRaw = r; break }
        var seq = 1
        fun register(raw: RawPipeNode): String {
            val existing = idMap[raw.rawId]
            if (existing != null) return existing
            val id = "n${seq++}"
            idMap[raw.rawId] = id
            labelById[id] = raw.label
            return id
        }
        val rootId = register(rootRaw)
        for (r in cappedRows) if (r.rawId != rootRaw.rawId) register(r)

        val seenEdges = HashSet<Long>(density.maxEdges * 2)
        for (row in cappedRows) {
            if (rawEdges.size >= density.maxEdges) break
            val targetId = idMap[row.rawId] ?: continue
            if (targetId == rootId) continue
            if (row.rawParents.isEmpty()) {
                // Pack pair into Long para evitar Pair allocation
                val key = (rootId.hashCode().toLong() shl 32) or (targetId.hashCode().toLong() and 0xFFFFFFFFL)
                if (seenEdges.add(key)) rawEdges.add(Triple(rootId, row.link, targetId))
            } else {
                for (pRaw in row.rawParents) {
                    val parentId = idMap[pRaw] ?: continue
                    if (parentId == targetId) continue
                    val key = (parentId.hashCode().toLong() shl 32) or (targetId.hashCode().toLong() and 0xFFFFFFFFL)
                    if (seenEdges.add(key)) rawEdges.add(Triple(parentId, row.link, targetId))
                }
            }
        }

        val finalTitle = detectedTitle.ifBlank {
            labelById[rootId] ?: cleanLabel(sourceTitle.ifBlank { "Mapa conceptual" })
        }
        return buildGraphFromEdges(
            rootId = rootId,
            labelById = labelById,
            rawEdges = rawEdges,
            title = finalTitle,
            sourceTitle = sourceTitle,
            sourceText = sourceText,
            mode = mode,
            temperature = temperature,
            density = density,
            rawOutput = lines.joinToString("\n"),
        )
    }

    fun parse(
        rawOutput: String,
        sourceTitle: String,
        sourceText: String,
        mode: ConceptMapMode,
        temperature: Double,
        density: ConceptMapDensity,
    ): ConceptMapData {
        val cleanedRaw = rawOutput
            .replace("```mermaid", "")
            .replace("```text", "")
            .replace("```", "")
        val cleanedLines = ArrayList<String>(cleanedRaw.length / 32 + 8)
        for (line in cleanedRaw.lineSequence()) {
            val t = line.trimEnd()
            if (t.isNotBlank()) cleanedLines.add(t)
        }

        parsePipeBlock(
            lines = cleanedLines,
            sourceTitle = sourceTitle,
            sourceText = sourceText,
            mode = mode,
            temperature = temperature,
            density = density,
        )?.let { return it }

        var detectedTitle = ""
        val aliasMap = HashMap<String, String>(8)
        val rawEdges = ArrayList<Triple<String, String, String>>(density.maxEdges + 4)

        for (line in cleanedLines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("flowchart", ignoreCase = true) || trimmed.startsWith("graph ", ignoreCase = true)) continue
            val hm = themeLineRegex.matchEntire(trimmed)
            if (hm != null) {
                val t = cleanLabel(hm.groupValues[1], maxWords = 6)
                if (t.isNotBlank() && detectedTitle.isBlank()) detectedTitle = t
                continue
            }
            val nm = nodeInlineRegex.matchEntire(trimmed)
            if (nm != null) aliasMap[nm.groupValues[1]] = cleanLabel(nm.groupValues[2], maxWords = 4)
        }

        for (line in cleanedLines) {
            val trimmed = line.trim()
            if (themeLineRegex.matches(trimmed)) continue
            if (trimmed.startsWith("flowchart", ignoreCase = true) || trimmed.startsWith("graph ", ignoreCase = true)) continue

            val pipe = mermaidPipeEdgeRegex.matchEntire(trimmed)
            if (pipe != null) {
                val from = resolveAlias(pipe.groupValues[1], aliasMap)
                val link = cleanLink(pipe.groupValues[2])
                val to = resolveAlias(pipe.groupValues[3], aliasMap)
                if (from.isNotBlank() && to.isNotBlank() && !sameKey(from, to)) {
                    rawEdges.add(Triple(from, link, to)); continue
                }
            }
            val bracket = bracketEdgeRegex.matchEntire(trimmed)
            if (bracket != null) {
                val from = resolveAlias(bracket.groupValues[1], aliasMap)
                val link = cleanLink(bracket.groupValues[2])
                val to = resolveAlias(bracket.groupValues[3], aliasMap)
                if (from.isNotBlank() && to.isNotBlank() && !sameKey(from, to)) {
                    rawEdges.add(Triple(from, link, to)); continue
                }
            }
            val arrow = plainArrowRegex.matchEntire(trimmed)
            if (arrow != null) {
                val from = resolveAlias(arrow.groupValues[1], aliasMap)
                val to = resolveAlias(arrow.groupValues[2], aliasMap)
                if (from.isNotBlank() && to.isNotBlank() && !sameKey(from, to)) {
                    rawEdges.add(Triple(from, "", to))
                }
            }
        }

        if (rawEdges.isEmpty()) {
            var currentRoot = detectedTitle.ifBlank { cleanLabel(sourceTitle.ifBlank { "Tema central" }, maxWords = 5) }
            var currentBranch: String? = null
            var lastLevel1: String? = null
            for (line in cleanedLines) {
                val trimmed = line.trim()
                val h = headingRegex.matchEntire(trimmed)
                if (h != null) {
                    val text = cleanLabel(h.groupValues[1], maxWords = 4)
                    if (text.isBlank()) continue
                    if (trimmed.startsWith("# ") && detectedTitle.isBlank()) {
                        detectedTitle = text; currentRoot = text; currentBranch = null
                    } else {
                        currentBranch = text; lastLevel1 = text
                        if (!sameKey(currentRoot, text)) rawEdges.add(Triple(currentRoot, "abarca", text))
                    }
                    continue
                }
                val bold = boldBranchRegex.matchEntire(trimmed)
                if (bold != null) {
                    val branch = cleanLabel(bold.groupValues[1], maxWords = 4)
                    if (branch.isNotBlank()) {
                        currentBranch = branch; lastLevel1 = branch
                        if (!sameKey(currentRoot, branch)) rawEdges.add(Triple(currentRoot, "incluye", branch))
                        val tail = cleanLabel(bold.groupValues[2], maxWords = 4)
                        if (tail.isNotBlank()) rawEdges.add(Triple(branch, "es", tail))
                    }
                    continue
                }
                val bullet = bulletRegex.matchEntire(line)
                if (bullet != null) {
                    val indentLen = bullet.groupValues[1].length
                    val item = cleanLabel(bullet.groupValues[2], maxWords = 4)
                    if (item.isBlank()) continue
                    val parent = currentBranch ?: currentRoot
                    if (!sameKey(parent, item)) rawEdges.add(Triple(parent, "", item))
                    if (indentLen < 2 && currentBranch == null) lastLevel1 = item
                    continue
                }
                val num = numberedRegex.matchEntire(trimmed)
                if (num != null) {
                    val item = cleanLabel(num.groupValues[1], maxWords = 4)
                    if (item.isNotBlank()) {
                        val parent = lastLevel1 ?: currentRoot
                        if (!sameKey(parent, item)) rawEdges.add(Triple(parent, "", item))
                    }
                }
            }
            if (detectedTitle.isBlank()) detectedTitle = currentRoot
        }

        if (rawEdges.isEmpty()) {
            val fallbackTitle = detectedTitle.ifBlank { cleanLabel(sourceTitle.ifBlank { "Concepto principal" }, maxWords = 4) }
            detectedTitle = fallbackTitle
            val seenKeys = HashSet<String>(8)
            var count = 0
            for (frag in cleanedRaw.split(rxSentenceSplit)) {
                if (count >= 8) break
                val c = cleanLabel(frag, maxWords = 4)
                if (c.isBlank()) continue
                if (sameKey(c, fallbackTitle)) continue
                if (seenKeys.add(normalizeKey(c))) {
                    rawEdges.add(Triple(fallbackTitle, "relaciona", c))
                    count++
                }
            }
        }

        val labelByKey = LinkedHashMap<String, String>(density.maxNodes)
        val idByKey = HashMap<String, String>(density.maxNodes * 2)
        val keptEdges = ArrayList<Triple<String, String, String>>(density.maxEdges)
        val maxNodes = density.maxNodes.coerceIn(8, 16)

        fun ensureNode(label: String): String? {
            val cleaned = cleanLabel(label, maxWords = 4)
            if (cleaned.isBlank()) return null
            val key = normalizeKey(cleaned)
            idByKey[key]?.let { return it }
            if (idByKey.size >= maxNodes) return null
            val id = "n${idByKey.size + 1}"
            idByKey[key] = id
            labelByKey[key] = cleaned
            return id
        }

        val rootCandidate: String = if (detectedTitle.isNotBlank()) detectedTitle else {
            val outCounts = HashMap<String, Int>(8)
            for ((from, _, _) in rawEdges) {
                val k = normalizeKey(from)
                outCounts[k] = (outCounts[k] ?: 0) + 1
            }
            var bestKey: String? = null
            var bestCount = -1
            for ((k, v) in outCounts) if (v > bestCount) { bestCount = v; bestKey = k }
            var bestFrom: String? = null
            for ((from, _, _) in rawEdges) if (normalizeKey(from) == bestKey) { bestFrom = from; break }
            bestFrom ?: sourceTitle.ifBlank { "Mapa conceptual" }
        }
        val rootId = ensureNode(rootCandidate) ?: "n1"
        val finalTitle = labelByKey.values.firstOrNull() ?: cleanLabel(rootCandidate, maxWords = 5)

        val seenEdges = HashSet<Long>(density.maxEdges * 2)
        for ((fromLabel, link, toLabel) in rawEdges) {
            if (keptEdges.size >= density.maxEdges) break
            val fromId = ensureNode(fromLabel) ?: continue
            val toId = ensureNode(toLabel) ?: continue
            if (fromId == toId) continue
            val key = (fromId.hashCode().toLong() shl 32) or (toId.hashCode().toLong() and 0xFFFFFFFFL)
            if (!seenEdges.add(key)) continue
            keptEdges.add(Triple(fromId, link, toId))
        }

        val labelById = LinkedHashMap<String, String>(idByKey.size * 2)
        for ((k, id) in idByKey) labelById[id] = labelByKey[k] ?: id

        return buildGraphFromEdges(
            rootId = rootId,
            labelById = labelById,
            rawEdges = keptEdges,
            title = finalTitle,
            sourceTitle = sourceTitle,
            sourceText = sourceText,
            mode = mode,
            temperature = temperature,
            density = density,
            rawOutput = rawOutput,
        )
    }

    private fun buildGraphFromEdges(
        rootId: String,
        labelById: LinkedHashMap<String, String>,
        rawEdges: List<Triple<String, String, String>>,
        title: String,
        sourceTitle: String,
        sourceText: String,
        mode: ConceptMapMode,
        temperature: Double,
        density: ConceptMapDensity,
        rawOutput: String,
    ): ConceptMapData {
        val adj = HashMap<String, MutableList<String>>(labelById.size * 2)
        for ((f, _, t) in rawEdges) adj.getOrPut(f) { ArrayList(4) }.add(t)
        val levelById = HashMap<String, Int>(labelById.size * 2)
        val groupById = HashMap<String, Int>(labelById.size * 2)
        val parentById = HashMap<String, String>(labelById.size * 2)
        levelById[rootId] = 0
        groupById[rootId] = -1
        val queue = ArrayDeque<String>()
        queue.add(rootId)
        var nextGroup = 0

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val curLevel = levelById[current] ?: 0
            val nexts = adj[current] ?: continue
            for (next in nexts) {
                if (next !in levelById) {
                    levelById[next] = curLevel + 1
                    parentById[next] = current
                    groupById[next] = if (curLevel == 0) nextGroup++ else (groupById[current] ?: 0)
                    queue.add(next)
                }
            }
        }

        // Construir lista combinada sin concatenar arrays
        val combinedEdges = ArrayList<ConceptEdge>(rawEdges.size + labelById.size)
        for ((fromId, link, toId) in rawEdges) {
            combinedEdges.add(
                ConceptEdge(
                    fromId = fromId,
                    toId = toId,
                    label = link,
                    isCrossLink = parentById[toId] != fromId,
                ),
            )
        }
        var extras = 0
        for (id in labelById.keys) {
            if (id !in levelById) {
                levelById[id] = 1
                parentById[id] = rootId
                groupById[id] = nextGroup++
                combinedEdges.add(
                    ConceptEdge(fromId = rootId, toId = id, label = "", isCrossLink = false),
                )
                extras++
            }
        }

        val nodes = ArrayList<ConceptNode>(labelById.size)
        for ((id, label) in labelById) {
            nodes.add(
                ConceptNode(
                    id = id,
                    label = label,
                    level = (levelById[id] ?: 1).coerceAtMost(4),
                    group = abs(groupById[id] ?: 0),
                ),
            )
        }

        return ConceptMapData(
            title = title,
            sourceTitle = sourceTitle,
            sourceText = sourceText,
            nodes = nodes,
            edges = combinedEdges,
            mode = mode,
            temperature = temperature,
            density = density,
            rawOutput = rawOutput,
        )
    }

    private fun resolveAlias(raw: String, aliases: Map<String, String>): String {
        val stripped = raw.trim().removeSurrounding("\"").removeSurrounding("[", "]").trim()
        aliases[stripped]?.let { return it }
        val inline = nodeInlineRegex.matchEntire(stripped)
        if (inline != null) return cleanLabel(inline.groupValues[2], maxWords = 4)
        return cleanLabel(stripped, maxWords = 4)
    }

    private fun cleanLabel(raw: String, maxWords: Int = 4): String {
        var s = raw.replace(rxBoldMarkers, "")
        s = s.replace(rxLeadingJunk, "")
        s = s.replace(rxTrailingJunk, "")
        s = s.replace(rxWhitespace, " ").trim()

        // Contar palabras y construir limitado a maxWords sin crear listas
        var wordCount = 0
        var cutIndex = -1
        val n = s.length
        var i = 0
        while (i < n) {
            while (i < n && s[i] == ' ') i++
            if (i >= n) break
            wordCount++
            if (wordCount > maxWords) { cutIndex = i - 1; break }
            while (i < n && s[i] != ' ') i++
        }
        val trimmed = if (cutIndex > 0) s.substring(0, cutIndex) else s
        return if (trimmed.length > 44) trimmed.substring(0, 44) else trimmed
    }

    private fun cleanLink(raw: String): String {
        var s = raw.replace(rxLinkJunk, "")
        s = s.replace(rxWhitespace, " ").trim()
        return if (s.length > 24) s.substring(0, 24) else s
    }

    private fun normalizeKey(raw: String): String {
        val nfd = Normalizer.normalize(raw.lowercase().trim(), Normalizer.Form.NFD)
        val noDia = nfd.replace(rxDiacritics, "")
        val noPunct = noDia.replace(rxNonAlnum, " ")
        return noPunct.trim()
    }

    private fun sameKey(a: String, b: String): Boolean = normalizeKey(a) == normalizeKey(b)
}