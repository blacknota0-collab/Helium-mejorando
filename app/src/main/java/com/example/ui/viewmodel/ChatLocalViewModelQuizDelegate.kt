package com.example.ui.viewmodel

import com.example.data.model.QuizQuestion
import kotlinx.coroutines.flow.update

/**
 * Isolated delegate for Quiz, Rush Hour, Flashcards, and Trainer workflows
 * extracted from [ChatLocalViewModel] to keep files modular and readable.
 */
internal fun ChatLocalViewModel.startMistakesReviewImpl() {
    val mistakes = repo.loadMistakes().shuffled()
    if (mistakes.isEmpty()) {
        emitToast("No tienes errores pendientes por repasar")
        return
    }
    startQuiz(mistakes, saveable = false, isRushHour = false)
}

internal fun ChatLocalViewModel.generateQuizFromTextImpl(text: String, count: Int) {
    val material = text.windowed(800, 800, true).shuffled().take(count.coerceIn(4, 8)).joinToString("\n\n")
    if (material.isBlank()) {
        emitToast("No hay texto suficiente para crear el cuestionario")
        return
    }
    executePrompt(
        title = "Creando cuestionario",
        prompt = "$material\n\nCrea $count preguntas de opción múltiple en español solo con ese texto. " +
            "Usa exactamente este formato, sin nada más:\nP: pregunta\nA) opción\nB) opción\nC) opción\nR: letra correcta\nE: frase copiada del texto que lo demuestra",
        progressLabel = { partial -> "Creando preguntas: ${Regex("R:").findAll(partial).count()} de $count" },
    ) { r ->
        val seen = repo.loadSavedQuizzes().flatMap { q -> q.questions.map { it.text.lowercase() } }.toSet()
        val questions = parseQuizQuestionsInternal(r, material).filter { it.text.lowercase() !in seen }.take(count)
        if (questions.isEmpty()) {
            _uiState.update { it.copy(toolOverlay = null) }
            emitToast("No salieron preguntas nuevas. Inténtalo de nuevo.")
        } else {
            startQuiz(questions, saveable = true, isRushHour = false)
        }
    }
}

internal fun ChatLocalViewModel.generateRushHourImpl(docName: String, text: String) {
    val material = text.windowed(600, 600, true).shuffled().take(3).joinToString("\n\n")
    executePrompt(
        title = "Preparando Hora pico",
        prompt = "$material\n\nCrea 4 situaciones urgentes de una línea basadas solo en ese texto. Acciones muy cortas. " +
            "Formato exacto, sin nada más:\nP: situación\nA) acción\nB) acción\nC) acción\nR: letra correcta",
        progressLabel = { partial -> "Creando situaciones: ${Regex("R:").findAll(partial).count()} de 4" },
    ) { r ->
        val questions = parseQuizQuestionsInternal(r, material)
        if (questions.isEmpty()) {
            _uiState.update { it.copy(toolOverlay = null) }
            emitToast("No se pudieron crear situaciones, inténtalo de nuevo")
        } else {
            repo.saveRushHourQuestions(docName, questions)
            startQuiz(questions, saveable = false, isRushHour = true)
        }
    }
}

internal fun parseQuizQuestionsInternal(raw: String, material: String): List<QuizQuestion> {
    val regex = Regex("P:\\s*(.+)\\s+A\\)\\s*(.+)\\s+B\\)\\s*(.+)\\s+C\\)\\s*(.+)\\s+R:\\s*([ABC])[^\\n]*(?:\\n\\s*E:\\s*(.+))?")
    fun flat(x: String) = x.lowercase().replace(Regex("\\s+"), " ")
    val flatMaterial = flat(material)
    return regex.findAll(raw.replace("*", "")).map { m ->
        val evidence = m.groupValues[6].trim().trim('"', '«', '»', '“', '”', '.', ' ')
        QuizQuestion(
            text = m.groupValues[1].trim(),
            options = m.groupValues.subList(2, 5).map { it.trim() },
            correctIndex = "ABC".indexOf(m.groupValues[5]),
            evidence = if (evidence.length > 15 && flatMaterial.contains(flat(evidence))) evidence else "",
        )
    }.toList()
}

internal fun ChatLocalViewModel.startQuizAtImpl(
    questions: List<QuizQuestion>,
    index: Int,
    score: Int,
    saveable: Boolean,
    isRushHour: Boolean,
) {
    if (index >= questions.size) {
        repo.deleteSession(if (isRushHour) "horapico" else "cuestionario")
        _uiState.update {
            it.copy(
                toolOverlay = ToolOverlay.QuizResult(
                    score = score,
                    total = questions.size,
                    saveable = saveable,
                    questions = questions,
                    elapsedSec = if (isRushHour) rushHourAccumulatedMs / 1000 else null,
                ),
            )
        }
        refreshMetrics()
        return
    }
    repo.saveQuizSession(questions, index, score, saveable, isRushHour, rushHourAccumulatedMs)
    lastQuizStartMs = System.currentTimeMillis()
    _uiState.update {
        it.copy(
            toolOverlay = ToolOverlay.QuizRun(
                questions = questions,
                index = index,
                score = score,
                saveable = saveable,
                isRushHour = isRushHour,
                optionOrder = questions[index].options.indices.shuffled(),
                elapsedMs = rushHourAccumulatedMs,
            ),
        )
    }
}

internal fun ChatLocalViewModel.answerQuizQuestionImpl(selectedOptionIndex: Int) {
    val run = _uiState.value.toolOverlay as? ToolOverlay.QuizRun ?: return
    if (run.isRushHour) {
        rushHourAccumulatedMs += if (selectedOptionIndex < 0) 20_000L
        else (System.currentTimeMillis() - lastQuizStartMs).coerceIn(0L, 20_000L)
    }
    val q = run.questions[run.index]
    val isCorrect = selectedOptionIndex == q.correctIndex
    repo.recordQuizAnswer(q, isCorrect)
    _uiState.update {
        it.copy(toolOverlay = run.copy(reviewSelectedOption = selectedOptionIndex, elapsedMs = rushHourAccumulatedMs))
    }
}

internal fun ChatLocalViewModel.nextQuizQuestionImpl() {
    val run = _uiState.value.toolOverlay as? ToolOverlay.QuizRun ?: return
    val q = run.questions[run.index]
    val gotPoint = if (run.reviewSelectedOption == q.correctIndex) 1 else 0
    startQuizAtImpl(run.questions, run.index + 1, run.score + gotPoint, run.saveable, run.isRushHour)
}

internal fun ChatLocalViewModel.explainCurrentQuizQuestionImpl() {
    val run = _uiState.value.toolOverlay as? ToolOverlay.QuizRun ?: return
    val q = run.questions[run.index]
    val fragment = docProcessor.findBestFragment(
        "${q.text} ${q.options.joinToString(" ")}",
        _uiState.value.documents,
    )
    executePrompt(
        title = "Analizando respuesta",
        prompt = "TEXTO:\n$fragment\n\nPregunta: ${q.text}\nOpciones: ${q.options.joinToString(" / ")}\n" +
            "Respuesta marcada como correcta: ${q.options.getOrElse(q.correctIndex) { "" }}\n\n" +
            "Explica en máximo 70 palabras por qué, solo según el texto.",
    ) { explanation ->
        _uiState.update { it.copy(toolOverlay = run.copy(whyExplanation = explanation)) }
    }
}

internal fun ChatLocalViewModel.correctQuizQuestionImpl(updated: QuizQuestion) {
    val run = _uiState.value.toolOverlay as? ToolOverlay.QuizRun ?: return
    val old = run.questions[run.index]
    repo.replaceQuestionGlobally(old.text, updated)
    repo.recordQuizAnswer(updated, run.reviewSelectedOption == updated.correctIndex)
    val mutable = run.questions.toMutableList()
    mutable[run.index] = updated
    _uiState.update { it.copy(toolOverlay = run.copy(questions = mutable)) }
}

internal fun ChatLocalViewModel.deleteQuizQuestionImpl() {
    val run = _uiState.value.toolOverlay as? ToolOverlay.QuizRun ?: return
    val old = run.questions[run.index]
    repo.replaceQuestionGlobally(old.text, null)
    val remaining = run.questions.filterIndexed { i, _ -> i != run.index }
    startQuizAtImpl(remaining, run.index, run.score, run.saveable, run.isRushHour)
}

internal fun ChatLocalViewModel.startFlashcardsImpl() {
    val pool = repo.loadSavedQuizzes().flatMap { it.questions }.shuffled()
    if (pool.isEmpty()) {
        emitToast("Guarda un cuestionario primero para crear tarjetas")
        return
    }
    _uiState.update { it.copy(toolOverlay = ToolOverlay.FlashcardsRun(pool, false)) }
}

internal fun ChatLocalViewModel.answerFlashcardImpl(knewIt: Boolean) {
    val cur = _uiState.value.toolOverlay as? ToolOverlay.FlashcardsRun ?: return
    if (cur.queue.isEmpty()) return
    val head = cur.queue.first()
    val nextQueue = if (knewIt) cur.queue.drop(1) else cur.queue.drop(1) + head
    if (nextQueue.isEmpty()) {
        _uiState.update { it.copy(toolOverlay = null) }
        emitToast("¡Repaso de tarjetas completado! 🎉")
    } else {
        _uiState.update { it.copy(toolOverlay = ToolOverlay.FlashcardsRun(nextQueue, false)) }
    }
}

internal fun ChatLocalViewModel.startTrainerImpl(
    material: String,
    completed: List<String> = emptyList(),
    discarded: String = "",
) {
    val prompt = buildString {
        appendLine(material)
        appendLine()
        append("Inventa UNA sola situación práctica y breve basada en ese texto y termina preguntando qué haría yo. No des la respuesta.")
        if (completed.isNotEmpty()) append("\nQue sea distinta de estas:\n${completed.joinToString("\n")}")
        if (discarded.isNotEmpty()) append("\nTampoco uses esta: $discarded")
    }
    executePrompt("Preparando escenario", prompt) { scenario ->
        repo.saveTrainerSession(material, completed, scenario)
        _uiState.update {
            it.copy(toolOverlay = ToolOverlay.TrainerRun(material, completed, scenario))
        }
    }
}

internal fun ChatLocalViewModel.submitTrainerAnswerImpl(answer: String, correction: String = "") {
    val run = _uiState.value.toolOverlay as? ToolOverlay.TrainerRun ?: return
    val prompt = "${run.material}\n\nSituación: ${run.scenario}\nMi respuesta: $answer\n" +
        (if (correction.isBlank()) "" else "Corrección a tener en cuenta: $correction\n") +
        "\nComo entrenador, di en máximo 90 palabras si es correcta según el texto, por qué y qué faltó."
    executePrompt("Evaluando respuesta", prompt) { feedback ->
        _uiState.update {
            it.copy(toolOverlay = run.copy(lastAnswer = answer, feedback = feedback))
        }
    }
}

internal fun ChatLocalViewModel.nextTrainerScenarioImpl() {
    val run = _uiState.value.toolOverlay as? ToolOverlay.TrainerRun ?: return
    if (run.completed.size >= 3) {
        repo.deleteSession("entrenador")
        _uiState.update { it.copy(toolOverlay = null) }
        emitToast("¡Sesión de entrenamiento completada!")
    } else {
        startTrainerImpl(run.material, run.completed + run.scenario)
    }
}
