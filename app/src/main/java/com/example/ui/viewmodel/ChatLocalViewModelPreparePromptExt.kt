@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import com.example.data.model.ContactItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview

internal fun ChatLocalViewModel.preparePrompt(

    contact: ContactItem,

    rawPrompt: String,

    agentName: String,

    topic: String = rawPrompt,

): Pair<String, com.example.data.docs.RagRetrievalResult> {

    val settings = _uiState.value.settings

    val aboutBlock = if (settings.aboutUser.isBlank()) "" else "Datos del usuario: ${settings.aboutUser}\n\n"

    val memoryBlock = if (settings.memoryFacts.isEmpty()) "" else {

        "Hechos que debes recordar del usuario:\n" +

            settings.memoryFacts.joinToString("\n") { "- $it" } + "\n\n"

    }

    val lengthHint = when (effectiveReplyLength(contact)) {

        1 -> "\n\n(Responde en máximo 80 palabras.)"

        2 -> "\n\n(Responde con detalle y ejemplos prácticos.)"

        else -> ""

    }

    val studyHint = if (contact.isStudyMode) {

        "Modo estudio: actúa como tutor, explica de forma sencilla con base en mis documentos y termina con una pregunta corta de repaso.\n\n"

    } else ""

    val allDocs = _uiState.value.documents

    val chosen = if (contact.isStudyMode) repo.getStudyDocs(contact.file) else emptySet()

    val studyDocs = allDocs.filter { it.name in chosen }.map { it.copy(ownerAgent = agentName) }

    val singleDocument = contact.isStudyMode &&

        !repo.getStudyMix(contact.file) &&

        topic != com.example.data.docs.StudyPrompts.COMPARE

    val fromPage = repo.getStudyFrom(contact.file)

    val toPage = repo.getStudyTo(contact.file)

    val pageRange = if (studyDocs.size == 1 && (fromPage > 0 || toPage > 0)) {

        val start = fromPage.coerceAtLeast(1)

        val end = if (toPage > 0) toPage else Int.MAX_VALUE

        minOf(start, end)..maxOf(start, end)

    } else null

    val rag = docProcessor.retrieveContext(

        query = topic,

        agentName = agentName,

        docs = studyDocs.ifEmpty { allDocs },

        forceIncludeDoc = contact.isStudyMode,

        docsDir = repo.docsDir,

        singleDocument = singleDocument,

        preferredDoc = lastStudyDoc[contact.file.path].orEmpty(),

        pageRange = pageRange,

    )

    if (contact.isStudyMode && rag.citations.isNotBlank()) {

        lastStudyDoc[contact.file.path] = rag.citations.substringBefore(" (fragmento")

    }

    val withSkills = docProcessor.applyMatchingSkills(rag.promptPrefix + rawPrompt, topic, _uiState.value.skills)

    return (aboutBlock + memoryBlock + studyHint + withSkills + lengthHint) to rag

}
