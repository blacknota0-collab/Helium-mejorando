package com.example.ui.screens


import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import java.io.File

internal sealed interface MarkdownDocBlock {
    data class Heading(val level: Int, val text: String) : MarkdownDocBlock
    data class Paragraph(val text: String) : MarkdownDocBlock
    // Solo guardamos la ruta relativa: el File se resuelve on-demand al dibujar.
    data class ImageBlock(val alt: String, val relativePath: String, val pageNumber: Int) : MarkdownDocBlock
}

internal data class FigureIndexItem(
    val title: String,
    val relativePath: String,
    val pageNumber: Int,
    val lazyIndex: Int,
)

internal data class ParsedMarkdownDocument(
    val blocks: List<MarkdownDocBlock>,
    val figures: List<FigureIndexItem>,
)

internal val mdImageLineRegex = Regex("^!\\[([^]]*)]\\(([^)]+)\\)$")

internal val mdPageHeadingRegex = Regex("^##\\s+P[aá]gina\\s+(\\d+)\\b", RegexOption.IGNORE_CASE)

internal fun parseMarkdownDocument(docFile: File, baseDir: File): ParsedMarkdownDocument {
    val baseCanonical = runCatching { baseDir.canonicalPath }.getOrNull()
    val blocks = mutableListOf<MarkdownDocBlock>()
    val figures = mutableListOf<FigureIndexItem>()
    val paragraphBuffer = StringBuilder()
    var currentPage = 0

    fun flushParagraph() {
        val text = paragraphBuffer.toString().trim()
        if (text.isNotEmpty()) {
            blocks += MarkdownDocBlock.Paragraph(text)
        }
        paragraphBuffer.clear()
    }

    runCatching {
        docFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { rawLine ->
                val line = rawLine.trimEnd('\r')
                val trimmed = line.trim()
                if (trimmed.startsWith("<!--") && trimmed.endsWith("-->")) return@forEach

                val imgMatch = mdImageLineRegex.find(trimmed)
                if (imgMatch != null) {
                    flushParagraph()
                    val alt = imgMatch.groupValues[1].ifBlank { "Figura" }
                    val rel = imgMatch.groupValues[2].trim()
                    val target = File(baseDir, rel)
                    val safe = baseCanonical != null && runCatching {
                        target.canonicalPath.startsWith(baseCanonical + File.separator)
                    }.getOrDefault(false)
                    if (safe && target.exists() && target.isFile) {
                        val lazyIdx = blocks.size
                        blocks += MarkdownDocBlock.ImageBlock(
                            alt = alt,
                            relativePath = rel,
                            pageNumber = currentPage,
                        )
                        figures += FigureIndexItem(
                            title = alt,
                            relativePath = rel,
                            pageNumber = currentPage,
                            lazyIndex = lazyIdx,
                        )
                    } else {
                        blocks += MarkdownDocBlock.Paragraph("[$alt]")
                    }
                    return@forEach
                }

                when {
                    trimmed.startsWith("# ") -> {
                        flushParagraph()
                        blocks += MarkdownDocBlock.Heading(1, trimmed.removePrefix("# ").trim())
                    }
                    trimmed.startsWith("## ") -> {
                        flushParagraph()
                        val pageMatch = mdPageHeadingRegex.find(trimmed)
                        if (pageMatch != null) {
                            currentPage = pageMatch.groupValues[1].toIntOrNull() ?: currentPage
                        }
                        blocks += MarkdownDocBlock.Heading(2, trimmed.removePrefix("## ").trim())
                    }
                    trimmed.startsWith("### ") -> {
                        flushParagraph()
                        blocks += MarkdownDocBlock.Heading(3, trimmed.removePrefix("### ").trim())
                    }
                    trimmed.isEmpty() -> flushParagraph()
                    else -> {
                        if (paragraphBuffer.isNotEmpty()) paragraphBuffer.append('\n')
                        paragraphBuffer.append(line)
                    }
                }
            }
        }
    }
    flushParagraph()
    return ParsedMarkdownDocument(blocks = blocks, figures = figures)
}

/**
 * Decodifica un bitmap usando `ImageDecoder` nativo (API 29+) con `MEMORY_POLICY_LOW_RAM`
 * para ahorrar ~50% de RAM en imágenes opacas y evitar doble lectura de disco.
 */
fun decodeSampledBitmap(file: File, maxDimension: Int): Bitmap? {
    return com.example.data.util.NativeImageCodec.decodeSampled(file, maxDimension)
}

internal val invertColorFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)
