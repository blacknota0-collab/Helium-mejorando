package com.example.data.teledrive

/**
 * Extracts Telegram `FLOOD_WAIT_X` retry durations from TDLib error messages
 * so [TeleDriveRateLimiter] can trip its circuit breaker automatically.
 */
object TdLibFloodParser {
    private val floodWaitRegex = Regex("""(?:FLOOD_WAIT_|retry after\s+)(\d+)""", RegexOption.IGNORE_CASE)

    fun parseFloodWaitSeconds(errorMessage: String?): Long? {
        if (errorMessage.isNullOrBlank()) return null
        val match = floodWaitRegex.find(errorMessage) ?: return null
        return match.groupValues.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0L }
    }
}
