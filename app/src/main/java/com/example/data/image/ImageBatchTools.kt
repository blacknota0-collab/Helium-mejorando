package com.example.data.image

import kotlin.random.Random

enum class MatrixAxisType(val label: String) {
    NONE("Ninguno"),
    CFG("CFG"),
    STEPS("Pasos"),
    MODEL("Modelo"),
    WILDCARD("Variación {a|b}"),
}

object ImageBatchTools {

    // Precompiladas a nivel de objeto (evita recompilar en cada llamada)
    private val WILDCARD_REGEX = Regex("\\{([^{}|]+(?:\\|[^{}|]*)+)\\}")
    private val MULTI_SPACE_REGEX = Regex("\\s{2,}")

    val WILDCARD_TEMPLATES = listOf(
        "Luz" to "{golden hour|neon night|soft studio light|dramatic backlight}",
        "Plano" to "{close-up portrait|medium shot|full body shot|wide angle}",
        "Fondo" to "{sunny beach|modern city|cozy cafe|enchanted forest}",
        "Estilo" to "{photorealistic|cinematic film|anime illustration|oil painting}",
    )

    fun hasWildcards(prompt: String): Boolean = WILDCARD_REGEX.containsMatchIn(prompt)

    fun countCombinations(prompt: String): Int {
        var total = 1L
        var matched = false
        for (m in WILDCARD_REGEX.findAll(prompt)) {
            val opts = m.groupValues[1].split('|').map { it.trim() }.filter { it.isNotEmpty() }
            if (opts.size >= 2) {
                matched = true
                total = (total * opts.size).coerceAtMost(9999L)
            }
        }
        return if (matched) total.toInt() else 1
    }

    fun expandWildcards(
        prompt: String,
        index: Int? = null,
        rng: Random = Random.Default,
    ): String {
        if (!hasWildcards(prompt)) return prompt
        var rem = index ?: 0
        var result = prompt
        repeat(4) {
            var replaced = false
            result = WILDCARD_REGEX.replace(result) { match ->
                val options = match.groupValues[1]
                    .split('|')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (options.isEmpty()) return@replace match.value
                replaced = true
                if (index != null) {
                    val pick = options[Math.floorMod(rem, options.size)]
                    rem /= options.size
                    pick
                } else {
                    options[rng.nextInt(options.size)]
                }
            }
            if (!replaced) return@repeat
        }
        return result.replace(MULTI_SPACE_REGEX, " ").trim()
    }

    fun buildBatchJobs(
        model: LocalImageModel,
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        steps: Int,
        cfg: Float,
        baseSeed: Long?,
        count: Int,
        rng: Random = Random.Default,
    ): List<QueuedImageJob> {
        val safeCount = count.coerceIn(1, 8)
        val hasWc = hasWildcards(prompt)
        val batchStamp = System.currentTimeMillis()
        return (0 until safeCount).map { i ->
            val jobSeed = when {
                baseSeed != null && baseSeed >= 0L -> if (hasWc && safeCount > 1) baseSeed else baseSeed + i
                else -> rng.nextLong(1, Int.MAX_VALUE.toLong())
            }
            val resolvedPrompt = expandWildcards(prompt, index = if (hasWc) i else null, rng = rng)
            QueuedImageJob(
                id = "job_${batchStamp}_$i",
                modelId = model.id,
                modelName = model.name,
                prompt = resolvedPrompt,
                negativePrompt = negativePrompt,
                width = width,
                height = height,
                steps = steps,
                cfg = cfg,
                seed = jobSeed,
                label = if (safeCount > 1) "Lote ${i + 1}/$safeCount · s$jobSeed" else "",
            )
        }
    }

    data class MatrixValue(val label: String, val cfg: Float? = null, val steps: Int? = null, val model: LocalImageModel? = null, val variantIndex: Int? = null)

    fun parseFloatList(raw: String, fallback: Float): List<Float> =
        raw.split(',', ';', ' ')
            .mapNotNull { it.trim().toFloatOrNull() }
            .map { it.coerceIn(1f, 15f) }
            .distinct()
            .take(4)
            .ifEmpty { listOf(fallback) }

    fun parseIntList(raw: String, fallback: Int): List<Int> =
        raw.split(',', ';', ' ')
            .mapNotNull { it.trim().toIntOrNull() }
            .map { it.coerceIn(4, 40) }
            .distinct()
            .take(4)
            .ifEmpty { listOf(fallback) }

    fun buildXYMatrixJobs(
        xAxis: MatrixAxisType,
        yAxis: MatrixAxisType,
        cfgValues: List<Float>,
        stepValues: List<Int>,
        selectedModels: List<LocalImageModel>,
        defaultModel: LocalImageModel,
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        defaultSteps: Int,
        defaultCfg: Float,
        lockedSeed: Long,
    ): List<QueuedImageJob> {
        fun resolveAxis(axis: MatrixAxisType): List<MatrixValue> = when (axis) {
            MatrixAxisType.NONE -> listOf(MatrixValue(""))
            MatrixAxisType.CFG -> cfgValues.ifEmpty { listOf(defaultCfg) }.map { MatrixValue("CFG ${"%.1f".format(it)}", cfg = it) }
            MatrixAxisType.STEPS -> stepValues.ifEmpty { listOf(defaultSteps) }.map { MatrixValue("$it p", steps = it) }
            MatrixAxisType.MODEL -> selectedModels.ifEmpty { listOf(defaultModel) }.take(3).map { MatrixValue(it.name.take(12), model = it) }
            MatrixAxisType.WILDCARD -> {
                val count = countCombinations(prompt).coerceIn(2, 4)
                (0 until count).map { idx -> MatrixValue("Var #${idx + 1}", variantIndex = idx) }
            }
        }

        val xs = resolveAxis(xAxis)
        val ys = resolveAxis(yAxis)
        val groupId = "matrix_${System.currentTimeMillis()}"
        val title = buildString {
            append("Matriz ")
            if (xAxis != MatrixAxisType.NONE) append(xAxis.label)
            if (xAxis != MatrixAxisType.NONE && yAxis != MatrixAxisType.NONE) append(" × ")
            if (yAxis != MatrixAxisType.NONE) append(yAxis.label)
            append(" · s$lockedSeed")
        }

        val jobs = mutableListOf<QueuedImageJob>()
        ys.forEachIndexed { r, yVal ->
            xs.forEachIndexed { c, xVal ->
                val model = xVal.model ?: yVal.model ?: defaultModel
                val cfg = xVal.cfg ?: yVal.cfg ?: defaultCfg
                val steps = xVal.steps ?: yVal.steps ?: defaultSteps
                val varIdx = xVal.variantIndex ?: yVal.variantIndex
                val resolvedPrompt = if (varIdx != null) expandWildcards(prompt, index = varIdx) else expandWildcards(prompt, index = 0)
                val label = listOf(xVal.label, yVal.label).filter { it.isNotBlank() }.joinToString(" · ")
                    .ifBlank { model.name.take(14) }
                jobs += QueuedImageJob(
                    id = "${groupId}_${r}_$c",
                    modelId = model.id,
                    modelName = model.name,
                    prompt = resolvedPrompt,
                    negativePrompt = negativePrompt,
                    width = width,
                    height = height,
                    steps = steps,
                    cfg = cfg,
                    seed = lockedSeed,
                    label = label,
                    matrixGroupId = groupId,
                    matrixColumns = xs.size.coerceAtLeast(1),
                    matrixTitle = title,
                )
            }
        }
        return jobs.take(12)
    }
}