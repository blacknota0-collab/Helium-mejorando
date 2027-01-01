package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.docs.DocumentProcessor
import com.example.data.model.DocumentInfo
import com.example.data.model.Skill
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DocumentProcessorTest {

    private lateinit var context: Context
    private lateinit var processor: DocumentProcessor
    private lateinit var tempDir: File

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        processor = DocumentProcessor(context)
        tempDir = File(context.cacheDir, "doc_proc_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @Test
    fun `retrieveContext scopes private agent documents and ranks matching chunks`() {
        val publicDoc = File(tempDir, "redes.txt").apply {
            writeText("Manual general sobre protocolos TCP y configuracion de redes locales en Linux.")
        }
        val secretDoc = File(tempDir, "secreto_otro.txt").apply {
            writeText("Protocolos TCP secretos exclusivos para agente Beta.")
        }
        val docs = listOf(
            DocumentInfo(publicDoc, publicDoc.name, "", ownerAgent = "", publicDoc.length(), 100L),
            DocumentInfo(secretDoc, secretDoc.name, "", ownerAgent = "Beta", secretDoc.length(), 200L),
        )

        val (prefix, citations) = processor.retrieveContext("explica protocolos redes", "Alfa", docs)
        assertTrue("redes.txt" in prefix)
        assertTrue("redes.txt" in citations)
        assertFalse("secreto_otro.txt" in prefix)
        assertFalse("secreto_otro.txt" in citations)
    }

    @Test
    fun `applyMatchingSkills prepends at most two relevant guides`() {
        val skills = listOf(
            Skill("Resumen ejecutivo", "Resume en 5 viñetas breves"),
            Skill("Cocina italiana", "Recetas de pasta fresca"),
            Skill("Resumen técnico", "Incluye diagramas y métricas"),
        )
        val result = processor.applyMatchingSkills("Pregunta original", "necesito un resumen tecnico", skills)
        assertTrue("Resumen ejecutivo" in result)
        assertTrue("Resumen técnico" in result)
        assertFalse("Cocina italiana" in result)
        assertTrue(result.endsWith("Pregunta original"))
    }

    @Test
    fun `inspectCitations reads matching fragment and handles missing files`() {
        val doc = File(tempDir, "apuntes.txt").apply { writeText("Contenido clave sobre arquitectura MVVM.") }
        val found = processor.inspectCitations("Respuesta.\n📄 Consultado: apuntes.txt (fragmento 1)", tempDir)
        assertTrue("arquitectura MVVM" in found)

        val missing = processor.inspectCitations("Respuesta.\n📄 Consultado: borrado.txt (fragmento 1)", tempDir)
        assertTrue("ya no está disponible" in missing)
        assertTrue(doc.exists())
    }

    @Test
    fun `parseMarkdownFile extracts YAML frontmatter title and body`() = runTest {
        val mdFile = File(tempDir, "skill.md").apply {
            writeText("---\nname: \"Tutor Kotlin\"\n---\nExplica corrutinas paso a paso.")
        }
        val parsed = processor.parseMarkdownFile(Uri.fromFile(mdFile))
        assertEquals("Tutor Kotlin", parsed.title)
        assertEquals("Explica corrutinas paso a paso.", parsed.body)
    }
}
