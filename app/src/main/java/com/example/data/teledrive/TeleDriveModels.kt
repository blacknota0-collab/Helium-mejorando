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

data class StarterChannelPreset(
    val title: String,
    val description: String,
    val subfolders: List<String>,
)

/** Safe name/path helpers for TeleDrive private channels, folders, and nested subfolders. */
object TeleDrivePaths {
    private val forbiddenChars = Regex("[\\r\\n\\t/\\\\:*?\"<>|\\u0000-\\u001F]")

    val starterPresets: List<StarterChannelPreset> = listOf(
        StarterChannelPreset(
            title = "TD · Documentos",
            description = "Archivo privado de documentos (TeleDrive).",
            subfolders = listOf("Personal", "Trabajo", "Facturas"),
        ),
        StarterChannelPreset(
            title = "TD · Videos",
            description = "Archivo privado de videos (TeleDrive).",
            subfolders = listOf("Favoritos", "Tutoriales"),
        ),
        StarterChannelPreset(
            title = "TD · Fotos",
            description = "Archivo privado de fotos (TeleDrive).",
            subfolders = listOf("Recuerdos", "Capturas"),
        ),
        StarterChannelPreset(
            title = "TD · Respaldos",
            description = "Respaldos y copias privadas (TeleDrive).",
            subfolders = listOf("Apps", "Notas"),
        ),
    )

    fun sanitizeSegment(raw: String, maxLen: Int = 48): String {
        return raw.replace(forbiddenChars, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .trim()
            .take(maxLen)
    }

    fun sanitizeChannelTitle(raw: String): String {
        return raw.replace(Regex("[\\r\\n\\t\\u0000-\\u001F]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(64)
    }

    fun joinPath(parentPath: String, segment: String): String {
        val cleanSeg = sanitizeSegment(segment)
        if (cleanSeg.isEmpty()) return normalizePath(parentPath)
        val cleanParent = normalizePath(parentPath)
        return if (cleanParent.isEmpty()) cleanSeg else "$cleanParent/$cleanSeg"
    }

    fun normalizePath(raw: String): String {
        return raw.split('/')
            .map { sanitizeSegment(it) }
            .filter { it.isNotEmpty() }
            .joinToString("/")
            .take(240)
    }

    fun buildUploadCaption(folderPath: String, displayName: String): String {
        val cleanPath = normalizePath(folderPath)
        val safeName = displayName.replace(Regex("[\\r\\n\\u0000-\\u001F]"), " ").trim().take(120)
        return if (cleanPath.isEmpty()) {
            ""
        } else {
            "[TD:$cleanPath] $safeName".take(512)
        }
    }
}

