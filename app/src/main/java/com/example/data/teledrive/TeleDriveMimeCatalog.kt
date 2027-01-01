package com.example.data.teledrive

import java.util.Locale

/**
 * Single source of truth for extension <-> MIME resolution, classification,
 * safe filename truncation, and upload badges in TeleDrive.
 * Pure Kotlin (no `android.*` imports) so it runs identically on Android and JVM tests.
 */
object TeleDriveMimeCatalog {

    val photoExtensions: Set<String> = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "tif", "tiff",
    )

    val videoExtensions: Set<String> = setOf(
        "mp4", "mkv", "mov", "webm", "avi", "m4v", "3gp", "3gpp", "mts", "m2ts", "flv", "wmv", "mpg", "mpeg",
    )

    val audioExtensions: Set<String> = setOf(
        "mp3", "wav", "flac", "ogg", "m4a", "aac", "opus", "wma", "amr", "mid", "midi",
    )

    val archiveExtensions: Set<String> = setOf(
        "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "iso",
    )

    val documentExtensions: Set<String> = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub", "mobi", "csv",
    )

    val codeOrTextExtensions: Set<String> = setOf(
        "txt", "md", "markdown", "json", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf", "log",
        "kt", "kts", "java", "py", "js", "mjs", "cjs", "ts", "tsx", "jsx",
        "c", "cpp", "cc", "h", "hpp", "cs", "go", "rs", "php", "rb", "swift", "dart", "vue",
        "sql", "sh", "bash", "bat", "ps1", "css", "scss", "less", "gradle", "pro", "properties",
        "html", "htm", "env", "gitignore", "dockerfile",
    )

    val packageExtensions: Set<String> = setOf("apk", "xapk", "apks", "aab")

    private val mimeByExtension: Map<String, String> = mapOf(
        // Video
        "mp4" to "video/mp4",
        "m4v" to "video/x-m4v",
        "mkv" to "video/x-matroska",
        "mov" to "video/quicktime",
        "webm" to "video/webm",
        "avi" to "video/x-msvideo",
        "3gp" to "video/3gpp",
        "3gpp" to "video/3gpp",
        "mts" to "video/mp2t",
        "m2ts" to "video/mp2t",
        "flv" to "video/x-flv",
        "wmv" to "video/x-ms-wmv",
        "mpg" to "video/mpeg",
        "mpeg" to "video/mpeg",
        // Audio
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "flac" to "audio/flac",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "aac" to "audio/aac",
        "wma" to "audio/x-ms-wma",
        "amr" to "audio/amr",
        "mid" to "audio/midi",
        "midi" to "audio/midi",
        // Image
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "bmp" to "image/bmp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "avif" to "image/avif",
        "svg" to "image/svg+xml",
        "tif" to "image/tiff",
        "tiff" to "image/tiff",
        // Archive
        "zip" to "application/zip",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed",
        "tar" to "application/x-tar",
        "gz" to "application/gzip",
        "tgz" to "application/gzip",
        "bz2" to "application/x-bzip2",
        "xz" to "application/x-xz",
        "zst" to "application/zstd",
        "iso" to "application/x-iso9660-image",
        // Documents & Office
        "pdf" to "application/pdf",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "odt" to "application/vnd.oasis.opendocument.text",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "odp" to "application/vnd.oasis.opendocument.presentation",
        "rtf" to "application/rtf",
        "epub" to "application/epub+zip",
        "csv" to "text/csv",
        // Code & Text
        "txt" to "text/plain",
        "log" to "text/plain",
        "ini" to "text/plain",
        "cfg" to "text/plain",
        "conf" to "text/plain",
        "properties" to "text/plain",
        "pro" to "text/plain",
        "gradle" to "text/plain",
        "md" to "text/markdown",
        "markdown" to "text/markdown",
        "kt" to "text/x-kotlin",
        "kts" to "text/x-kotlin",
        "java" to "text/x-java-source",
        "py" to "text/x-python",
        "js" to "application/javascript",
        "mjs" to "application/javascript",
        "cjs" to "application/javascript",
        "ts" to "text/typescript",
        "tsx" to "text/typescript",
        "jsx" to "text/javascript",
        "c" to "text/x-c",
        "cpp" to "text/x-c++src",
        "cc" to "text/x-c++src",
        "h" to "text/x-chdr",
        "hpp" to "text/x-c++hdr",
        "cs" to "text/x-csharp",
        "go" to "text/x-go",
        "rs" to "text/x-rustsrc",
        "php" to "application/x-httpd-php",
        "rb" to "text/x-ruby",
        "swift" to "text/x-swift",
        "dart" to "text/x-dart",
        "vue" to "text/plain",
        "sql" to "application/sql",
        "sh" to "application/x-sh",
        "bash" to "application/x-sh",
        "bat" to "application/x-bat",
        "ps1" to "text/plain",
        "json" to "application/json",
        "xml" to "application/xml",
        "yaml" to "application/x-yaml",
        "yml" to "application/x-yaml",
        "toml" to "application/toml",
        "css" to "text/css",
        "scss" to "text/x-scss",
        "less" to "text/x-less",
        "html" to "text/html",
        "htm" to "text/html",
        // Packages
        "apk" to "application/vnd.android.package-archive",
        "xapk" to "application/octet-stream",
        "apks" to "application/octet-stream",
        "aab" to "application/octet-stream",
    )

    private val extensionByMime: Map<String, String> = mapOf(
        "video/mp4" to "mp4",
        "video/x-m4v" to "m4v",
        "video/x-matroska" to "mkv",
        "video/quicktime" to "mov",
        "video/webm" to "webm",
        "video/x-msvideo" to "avi",
        "video/3gpp" to "3gp",
        "video/mp2t" to "ts",
        "audio/mpeg" to "mp3",
        "audio/mp4" to "m4a",
        "audio/x-m4a" to "m4a",
        "audio/flac" to "flac",
        "audio/wav" to "wav",
        "audio/x-wav" to "wav",
        "audio/ogg" to "ogg",
        "audio/opus" to "opus",
        "audio/aac" to "aac",
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/webp" to "webp",
        "image/gif" to "gif",
        "image/bmp" to "bmp",
        "image/heic" to "heic",
        "image/heif" to "heif",
        "image/avif" to "avif",
        "application/pdf" to "pdf",
        "application/zip" to "zip",
        "application/x-zip-compressed" to "zip",
        "application/vnd.rar" to "rar",
        "application/x-rar-compressed" to "rar",
        "application/x-7z-compressed" to "7z",
        "application/x-tar" to "tar",
        "application/gzip" to "gz",
        "application/msword" to "doc",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.ms-excel" to "xls",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.ms-powerpoint" to "ppt",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "application/rtf" to "rtf",
        "application/epub+zip" to "epub",
        "application/json" to "json",
        "application/xml" to "xml",
        "text/xml" to "xml",
        "text/csv" to "csv",
        "text/markdown" to "md",
        "text/plain" to "txt",
        "text/html" to "html",
        "text/css" to "css",
        "text/x-kotlin" to "kt",
        "text/x-java-source" to "java",
        "text/x-python" to "py",
        "application/javascript" to "js",
        "text/javascript" to "js",
        "text/typescript" to "ts",
        "application/vnd.android.package-archive" to "apk",
    )

    fun extensionOf(fileName: String): String {
        val clean = fileName.substringAfterLast('/').substringAfterLast('\\')
        val dot = clean.lastIndexOf('.')
        if (dot <= 0 || dot == clean.lastIndex) return ""
        return clean.substring(dot + 1).lowercase(Locale.ROOT)
    }

    /** Resolves a reliable MIME type, overriding generic `application/octet-stream` when the extension is known. */
    fun resolveMime(fileName: String, reportedMime: String? = null): String {
        val cleanReported = reportedMime?.trim()?.lowercase(Locale.ROOT)?.substringBefore(';').orEmpty()
        val ext = extensionOf(fileName)
        val extMime = mimeByExtension[ext]
        val isGeneric = cleanReported.isEmpty() ||
            cleanReported == "application/octet-stream" ||
            cleanReported == "*/*" ||
            cleanReported == "binary/octet-stream"
        return when {
            !isGeneric -> cleanReported
            extMime != null -> extMime
            else -> "application/octet-stream"
        }
    }

    fun extensionForMime(mime: String?): String? {
        val clean = mime?.trim()?.lowercase(Locale.ROOT)?.substringBefore(';').orEmpty()
        if (clean.isEmpty() || clean == "application/octet-stream" || clean == "*/*") return null
        return extensionByMime[clean]
    }

    /** Appends an extension inferred from [mime] when [cleanName] has none (common with Gallery/SAF URIs). */
    fun ensureExtension(cleanName: String, mime: String?): String {
        if (extensionOf(cleanName).isNotEmpty()) return cleanName
        val ext = extensionForMime(mime) ?: return cleanName
        return "$cleanName.$ext"
    }

    /** Truncates filenames to [maxLength] while keeping the file extension intact (e.g. `.mp4`, `.docx`, `.zip`). */
    fun truncatePreservingExtension(name: String, maxLength: Int = 120): String {
        if (name.length <= maxLength) return name
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.lastIndex) return name.take(maxLength)
        val ext = name.substring(dot) // includes dot
        if (ext.length >= maxLength || ext.length > 16) return name.take(maxLength)
        val baseLimit = (maxLength - ext.length).coerceAtLeast(1)
        return name.substring(0, baseLimit) + ext
    }

    fun isVideo(fileName: String, mime: String): Boolean {
        val ext = extensionOf(fileName)
        val m = mime.lowercase(Locale.ROOT)
        if (m.startsWith("video/")) return true
        if (ext == "ts") {
            return m.isEmpty() || m == "application/octet-stream" || m.contains("mp2t")
        }
        return ext in videoExtensions
    }

    fun isAudio(fileName: String, mime: String): Boolean {
        val ext = extensionOf(fileName)
        return ext in audioExtensions || mime.startsWith("audio/", ignoreCase = true)
    }

    fun isImage(fileName: String, mime: String): Boolean {
        val ext = extensionOf(fileName)
        return ext in photoExtensions || mime.startsWith("image/", ignoreCase = true)
    }

    fun isArchive(fileName: String, mime: String): Boolean {
        val ext = extensionOf(fileName)
        val m = mime.lowercase(Locale.ROOT)
        return ext in archiveExtensions || m.contains("zip") || m.contains("rar") || m.contains("7z") ||
            m.contains("gzip") || m.contains("x-tar") || m.contains("bzip2")
    }

    fun isCodeOrText(fileName: String, mime: String): Boolean {
        val ext = extensionOf(fileName)
        if (ext == "ts" && isVideo(fileName, mime)) return false
        if (ext in codeOrTextExtensions) return true
        val m = mime.lowercase(Locale.ROOT)
        return (m.startsWith("text/") && m != "text/csv") ||
            m == "application/json" ||
            m == "application/xml" ||
            m == "application/javascript" ||
            m == "application/x-yaml" ||
            m == "application/toml" ||
            m == "application/sql"
    }

    fun isDocument(fileName: String, mime: String): Boolean {
        val ext = extensionOf(fileName)
        val m = mime.lowercase(Locale.ROOT)
        return ext in documentExtensions ||
            m == "application/pdf" ||
            m == "text/csv" ||
            m.contains("wordprocessingml") ||
            m.contains("spreadsheetml") ||
            m.contains("presentationml") ||
            m.contains("msword") ||
            m.contains("ms-excel") ||
            m.contains("ms-powerpoint") ||
            m.contains("opendocument")
    }

    /** Short uppercase badge for file/queue cards (e.g. "MP4", "ZIP", "KT", "DOCX"). */
    fun badgeLabel(fileName: String, mime: String): String {
        val ext = extensionOf(fileName)
        if (ext.isNotEmpty() && ext.length <= 5) return ext.uppercase(Locale.ROOT)
        val fromMime = extensionForMime(mime)
        if (fromMime != null) return fromMime.uppercase(Locale.ROOT)
        return when {
            isVideo(fileName, mime) -> "VID"
            isAudio(fileName, mime) -> "AUD"
            isImage(fileName, mime) -> "IMG"
            isArchive(fileName, mime) -> "ZIP"
            isCodeOrText(fileName, mime) -> "TXT"
            isDocument(fileName, mime) -> "DOC"
            else -> "FILE"
        }
    }
}
