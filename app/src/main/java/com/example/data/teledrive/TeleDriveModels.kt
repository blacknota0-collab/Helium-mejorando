package com.example.data.teledrive

enum class TeleDriveUploadStatus(val label: String) {
    PENDING("En cola"),
    UPLOADING("Subiendo"),
    PAUSED_FLOOD_WAIT("Pausa anti-baneo"),
    PAUSED_TIMEOUT("Pausado (Android 15)"),
    COMPLETED("Completado"),
    FAILED("Error"),
    CANCELLED("Cancelado"),
}

enum class TdLibEngineState(val title: String, val subtitle: String) {
    NO_BINARY(
        "Motor TDLib pendiente",
        "Añade el AAR verificado de TDLib (arm64-v8a) para iniciar sesión real y subir hasta 2 GB.",
    ),
    NEEDS_CREDENTIALS(
        "Faltan credenciales",
        "Configura tu api_id y api_hash personales en Ajustes (cifrados en Keystore).",
    ),
    READY_TO_LOGIN(
        "Listo para vincular",
        "Motor TDLib detectado y credenciales cifradas listas para iniciar sesión.",
    ),
}

/** Detects cleanly at runtime whether a verified TDLib AAR has been bundled into this build. */
object TdLibDetector {
    fun isTdLibAvailable(): Boolean {
        return runCatching {
            Class.forName("org.drinkless.tdlib.TdApi")
            Class.forName("org.drinkless.tdlib.Client")
            true
        }.getOrDefault(false)
    }

    fun resolveState(hasTelegramCredentials: Boolean): TdLibEngineState {
        return when {
            !isTdLibAvailable() -> TdLibEngineState.NO_BINARY
            !hasTelegramCredentials -> TdLibEngineState.NEEDS_CREDENTIALS
            else -> TdLibEngineState.READY_TO_LOGIN
        }
    }
}

/** Validation helpers for Telegram app credentials from my.telegram.org. */
object TeleDriveValidators {
    private val apiHashRegex = Regex("^[0-9a-fA-F]{32}$")

    fun parseApiId(raw: String): Int? {
        val cleaned = raw.trim()
        val id = cleaned.toIntOrNull() ?: return null
        return id.takeIf { it in 10_000..999_999_999 }
    }

    fun isValidApiHash(raw: String): Boolean {
        return apiHashRegex.matches(raw.trim())
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
        return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
    }
}
