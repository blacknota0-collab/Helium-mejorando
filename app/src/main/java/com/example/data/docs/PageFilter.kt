package com.example.data.docs

import java.io.File

internal object PageFilter {
    val header = Regex("(?m)^## Página (\\d+)")

    fun hasPages(file: File): Boolean = runCatching {
        file.bufferedReader(Charsets.UTF_8).use { reader ->
            val buffer = CharArray(4000)
            val read = reader.read(buffer)
            read > 0 && header.containsMatchIn(String(buffer, 0, read))
        }
    }.getOrDefault(false)

    fun pageOf(match: MatchResult, fallback: Int): Int = match.groupValues[1].toIntOrNull() ?: fallback

    fun clip(slice: String, pageAtStart: Int, headers: List<MatchResult>, range: IntRange): String {
        val out = StringBuilder(slice.length)
        var page = pageAtStart
        var from = 0
        for (match in headers) {
            if (page in range) out.appendRange(slice, from, match.range.first)
            page = pageOf(match, page)
            from = match.range.first
        }
        if (page in range) out.appendRange(slice, from, slice.length)
        return out.toString()
    }
}