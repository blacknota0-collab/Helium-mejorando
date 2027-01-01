package com.example.data.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.Window
import android.view.WindowManager
import java.io.File
import java.security.MessageDigest
import java.util.Locale

data class SecurityEnvironmentReport(
    val isDebuggable: Boolean,
    val hasStrongBoxHardware: Boolean,
    val signingCertSha256Short: String,
    val isTestKeysBuild: Boolean,
)

/**
 * Centralized runtime defenses against malicious files, confused-deputy intents,
 * path traversal/symlinks, and screenshot/Recents data leaks.
 */
object AppSecurityGuard {

    private val dangerousExecutableExtensions: Set<String> = setOf(
        "apk", "apks", "xapk", "aab", "exe", "msi", "dmg", "pkg",
        "bat", "cmd", "ps1", "sh", "vbs", "scr", "jar", "dex",
        "so", "dll", "wasm", "html", "htm", "xhtml", "svg", "js", "mjs",
    )

    private val dangerousMimeTypes: Set<String> = setOf(
        "application/vnd.android.package-archive",
        "application/x-msdownload",
        "application/x-msdos-program",
        "application/x-sh",
        "application/x-shellscript",
        "application/x-csh",
        "application/x-executable",
        "application/x-dosexec",
        "application/x-msi",
        "application/x-bat",
        "application/x-java-archive",
        "application/java-archive",
        "application/javascript",
        "text/javascript",
        "text/x-shellscript",
        "text/html",
        "application/xhtml+xml",
        "image/svg+xml",
    )

    private val sensitiveLocalExtensions: Set<String> = setOf(
        "db", "db-shm", "db-wal", "db-journal",
        "binlog", "enc", "keystore", "jks",
        "p12", "pfx", "pem", "key", "crt", "tmp",
    )

    /**
     * Blocks direct external execution when EITHER the file extension OR the declared MIME type
     * is executable, scriptable, or HTML/SVG (prevents MIME-spoofed payloads while keeping
     * user archives like .zip/.rar/.7z usable in TeleDrive).
     */
    fun isDangerousMimeOrExtension(fileName: String, mimeType: String?): Boolean {
        val cleanName = fileName.substringBefore('?').substringBefore('#').trim()
        val ext = cleanName.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.US)
        if (ext.isNotEmpty() && ext in dangerousExecutableExtensions) {
            return true
        }
        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        return normalizedMime in dangerousMimeTypes
    }

    /** Returns true if a local filename uses a sensitive DB, key, certificate, or temp extension. */
    fun isSensitiveInternalFile(fileName: String): Boolean {
        val clean = fileName.trim()
        if (clean.startsWith(".")) return true
        val ext = clean.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in sensitiveLocalExtensions
    }

    /**
     * Rejects incoming `content://` URIs pointing back at this app's own `FileProvider`,
     * blocking confused-deputy attacks where third-party apps bounce our private URIs back to us.
     */
    fun isOwnFileProviderUri(context: Context, uri: Uri?): Boolean {
        if (uri == null) return false
        if (!uri.scheme.equals("content", ignoreCase = true)) return false
        val ownAuthority = "${context.packageName}.fileprovider"
        val host = uri.authority ?: return false
        return host.equals(ownAuthority, ignoreCase = true)
    }

    /** Ensures [candidate] resolves strictly inside [baseDir] (blocks `../` and symlink escapes). */
    fun isStrictChild(baseDir: File, candidate: File): Boolean = runCatching {
        val baseCanonical = baseDir.canonicalPath
        val prefix = if (baseCanonical.endsWith(File.separator)) baseCanonical else baseCanonical + File.separator
        candidate.canonicalPath.startsWith(prefix)
    }.getOrDefault(false)

    /** Applies or removes `FLAG_SECURE` to protect secrets and cloud files from captures & Recents previews. */
    fun applyScreenShield(window: Window?, enabled: Boolean) {
        if (window == null) return
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /** Returns true when this device provides a dedicated StrongBox Keymaster (e.g., Galaxy S24 Ultra Knox Vault). */
    fun hasStrongBoxHardware(context: Context): Boolean = runCatching {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
    }.getOrDefault(false)

    /**
     * Reads informational APK integrity & device security posture using native Android APIs
     * (never locks out legitimate users on custom ROMs).
     */
    fun inspectEnvironment(context: Context): SecurityEnvironmentReport {
        val appCtx = context.applicationContext
        val isDebuggable = (appCtx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val strongBox = hasStrongBoxHardware(appCtx)
        val isTestKeys = Build.TAGS?.contains("test-keys", ignoreCase = true) == true
        val certShort = readSigningCertSha256Short(appCtx)
        return SecurityEnvironmentReport(
            isDebuggable = isDebuggable,
            hasStrongBoxHardware = strongBox,
            signingCertSha256Short = certShort,
            isTestKeysBuild = isTestKeys,
        )
    }

    private fun readSigningCertSha256Short(context: Context): String = runCatching {
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val sig = pkgInfo.signingInfo?.let { info ->
            if (info.hasMultipleSigners()) info.apkContentsSigners.firstOrNull()
            else info.signingCertificateHistory.firstOrNull()
        } ?: return@runCatching "No disponible"
        val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
        digest.take(8).joinToString(":") { "%02X".format(it) }
    }.getOrDefault("No disponible")
}
