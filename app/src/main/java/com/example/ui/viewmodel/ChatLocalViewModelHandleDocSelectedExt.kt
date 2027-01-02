@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import com.example.data.model.DocumentInfo
import com.example.data.model.QuizQuestion
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.update

fun ChatLocalViewModel.handleDocSelected(doc: DocumentInfo, purpose: DocPurpose) {

    val text = runCatching { doc.file.readText() }.getOrDefault("")

    when (purpose) {

        DocPurpose.TRAINER -> startTrainer(text.take(3500))

        DocPurpose.RUSH_HOUR -> {

            val cached = repo.loadRushHourQuestions(doc.name)

            if (cached.isNotEmpty()) {

                startQuiz(cached, saveable = false, isRushHour = true)

            } else {

                generateRushHour(doc.name, text)

            }

        }

        DocPurpose.SUMMARY -> executePrompt(

            title = "Resumiendo…",

            prompt = "${text.take(6000)}\n\nResume los puntos clave de este texto en español con formato claro.",

        ) { r ->

            _uiState.update { it.copy(toolOverlay = ToolOverlay.TextViewer("Resumen: ${doc.name}", r)) }

        }

        DocPurpose.COMPARE_FIRST -> {

            _uiState.update {

                it.copy(

                    pendingCompareDocA = doc,

                    toolOverlay = ToolOverlay.DocPicker("Segundo documento", DocPurpose.COMPARE_SECOND),

                )

            }

        }

        DocPurpose.COMPARE_SECOND -> {

            val docA = _uiState.value.pendingCompareDocA ?: return

            val textA = runCatching { docA.file.readText() }.getOrDefault("")

            _uiState.update { it.copy(pendingCompareDocA = null) }

            executePrompt(

                title = "Comparando documentos",

                prompt = "DOCUMENTO A:\n${textA.take(3500)}\n\nDOCUMENTO B:\n${text.take(3500)}\n\n" +

                    "Lista en español las diferencias y similitudes clave entre A y B. No inventes.",

            ) { r ->

                _uiState.update { it.copy(toolOverlay = ToolOverlay.TextViewer("${docA.name} vs ${doc.name}", r)) }

            }

        }

        DocPurpose.PROCEDURE -> executePrompt(

            title = "Creando ficha",

            prompt = "${text.take(6000)}\n\nEscribe el procedimiento de este texto como pasos numerados (1. 2. 3.), uno por línea, sin inventar.",

        ) { r ->

            val steps = r.replace("*", "").lines().map { it.trim() }

                .filter { Regex("^\\d+[.)]").containsMatchIn(it) }

                .map { it.replaceFirst(Regex("^\\d+[.)]"), "").trim() }

                .filter { it.isNotEmpty() }

            if (steps.isEmpty()) {

                _uiState.update { it.copy(toolOverlay = ToolOverlay.TextViewer(doc.name, r)) }

            } else {

                _uiState.update { it.copy(toolOverlay = ToolOverlay.ProcedureStepper(doc.name, steps)) }

            }

        }

    }

}

fun ChatLocalViewModel.stepProcedure(delta: Int) {

    val cur = _uiState.value.toolOverlay as? ToolOverlay.ProcedureStepper ?: return

    val next = (cur.index + delta).coerceIn(0, cur.steps.lastIndex)

    _uiState.update { it.copy(toolOverlay = cur.copy(index = next)) }

}



// ---------- Quiz & Flashcards ----------

fun ChatLocalViewModel.resumePendingSession(type: String) {

    when (type) {

        "entrenador" -> {

            val obj = repo.loadTrainerSession() ?: return

            val doneArr = obj.optJSONArray("h")

            val done = List(doneArr?.length() ?: 0) { doneArr!!.optString(it) }

            _uiState.update {

                it.copy(

                    toolOverlay = ToolOverlay.TrainerRun(

                        material = obj.optString("m"),

                        completed = done,

                        scenario = obj.optString("s"),

                    ),

                )

            }

        }

        "cuestionario", "horapico" -> {

            val isRush = type == "horapico"

            val obj = repo.loadQuizSession(isRush) ?: return

            val arr = obj.optJSONArray("l") ?: return

            val questions = List(arr.length()) { i ->

                val qObj = arr.getJSONObject(i)

                val oArr = qObj.getJSONArray("o")

                QuizQuestion(

                    text = qObj.getString("q"),

                    options = List(oArr.length()) { oArr.getString(it) },

                    correctIndex = qObj.getInt("c"),

                    evidence = qObj.optString("e", ""),

                )

            }

            rushHourAccumulatedMs = obj.optLong("t", 0L)

            startQuizAt(questions, obj.optInt("n", 0), obj.optInt("p", 0), obj.optBoolean("g", false), isRush)

        }

    }

}

fun ChatLocalViewModel.startMistakesReview() = startMistakesReviewImpl()

fun ChatLocalViewModel.generateQuizFromText(text: String, count: Int) = generateQuizFromTextImpl(text, count)

internal fun ChatLocalViewModel.generateRushHour(docName: String, text: String) = generateRushHourImpl(docName, text)

fun ChatLocalViewModel.startQuiz(questions: List<QuizQuestion>, saveable: Boolean, isRushHour: Boolean) {
    rushHourAccumulatedMs = 0L
    startQuizAt(questions, 0, 0, saveable, isRushHour)
}

internal fun ChatLocalViewModel.startQuizAt(
    questions: List<QuizQuestion>,
    index: Int,
    score: Int,
    saveable: Boolean,
    isRushHour: Boolean,
) = startQuizAtImpl(questions, index, score, saveable, isRushHour)

fun ChatLocalViewModel.answerQuizQuestion(selectedOptionIndex: Int) = answerQuizQuestionImpl(selectedOptionIndex)

fun ChatLocalViewModel.nextQuizQuestion() = nextQuizQuestionImpl()

fun ChatLocalViewModel.explainCurrentQuizQuestion() = explainCurrentQuizQuestionImpl()

fun ChatLocalViewModel.correctQuizQuestion(updated: QuizQuestion) = correctQuizQuestionImpl(updated)

fun ChatLocalViewModel.deleteQuizQuestion() = deleteQuizQuestionImpl()

fun ChatLocalViewModel.saveCompletedQuiz(questions: List<QuizQuestion>) {
    repo.saveQuiz(questions)
    emitToast("Cuestionario guardado ✅")
    refreshMetrics()
}

fun ChatLocalViewModel.openSavedQuizzes() {
    _uiState.update { it.copy(toolOverlay = ToolOverlay.SavedQuizzesList(repo.loadSavedQuizzes())) }
}

fun ChatLocalViewModel.deleteSavedQuiz(index: Int) {
    repo.deleteSavedQuiz(index)
    _uiState.update { it.copy(toolOverlay = ToolOverlay.SavedQuizzesList(repo.loadSavedQuizzes())) }
}

fun ChatLocalViewModel.startFlashcards() = startFlashcardsImpl()

fun ChatLocalViewModel.flipFlashcard() {
    val cur = _uiState.value.toolOverlay as? ToolOverlay.FlashcardsRun ?: return
    _uiState.update { it.copy(toolOverlay = cur.copy(revealed = !cur.revealed)) }
}

fun ChatLocalViewModel.answerFlashcard(knewIt: Boolean) = answerFlashcardImpl(knewIt)

// ---------- Trainer (delegated to ChatLocalViewModelQuizDelegate.kt) ----------

internal fun ChatLocalViewModel.startTrainer(material: String, completed: List<String> = emptyList(), discarded: String = "") =
    startTrainerImpl(material, completed, discarded)

fun ChatLocalViewModel.submitTrainerAnswer(answer: String, correction: String = "") = submitTrainerAnswerImpl(answer, correction)

fun ChatLocalViewModel.nextTrainerScenario() = nextTrainerScenarioImpl()

fun ChatLocalViewModel.replaceTrainerScenario() {
    val run = _uiState.value.toolOverlay as? ToolOverlay.TrainerRun ?: return
    startTrainerImpl(run.material, run.completed, run.scenario)
}



// ---------- Document Q&A & Mind Map ----------
