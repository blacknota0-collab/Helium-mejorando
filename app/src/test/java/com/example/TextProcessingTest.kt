package com.example

import com.example.data.model.TextProcessing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextProcessingTest {

    @Test
    fun `stripAccents and normalizeForSearch handle Spanish diacritics`() {
        assertEquals("cancion nino arbol", TextProcessing.normalizeForSearch("Canción   niño\nárbol"))
    }

    @Test
    fun `extractKeywords removes short words and normalizes plurals`() {
        val keywords = TextProcessing.extractKeywords("Los gatos pequeños y las casas grandes!")
        assertTrue("gato" in keywords)
        assertTrue("casa" in keywords)
        assertTrue("los" !in keywords)
        assertTrue("las" !in keywords)
    }

    @Test
    fun `trimPromptTokens deduplicates tags and respects token budget`() {
        val verbose = (1..40).joinToString(", ") { "detailed cinematic lighting tag$it" } +
            ", detailed cinematic lighting tag1"
        val trimmed = TextProcessing.trimPromptTokens(verbose, maxTokens = 25)
        assertTrue(TextProcessing.estimateTokens(trimmed) <= 25)
        val parts = trimmed.split(",").map { it.trim() }
        assertEquals(parts.size, parts.distinct().size)
    }

    @Test
    fun `extractTags returns unique lowercased hashtags`() {
        val tags = TextProcessing.extractTags(listOf("Nota #Android y #IA", "Otra sobre #android #Kotlin2"))
        assertEquals(listOf("#android", "#ia", "#kotlin2"), tags)
    }

    @Test
    fun `extractCodeBlocks extracts fenced blocks cleanly`() {
        val md = "Texto\n```kotlin\nval x = 1\n```\nFin"
        assertEquals("val x = 1", TextProcessing.extractCodeBlocks(md))
    }

    @Test
    fun `stripMarkdownForSpeech hides citations and code blocks`() {
        val md = "## Título\nUsa **esto** ```val a = 1```\n📄 Consultado: doc.pdf (fragmento 1)"
        val spoken = TextProcessing.stripMarkdownForSpeech(md)
        assertTrue("bloque de código" in spoken)
        assertTrue("Consultado" !in spoken)
        assertTrue("##" !in spoken)
        assertTrue("**" !in spoken)
    }
}
