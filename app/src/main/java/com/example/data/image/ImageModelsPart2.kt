package com.example.data.image


/**
 * Converts Base64-decoded image payloads from xororz/local-dream v2.8.1 SSE streams.
 * The backend sends raw packed RGB24 (width * height * 3) bytes instead of PNG files.
 *
 * OPTIMIZADO para reducir RAM/GC:
 * - Reutiliza un buffer IntArray (scratch) entre frames de preview del mismo tamaño.
 * - Evita crear listas temporales en el caso habitual (widthHint/heightHint válidos).
 * - El Bitmap creado se recicla siempre tras comprimir a PNG.
 */
object ImagePixelCodec {

    // Buffer reutilizable para decodificación de previews. Se crece solo cuando hace falta.
    // No es thread-safe; el motor SSE llama desde un único hilo de lectura.
    @Volatile private var scratchPixels: IntArray? = null

    fun isEncodedImage(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val isPng = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        if (isPng) return true
        val isJpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        if (isJpeg) return true
        val isWebp = bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
        return isWebp
    }

    fun toBitmap(
        raw: ByteArray,
        widthHint: Int = 0,
        heightHint: Int = 0,
        channelsHint: Int = 3,
    ): android.graphics.Bitmap? {
        if (raw.isEmpty()) return null
        if (isEncodedImage(raw)) {
            return runCatching { android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.size) }.getOrNull()
        }

        val ch = if (channelsHint == 3 || channelsHint == 4 || channelsHint == 1) channelsHint else 3

        // Camino rápido: hints válidos y coinciden con el tamaño real.
        if (widthHint > 0 && heightHint > 0) {
            val expected = widthHint * heightHint * ch
            if (expected == raw.size) {
                return decodePackedPixels(raw, widthHint, heightHint, ch)
            }
        }

        // Fallback: intentar canales 3 y 4 (1 ya cubierto por ch). Evita list allocations.
        if (raw.size % 3 == 0) {
            val pixels = raw.size / 3
            val side = isqrt(pixels)
            if (side > 0 && side * side == pixels) {
                return decodePackedPixels(raw, side, side, 3)
            }
        }
        if (ch != 4 && raw.size % 4 == 0) {
            val pixels = raw.size / 4
            val side = isqrt(pixels)
            if (side > 0 && side * side == pixels) {
                return decodePackedPixels(raw, side, side, 4)
            }
        }
        return null
    }

    private fun isqrt(n: Int): Int {
        if (n <= 0) return 0
        var x = n
        var y = (x + 1) ushr 1
        while (y < x) {
            x = y
            y = (x + n / x) ushr 1
        }
        return x
    }

    private fun acquireScratch(pixelCount: Int): IntArray {
        val current = scratchPixels
        if (current != null && current.size >= pixelCount) return current
        val fresh = IntArray(pixelCount)
        scratchPixels = fresh
        return fresh
    }

    private fun decodePackedPixels(
        raw: ByteArray,
        width: Int,
        height: Int,
        channels: Int,
    ): android.graphics.Bitmap? = runCatching {
        val pixelCount = width * height
        val argb = acquireScratch(pixelCount)
        when (channels) {
            3 -> {
                var i = 0
                var p = 0
                val maxBytes = raw.size - 2
                while (p < pixelCount && i < maxBytes) {
                    val r = raw[i].toInt() and 0xFF
                    val g = raw[i + 1].toInt() and 0xFF
                    val b = raw[i + 2].toInt() and 0xFF
                    argb[p++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    i += 3
                }
            }
            4 -> {
                var i = 0
                var p = 0
                val maxBytes = raw.size - 3
                while (p < pixelCount && i < maxBytes) {
                    val r = raw[i].toInt() and 0xFF
                    val g = raw[i + 1].toInt() and 0xFF
                    val b = raw[i + 2].toInt() and 0xFF
                    val a = raw[i + 3].toInt() and 0xFF
                    argb[p++] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    i += 4
                }
            }
            else -> {
                var p = 0
                while (p < pixelCount && p < raw.size) {
                    val v = raw[p].toInt() and 0xFF
                    argb[p] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                    p++
                }
            }
        }
        // createBitmap copia el IntArray internamente; el scratch queda libre para reusar.
        android.graphics.Bitmap.createBitmap(argb, width, height, android.graphics.Bitmap.Config.ARGB_8888)
    }.getOrNull()

    fun toPngBytes(
        raw: ByteArray,
        widthHint: Int = 0,
        heightHint: Int = 0,
        channelsHint: Int = 3,
    ): ByteArray? {
        if (isEncodedImage(raw)) return raw
        val bmp = toBitmap(raw, widthHint, heightHint, channelsHint) ?: return null
        return try {
            java.io.ByteArrayOutputStream().use { out ->
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
        } finally {
            bmp.recycle()
        }
    }

    /** Llamar al terminar la generación para liberar el buffer reutilizable. */
    fun releaseScratch() {
        scratchPixels = null
    }
}
