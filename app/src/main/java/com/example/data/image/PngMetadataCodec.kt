package com.example.data.image

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

/**
 * Pure Kotlin PNG tEXt chunk encoder/decoder/stripper with CRC32 validation.
 * Uses the standard A1111 `parameters` key so exported PNGs retain full generation
 * metadata locally and can be stripped cleanly before sharing.
 *
 * OPTIMIZADO:
 * - Regex compiladas una sola vez como constantes.
 * - Escritura de enteros big-endian sin ByteBuffer (menos allocs).
 * - stripChunksByPredicate escribe directo desde el array original (no copia por chunk
 *   cuando no hace falta evaluar los datos).
 */
object PngMetadataCodec {

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    private const val KEY_PARAMETERS = "parameters"
    private val STRIPPABLE_CHUNKS = setOf("tEXt", "zTXt", "iTXt", "eXIf")

    // Regex precompiladas
    private val RX_STEPS = Regex("Steps:\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val RX_CFG = Regex("CFG scale:\\s*([\\d.]+)", RegexOption.IGNORE_CASE)
    private val RX_SEED = Regex("Seed:\\s*(-?\\d+)", RegexOption.IGNORE_CASE)
    private val RX_SIZE = Regex("Size:\\s*(\\d+)[x×](\\d+)", RegexOption.IGNORE_CASE)
    private val RX_MODEL = Regex("Model:\\s*([^,]+)", RegexOption.IGNORE_CASE)

    data class ParsedGenerationMeta(
        val prompt: String,
        val negativePrompt: String = "",
        val steps: Int? = null,
        val cfg: Float? = null,
        val seed: Long? = null,
        val width: Int? = null,
        val height: Int? = null,
        val modelName: String? = null,
    )

    fun isPng(bytes: ByteArray): Boolean {
        if (bytes.size < 8) return false
        for (i in 0 until 8) {
            if (bytes[i] != PNG_SIGNATURE[i]) return false
        }
        return true
    }

    fun formatParameters(
        prompt: String,
        negativePrompt: String,
        steps: Int,
        cfg: Float,
        seed: Long,
        width: Int,
        height: Int,
        modelName: String,
    ): String = buildString(160) {
        append(prompt.trim())
        if (negativePrompt.isNotBlank()) {
            append("\nNegative prompt: ")
            append(negativePrompt.trim())
        }
        append("\nSteps: ")
        append(steps)
        append(", CFG scale: ")
        append("%.1f".format(cfg))
        append(", Seed: ")
        append(seed)
        append(", Size: ")
        append(width).append('x').append(height)
        if (modelName.isNotBlank()) {
            append(", Model: ")
            append(modelName.trim())
        }
    }

    fun parseParameters(raw: String): ParsedGenerationMeta {
        val lines = raw.replace("\r\n", "\n").lines()
        val promptLines = ArrayList<String>(4)
        val negLines = ArrayList<String>(4)
        var metaLine = ""
        var inNegative = false

        for (line in lines) {
            val trimmed = line.trim()
            when {
                trimmed.startsWith("Steps:", ignoreCase = true) -> {
                    metaLine = trimmed
                    inNegative = false
                }
                trimmed.startsWith("Negative prompt:", ignoreCase = true) -> {
                    inNegative = true
                    negLines += trimmed.substringAfter(":").trim()
                }
                inNegative -> negLines += trimmed
                else -> promptLines += line
            }
        }

        val steps = RX_STEPS.find(metaLine)?.groupValues?.get(1)?.toIntOrNull()
        val cfg = RX_CFG.find(metaLine)?.groupValues?.get(1)?.toFloatOrNull()
        val seed = RX_SEED.find(metaLine)?.groupValues?.get(1)?.toLongOrNull()
        val sizeMatch = RX_SIZE.find(metaLine)
        val width = sizeMatch?.groupValues?.get(1)?.toIntOrNull()
        val height = sizeMatch?.groupValues?.get(2)?.toIntOrNull()
        val modelName = RX_MODEL.find(metaLine)?.groupValues?.get(1)?.trim()

        return ParsedGenerationMeta(
            prompt = promptLines.joinToString("\n").trim(),
            negativePrompt = negLines.joinToString("\n").trim(),
            steps = steps?.coerceIn(4, 40),
            cfg = cfg?.coerceIn(1f, 15f),
            seed = seed,
            width = width,
            height = height,
            modelName = modelName?.takeIf { it.isNotBlank() },
        )
    }

    fun embedParameters(pngBytes: ByteArray, parametersText: String): ByteArray {
        if (!isPng(pngBytes)) return pngBytes
        val stripped = stripChunksByPredicate(pngBytes) { type, data ->
            type == "tEXt" && readTextKey(data).equals(KEY_PARAMETERS, ignoreCase = true)
        }
        val textData = ByteArray(KEY_PARAMETERS.length + 1 + parametersText.length)
        System.arraycopy(KEY_PARAMETERS.toByteArray(Charsets.ISO_8859_1), 0, textData, 0, KEY_PARAMETERS.length)
        textData[KEY_PARAMETERS.length] = 0
        System.arraycopy(
            parametersText.toByteArray(Charsets.ISO_8859_1), 0,
            textData, KEY_PARAMETERS.length + 1, parametersText.length,
        )

        val out = ByteArrayOutputStream(stripped.size + textData.size + 16)
        out.write(PNG_SIGNATURE, 0, PNG_SIGNATURE.size)
        var offset = 8
        var inserted = false
        while (offset + 8 <= stripped.size) {
            val length = readIntBE(stripped, offset)
            val end = offset + 12 + length
            if (length < 0 || end > stripped.size) return pngBytes
            val type = String(stripped, offset + 4, 4, Charsets.US_ASCII)
            out.write(stripped, offset, 12 + length)
            if (!inserted && type == "IHDR") {
                writeChunk(out, "tEXt", textData)
                inserted = true
            }
            offset = end
        }
        return out.toByteArray()
    }

    fun readParameters(pngBytes: ByteArray): String? {
        if (!isPng(pngBytes)) return null
        var offset = 8
        var fallback: String? = null
        while (offset + 8 <= pngBytes.size) {
            val length = readIntBE(pngBytes, offset)
            val end = offset + 12 + length
            if (length < 0 || end > pngBytes.size) return fallback
            val type = String(pngBytes, offset + 4, 4, Charsets.US_ASCII)
            if (type == "tEXt" && length > 0) {
                val dataStart = offset + 8
                val dataEnd = dataStart + length
                var sep = -1
                for (i in dataStart until dataEnd) {
                    if (pngBytes[i] == 0.toByte()) { sep = i; break }
                }
                if (sep > dataStart) {
                    val key = String(pngBytes, dataStart, sep - dataStart, Charsets.ISO_8859_1)
                    val value = String(pngBytes, sep + 1, dataEnd - (sep + 1), Charsets.ISO_8859_1)
                    if (key.equals(KEY_PARAMETERS, ignoreCase = true)) return value
                    if (key.equals("prompt", ignoreCase = true) && fallback == null) fallback = value
                }
            }
            if (type == "IEND") break
            offset = end
        }
        return fallback
    }

    fun stripTextMetadata(pngBytes: ByteArray): ByteArray {
        if (!isPng(pngBytes)) return pngBytes
        return stripChunksByPredicate(pngBytes) { type, _ -> type in STRIPPABLE_CHUNKS }
    }

    private fun stripChunksByPredicate(
        pngBytes: ByteArray,
        shouldDrop: (type: String, data: ByteArray) -> Boolean,
    ): ByteArray {
        // Primer pase: detectar si hay que eliminar algo. Si no, devolvemos el original sin copiar.
        var needStrip = false
        run {
            var off = 8
            while (off + 8 <= pngBytes.size) {
                val len = readIntBE(pngBytes, off)
                val end = off + 12 + len
                if (len < 0 || end > pngBytes.size) break
                val type = String(pngBytes, off + 4, 4, Charsets.US_ASCII)
                if (type in STRIPPABLE_CHUNKS) {
                    // Solo creamos ByteArray si el predicado puede necesitar los datos
                    val data = if (len > 0) pngBytes.copyOfRange(off + 8, off + 8 + len) else ByteArray(0)
                    if (shouldDrop(type, data)) {
                        needStrip = true
                        break
                    }
                }
                off = end
            }
        }
        if (!needStrip) return pngBytes

        val out = ByteArrayOutputStream(pngBytes.size)
        out.write(PNG_SIGNATURE, 0, PNG_SIGNATURE.size)
        var offset = 8
        while (offset + 8 <= pngBytes.size) {
            val length = readIntBE(pngBytes, offset)
            val end = offset + 12 + length
            if (length < 0 || end > pngBytes.size) return pngBytes
            val type = String(pngBytes, offset + 4, 4, Charsets.US_ASCII)
            val drop = if (type in STRIPPABLE_CHUNKS) {
                val data = if (length > 0) pngBytes.copyOfRange(offset + 8, offset + 8 + length) else ByteArray(0)
                shouldDrop(type, data)
            } else false
            if (!drop) {
                out.write(pngBytes, offset, 12 + length)
            }
            offset = end
        }
        return out.toByteArray()
    }

    private fun readTextKey(data: ByteArray): String {
        var sep = -1
        for (i in data.indices) {
            if (data[i] == 0.toByte()) { sep = i; break }
        }
        return if (sep > 0) String(data, 0, sep, Charsets.ISO_8859_1) else ""
    }

    // Lectura big-endian sin ByteBuffer (evita allocations)
    private fun readIntBE(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
        ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
        ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
        (bytes[offset + 3].toInt() and 0xFF)

    private fun writeIntBE(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }
        writeIntBE(out, data.size)
        out.write(typeBytes, 0, 4)
        out.write(data, 0, data.size)
        writeIntBE(out, crc.value.toInt())
    }
}