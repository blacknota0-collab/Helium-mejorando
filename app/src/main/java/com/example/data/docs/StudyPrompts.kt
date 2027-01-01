package com.example.data.docs

object StudyPrompts {
    const val SUMMARY = "Haz un resumen para estudiar con las ideas principales."
    const val QUESTIONS = "Hazme 5 preguntas de repaso y espera mis respuestas."
    const val COMPARE = "Compara los documentos: semejanzas y diferencias, separadas por documento."
    val overview = setOf(SUMMARY, QUESTIONS, COMPARE)
}