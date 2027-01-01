package com.example.data.teledrive

import java.util.Locale

/**
 * Eliminates duplicate/cloned entries in TeleDrive, NeriPlayer, and the unified Gallery.
 * Specifically handles legacy uploads where `TeleDriveFileStager` prepended an 8-hex UUID
 * prefix (e.g. `1212b744_Por_Sus_Besos.mp3` vs `Por Sus Besos.mp3`) as well as Room
 * placeholder `up_...` rows colliding with TDLib `td_...` rows.
 */
object TeleDriveFileDedup {

    private val legacyUuidPrefixRegex = Regex("^[0-9a-f]{8}_+", RegexOption.IGNORE_CASE)
    private val whitespaceOrUnderscoreRegex = Regex("[\\s_]+")

    fun hasLegacyUuidPrefix(fileName: String): Boolean =
        legacyUuidPrefixRegex.containsMatchIn(fileName.trim())

    /** Returns a clean user-facing filename with legacy `deadbeef_` staging prefix stripped. */
    fun cleanDisplayName(fileName: String): String {
        val trimmed = fileName.trim()
        val stripped = trimmed.replaceFirst(legacyUuidPrefixRegex, "")
        return stripped.ifBlank { trimmed }
    }

    /** Canonical comparison key ignoring UUID prefixes, underscore/space differences, and casing. */
    fun canonicalKey(chatId: Long, fileName: String, sizeBytes: Long): String {
        val normName = cleanDisplayName(fileName)
            .lowercase(Locale.ROOT)
            .replace(whitespaceOrUnderscoreRegex, " ")
            .trim()
        // Round size slightly to zero only when missing; otherwise exact byte size prevents false merges.
        return "${chatId}|$normName|$sizeBytes"
    }

    /**
     * Collapses duplicate items by [canonicalKey] (and exact `chatId + fileName + sizeBytes`),
     * preferring the highest-quality copy:
     * 1. Already downloaded locally (`isDownloaded && localPath.isNotBlank()`)
     * 2. Has valid TDLib `fileId != 0`
     * 3. Clean filename without legacy 8-hex prefix
     * 4. Latest `dateMs`
     */
    fun deduplicate(items: List<ExplorerFileItem>): List<ExplorerFileItem> {
        if (items.size <= 1) return items
        val bestByKey = LinkedHashMap<String, ExplorerFileItem>(items.size)
        for (item in items) {
            val key = canonicalKey(item.chatId, item.fileName, item.sizeBytes)
            val prev = bestByKey[key]
            if (prev == null) {
                bestByKey[key] = item
            } else {
                bestByKey[key] = pickBetter(prev, item)
            }
        }
        return bestByKey.values.toList()
    }

    private fun pickBetter(a: ExplorerFileItem, b: ExplorerFileItem): ExplorerFileItem {
        val scoreA = qualityScore(a)
        val scoreB = qualityScore(b)
        val winner = if (scoreB > scoreA) b else a
        val loser = if (winner === a) b else a
        // Merge best display name and local download metadata so nothing useful is lost.
        val cleanName = when {
            !hasLegacyUuidPrefix(winner.fileName) -> winner.fileName
            !hasLegacyUuidPrefix(loser.fileName) -> loser.fileName
            else -> cleanDisplayName(winner.fileName)
        }
        return winner.copy(
            fileName = cleanName,
            fileId = if (winner.fileId != 0) winner.fileId else loser.fileId,
            localPath = winner.localPath.ifBlank { loser.localPath },
            isDownloaded = winner.isDownloaded || loser.isDownloaded,
            thumbnailLocalPath = winner.thumbnailLocalPath.ifBlank { loser.thumbnailLocalPath },
            folderPath = winner.folderPath.ifBlank { loser.folderPath },
            dateMs = maxOf(winner.dateMs, loser.dateMs),
        )
    }

    private fun qualityScore(item: ExplorerFileItem): Int {
        var score = 0
        if (item.isDownloaded && item.localPath.isNotBlank()) score += 100
        if (item.fileId != 0) score += 40
        if (item.id.startsWith("td_")) score += 20
        if (!hasLegacyUuidPrefix(item.fileName)) score += 10
        if (item.thumbnailLocalPath.isNotBlank()) score += 5
        return score
    }
}
