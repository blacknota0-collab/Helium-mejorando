package com.example

import com.example.data.security.AppSecurityGuard
import com.example.data.util.DeviceCapabilityHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppSecurityAndHardwareTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun blocksDangerousExtensionsAndSpoofedMimeTypes() {
        assertTrue(AppSecurityGuard.isDangerousMimeOrExtension("app.apk", "application/octet-stream"))
        assertTrue(AppSecurityGuard.isDangerousMimeOrExtension("script.sh", "text/plain"))
        // MIME-spoofed files disguised with safe extensions
        assertTrue(AppSecurityGuard.isDangerousMimeOrExtension("foto.jpg", "application/vnd.android.package-archive"))
        assertTrue(AppSecurityGuard.isDangerousMimeOrExtension("documento.pdf", "text/html"))
        assertTrue(AppSecurityGuard.isDangerousMimeOrExtension("icono.png", "image/svg+xml"))
        assertTrue(AppSecurityGuard.isDangerousMimeOrExtension("nota.txt", "application/x-msdownload"))
        // Benign files remain allowed
        assertFalse(AppSecurityGuard.isDangerousMimeOrExtension("vacaciones.jpg", "image/jpeg"))
        assertFalse(AppSecurityGuard.isDangerousMimeOrExtension("video.mp4", "video/mp4"))
        assertFalse(AppSecurityGuard.isDangerousMimeOrExtension("respaldo.zip", "application/zip"))
        assertFalse(AppSecurityGuard.isDangerousMimeOrExtension("apuntes.pdf", "application/pdf"))
    }

    @Test
    fun hidesSensitiveInternalFilesFromScanner() {
        assertTrue(AppSecurityGuard.isSensitiveInternalFile("chatlocal_teledrive.db"))
        assertTrue(AppSecurityGuard.isSensitiveInternalFile("teledrive_vault.enc"))
        assertTrue(AppSecurityGuard.isSensitiveInternalFile("debug.jks"))
        assertTrue(AppSecurityGuard.isSensitiveInternalFile("privkey.pem"))
        assertTrue(AppSecurityGuard.isSensitiveInternalFile("cert.p12"))
        assertTrue(AppSecurityGuard.isSensitiveInternalFile("partial.tmp"))
        assertTrue(AppSecurityGuard.isSensitiveInternalFile(".hidden"))
        assertFalse(AppSecurityGuard.isSensitiveInternalFile("informe.pdf"))
        assertFalse(AppSecurityGuard.isSensitiveInternalFile("foto.webp"))
    }

    @Test
    fun enforcesStrictDirectoryConfinement() {
        val base = tempFolder.newFolder("teledrive_exports")
        val inside = File(base, "safe.pdf")
        val escaped = File(base, "../outside.pdf")
        val sibling = File(tempFolder.root, "teledrive_exports_evil/steal.pdf")

        assertTrue(AppSecurityGuard.isStrictChild(base, inside))
        assertFalse(AppSecurityGuard.isStrictChild(base, escaped))
        assertFalse(AppSecurityGuard.isStrictChild(base, sibling))
    }

    @Test
    fun computesConservativeCoilRamBudgetsForFlagships() {
        assertEquals(24L, DeviceCapabilityHelper.computeCoilBudgetMb(totalRamGb = 4, isLowRam = false))
        assertEquals(24L, DeviceCapabilityHelper.computeCoilBudgetMb(totalRamGb = 12, isLowRam = true))
        assertEquals(40L, DeviceCapabilityHelper.computeCoilBudgetMb(totalRamGb = 8, isLowRam = false))
        assertEquals(56L, DeviceCapabilityHelper.computeCoilBudgetMb(totalRamGb = 12, isLowRam = false))
    }
}
